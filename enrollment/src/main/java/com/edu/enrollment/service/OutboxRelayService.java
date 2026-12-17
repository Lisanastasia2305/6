package com.edu.enrollment.service;

import com.edu.enrollment.domain.OutboxEventEntity;
import com.edu.enrollment.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);

    private final OutboxEventRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate transactionTemplate;
    private final String instanceId;
    private final long leaseSeconds;
    private final AtomicBoolean relayEnabled;

    public OutboxRelayService(
            OutboxEventRepository outboxRepository,
            RabbitTemplate rabbitTemplate,
            TransactionTemplate transactionTemplate,
            @Value("${relay.instance-id:relay-1}") String instanceId,
            @Value("${relay.lease-seconds:5}") long leaseSeconds,
            @Value("${relay.enabled:true}") boolean enabled) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.transactionTemplate = transactionTemplate;
        this.instanceId = instanceId;
        this.leaseSeconds = leaseSeconds;
        this.relayEnabled = new AtomicBoolean(enabled);
    }

    public void setRelayEnabled(boolean enabled) { this.relayEnabled.set(enabled); }
    public boolean isRelayEnabled() { return this.relayEnabled.get(); }

    public List<OutboxEventEntity> acquireBatch(String ownerId, long durationSeconds) {
        return transactionTemplate.execute(status -> {
            Instant now = Instant.now();
            List<OutboxEventEntity> available = outboxRepository.findAvailableForLease(now);
            List<OutboxEventEntity> claimed = new ArrayList<>();
            for (OutboxEventEntity ev : available) {
                ev.setLockedBy(ownerId);
                ev.setLockedUntil(now.plusSeconds(durationSeconds));
                ev.setAttempts(ev.getAttempts() + 1);
                claimed.add(outboxRepository.save(ev));
            }
            return claimed;
        });
    }

    @Scheduled(fixedDelay = 200) //релей, ждёт publisher confirm, помечает PUBLISHED только при подтверждении.
    public void scheduledPoll() {
        if (!relayEnabled.get()) return;
        processPendingOutbox(instanceId, leaseSeconds);
    }

    public int processPendingOutbox(String ownerId, long durationSeconds) {
        List<OutboxEventEntity> claimed = acquireBatch(ownerId, durationSeconds);
        int publishedCount = 0;
        if (claimed != null) {
            for (OutboxEventEntity event : claimed) {
                if (publishSingleClaimedEvent(event.getEventId(), ownerId)) {
                    publishedCount++;
                }
            }
        }
        return publishedCount;
    }

    public boolean publishSingleClaimedEvent(UUID eventId, String ownerId) {
        Optional<OutboxEventEntity> opt = outboxRepository.findById(eventId);
        if (opt.isEmpty()) return false;
        OutboxEventEntity event = opt.get();
        if (!ownerId.equals(event.getLockedBy()) || event.getStatus() != OutboxEventEntity.Status.PENDING) {
            return false;
        }
        try {
            CorrelationData correlationData = new CorrelationData(eventId.toString());
            Message message = MessageBuilder
                    .withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                    .setMessageId(event.getCommandId())
                    .setHeader("eventType", event.getEventType())
                    .setHeader("commandId", event.getCommandId())
                    .build();

            rabbitTemplate.send(event.getExchangeName(), event.getRoutingKey(), message, correlationData);

            CorrelationData.Confirm confirm = correlationData.getFuture().get(5, TimeUnit.SECONDS);
            boolean acked = confirm != null && confirm.isAck();
            boolean returnedUnroutable = correlationData.getReturned() != null;

            if (!acked || returnedUnroutable) {
                if (returnedUnroutable) {
                    transactionTemplate.executeWithoutResult(st ->
                            outboxRepository.findById(eventId).ifPresent(e -> {
                                e.setStatus(OutboxEventEntity.Status.UNROUTABLE);
                                outboxRepository.save(e);
                            }));
                }
                return false;
            }

            return Boolean.TRUE.equals(transactionTemplate.execute(st -> {
                int updated = outboxRepository.markPublishedIfLeaseValid(
                        eventId, ownerId, Instant.now(),
                        OutboxEventEntity.Status.PENDING, OutboxEventEntity.Status.PUBLISHED);
                return updated > 0;
            }));
        } catch (Exception e) {
            log.error("Outbox publish error for eventId={}: {}", eventId, e.getMessage());
            try {
                transactionTemplate.executeWithoutResult(st ->
                        outboxRepository.findById(eventId).ifPresent(ev -> {
                            if (ownerId.equals(ev.getLockedBy()) && ev.getStatus() == OutboxEventEntity.Status.PENDING) {
                                ev.setLockedBy(null);
                                ev.setLockedUntil(null);
                                outboxRepository.save(ev);
                            }
                        }));
            } catch (Exception ignored) {}
            return false;
        }
    }
}
