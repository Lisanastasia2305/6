package com.edu.achievement.messaging;

import com.edu.achievement.config.RabbitTopologyConfig;
import com.edu.achievement.service.AchievementHandlerService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class EnrollmentConfirmedListener {

    private static final Logger log = LoggerFactory.getLogger(EnrollmentConfirmedListener.class);
    private final AchievementHandlerService handler;
    private final ObjectMapper om;

    private final AtomicBoolean crashBeforeAckOnce = new AtomicBoolean(false);
    private final AtomicInteger deliveryCount = new AtomicInteger(0);
    private final AtomicInteger duplicateSkipped = new AtomicInteger(0);

    public EnrollmentConfirmedListener(AchievementHandlerService h, ObjectMapper o) {
        this.handler = h; this.om = o;
    }

    public void configure(Boolean crashOnce, boolean resetCounters) {
        if (crashOnce != null) this.crashBeforeAckOnce.set(crashOnce);
        if (resetCounters) { deliveryCount.set(0); duplicateSkipped.set(0); }
    }

    public Map<String, Object> counters() {
        return Map.of("crashBeforeAckOnce", crashBeforeAckOnce.get(),
                "deliveryCount", deliveryCount.get(),
                "duplicateSkippedCount", duplicateSkipped.get());
    }

    @RabbitListener(queues = RabbitTopologyConfig.CONFIRMED_QUEUE)
    public void onConfirmed(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        deliveryCount.incrementAndGet();
        try {
            JsonNode n = om.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String eventIdStr = n.path("eventId").asText("");
            long enrollmentId = n.path("enrollmentId").asLong(-1);
            long courseId = n.path("courseId").asLong(-1);
            long userId = n.path("userId").asLong(-1);

            if (eventIdStr.isBlank() || enrollmentId <= 0 || courseId <= 0 || userId <= 0) {
                channel.basicReject(tag, false); return;
            }

            boolean issued = handler.issueIdempotently(
                    UUID.fromString(eventIdStr), enrollmentId, userId, courseId);
            if (!issued) duplicateSkipped.incrementAndGet();

            // задание 1 (имитирует падение до подтверждения)
            if (crashBeforeAckOnce.compareAndSet(true, false)) {
                log.warn("Simulated redelivery of EnrollmentConfirmed eventId={}", eventIdStr);
                channel.basicNack(tag, false, true); return;
            }
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("EnrollmentConfirmed error: {}", ex.getMessage());
            channel.basicReject(tag, false);
        }
    }
}
