package com.edu.achievement.service;

import com.edu.achievement.domain.AchievementEntity;
import com.edu.achievement.domain.InboxMessageEntity;
import com.edu.achievement.dto.AchievementResponse;
import com.edu.achievement.repository.AchievementRepository;
import com.edu.achievement.repository.InboxMessageRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;

@Service
public class AchievementHandlerService {

    private static final Logger log = LoggerFactory.getLogger(AchievementHandlerService.class);

    public static final String HANDLER_CONFIRMED = "achievement-confirmed-handler";

    private final InboxMessageRepository inboxRepository;
    private final AchievementRepository achievementRepository;
    private final EntityManager entityManager;
    private final boolean isPostgres;

    public AchievementHandlerService(InboxMessageRepository ir, AchievementRepository ar,
                                     EntityManager em, DataSource ds) {
        this.inboxRepository = ir;
        this.achievementRepository = ar;
        this.entityManager = em;
        boolean pg = false;
        try (Connection c = ds.getConnection()) {
            pg = c.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
        } catch (Exception ignored) {}
        this.isPostgres = pg;
    }

    @Transactional
    public boolean issueIdempotently(UUID eventId, Long enrollmentId, Long userId, Long courseId) {
        if (isPostgres) {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
                    .setParameter("lockKey", eventId.toString() + ":" + HANDLER_CONFIRMED)
                    .getSingleResult();
        }
        //комментируем эту часть чтобы проверить без inbox и с inbox
        if (inboxRepository.existsByEventIdAndHandlerId(eventId, HANDLER_CONFIRMED)) {
            log.info("Achievement inbox deduplicated eventId={}", eventId);
            return false;
        }
        inboxRepository.saveAndFlush(new InboxMessageEntity(eventId, HANDLER_CONFIRMED));
        achievementRepository.saveAndFlush(new AchievementEntity(
                enrollmentId, userId, courseId,
                "COURSE_COMPLETED_" + courseId,
                "Course completion achievement",
                "ISSUED",
                "ISSUED_ON_CONFIRMED",
                eventId.toString()));
        return true;
    }

    @Transactional(readOnly = true)
    public List<AchievementResponse> getAll() {
        return achievementRepository.findAll().stream().map(AchievementResponse::fromEntity).toList();
    }
}
