package com.edu.achievement.controller;

import com.edu.achievement.config.RabbitTopologyConfig;
import com.edu.achievement.dto.AchievementOfferResponse;
import com.edu.achievement.messaging.EnrollmentConfirmedListener;
import com.edu.achievement.repository.AchievementRepository;
import com.edu.achievement.repository.InboxMessageRepository;
import com.edu.achievement.service.AchievementHandlerService;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@RestController
@RequestMapping("/api")
public class AchievementController {

    private final AchievementHandlerService handlerService;
    private final EnrollmentConfirmedListener listener;
    private final AchievementRepository achievementRepository;
    private final InboxMessageRepository inboxRepository;
    private final AmqpAdmin amqpAdmin;

    private final AtomicInteger forcedStatus = new AtomicInteger(0);
    private final AtomicLong forcedDelayMs = new AtomicLong(0);

    public AchievementController(AchievementHandlerService h,
                                 EnrollmentConfirmedListener l,
                                 AchievementRepository a,
                                 InboxMessageRepository i,
                                 AmqpAdmin amqpAdmin) {
        this.handlerService = h; this.listener = l;
        this.achievementRepository = a; this.inboxRepository = i; this.amqpAdmin = amqpAdmin;
    }

    /** Данные Варианта 1 для API 2.0 (предложение достижения). */
    @GetMapping("/achievements/offer")
    public ResponseEntity<?> getAchievementOffer(
            @RequestParam(name = "courseId", defaultValue = "1") Long courseId,
            @RequestHeader(name = "API-Version", defaultValue = "2.0") String apiVersion)
            throws InterruptedException {
        long delay = forcedDelayMs.get();
        if (delay > 0) Thread.sleep(delay);
        int forced = forcedStatus.get();
        if (forced > 0) {
            return ResponseEntity.status(forced).body(Map.of(
                    "code", "ACHIEVEMENT_FORCED_ERROR",
                    "message", "Simulated achievement-service failure " + forced));
        }
        return ResponseEntity.ok(new AchievementOfferResponse(
                courseId,
                "COURSE_COMPLETED_" + courseId,
                "Course completion achievement",
                "Awarded for successfully completing the course"));
    }

    @GetMapping("/achievements")
    public List<?> getAll() { return handlerService.getAll(); }

    @PostMapping("/debug/config")
    public Map<String, Object> configure(
            @RequestParam(required = false) Integer forcedStatus,
            @RequestParam(required = false) Long forcedDelayMs,
            @RequestParam(required = false) Boolean crashBeforeAckOnce,
            @RequestParam(defaultValue = "false") boolean resetCounters) {
        if (forcedStatus != null) this.forcedStatus.set(forcedStatus);
        if (forcedDelayMs != null) this.forcedDelayMs.set(forcedDelayMs);
        listener.configure(crashBeforeAckOnce, resetCounters);
        return getStats();
    }

    @GetMapping("/debug/stats")
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>(listener.counters());
        stats.put("forcedStatus", forcedStatus.get());
        stats.put("forcedDelayMs", forcedDelayMs.get());
        stats.put("inboxCount", inboxRepository.count());
        stats.put("issuedOnConfirmedCount",
                achievementRepository.countByActionType("ISSUED_ON_CONFIRMED"));
        stats.put("achievements", handlerService.getAll());
        return stats;
    }

    @PostMapping("/debug/reset-db")
    public Map<String, Object> resetDb() {
        forcedStatus.set(0);
        forcedDelayMs.set(0);
        inboxRepository.deleteAll();
        achievementRepository.deleteAll();
        try { amqpAdmin.purgeQueue(RabbitTopologyConfig.CONFIRMED_QUEUE, false); }
        catch (Exception ignored) {}
        listener.configure(false, true);
        return getStats();
    }
}
