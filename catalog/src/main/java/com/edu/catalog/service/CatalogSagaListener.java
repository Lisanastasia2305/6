package com.edu.catalog.service;

import com.edu.catalog.config.RabbitConfig;
import com.edu.catalog.domain.CourseEntity;
import com.edu.catalog.domain.SeatReservationEntity;
import com.edu.catalog.repository.CourseRepository;
import com.edu.catalog.repository.SeatReservationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CatalogSagaListener {

    private static final Logger log = LoggerFactory.getLogger(CatalogSagaListener.class);

    private final CourseRepository courseRepository;
    private final SeatReservationRepository reservationRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;

    private final AtomicInteger reserveCommandsProcessed = new AtomicInteger(0);
    private final AtomicInteger releaseCommandsProcessed = new AtomicInteger(0);
    private final AtomicInteger duplicateCommandsIgnored = new AtomicInteger(0);

    public CatalogSagaListener(
            CourseRepository courseRepository,
            SeatReservationRepository reservationRepository,
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager) {
        this.courseRepository = courseRepository;
        this.reservationRepository = reservationRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public void resetCounters() {
        reserveCommandsProcessed.set(0);
        releaseCommandsProcessed.set(0);
        duplicateCommandsIgnored.set(0);
    }

    public Map<String, Object> counters() {
        return Map.of(
                "reserveCommandsProcessed", reserveCommandsProcessed.get(),
                "releaseCommandsProcessed", releaseCommandsProcessed.get(),
                "duplicateCommandsIgnored", duplicateCommandsIgnored.get()
        );
    }

    @RabbitListener(queues = RabbitConfig.CATALOG_COMMANDS_QUEUE)
    public void onCommand(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            JsonNode node = objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String commandType = node.path("commandType").asText("");
            String commandId = node.path("commandId").asText("");
            String sagaId = node.path("sagaId").asText("");

            Map<String, Object> reply;
            if ("ReserveSeatCommand".equals(commandType)) {
                long courseId = node.path("courseId").asLong();
                long userId = node.path("userId").asLong();
                reply = handleReserve(commandId, sagaId, courseId, userId);
            } else if ("ReleaseSeatCommand".equals(commandType)) {
                String originalReserveCommandId = node.path("originalReserveCommandId").asText("");
                reply = handleRelease(commandId, originalReserveCommandId, sagaId);
            } else {
                channel.basicAck(tag, false);
                return;
            }

            publishReply(reply);
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("CatalogSagaListener failed to process message: {}", ex.getMessage());
            channel.basicNack(tag, false, false);
        }
    }

    private Map<String, Object> handleReserve(String commandId, String sagaId, long courseId, long userId) {
        return txTemplate.execute(status -> {
            Optional<SeatReservationEntity> existing = reservationRepository.findById(commandId);
            if (existing.isPresent()) {
                duplicateCommandsIgnored.incrementAndGet();
                SeatReservationEntity res = existing.get();
                boolean ok = !"FAILED".equals(res.getStatus());
                Map<String, Object> replay = buildReply(
                        ok ? "SeatReservedReply" : "SeatReservationFailedReply",
                        commandId, sagaId, ok,
                        ok ? "Idempotent replay: seat already reserved" : "Idempotent replay: no seats");
                courseRepository.findById(courseId).ifPresent(c -> replay.put("price", c.getPrice()));
                return replay;
            }

            Optional<CourseEntity> courseOpt = courseRepository.findByIdForUpdate(courseId);
            if (courseOpt.isEmpty() || courseOpt.get().getAvailableSeats() <= 0) {
                reservationRepository.save(new SeatReservationEntity(commandId, sagaId, courseId, userId, "FAILED"));
                reserveCommandsProcessed.incrementAndGet();
                return buildReply("SeatReservationFailedReply", commandId, sagaId, false, "No available seats");
            }

            CourseEntity course = courseOpt.get();
            course.setAvailableSeats(course.getAvailableSeats() - 1);
            courseRepository.save(course);
            reservationRepository.save(new SeatReservationEntity(commandId, sagaId, courseId, userId, "RESERVED"));
            reserveCommandsProcessed.incrementAndGet();

            Map<String, Object> reply = buildReply("SeatReservedReply", commandId, sagaId, true, "Seat reserved");
            reply.put("price", course.getPrice());
            reply.put("remainingSeats", course.getAvailableSeats());
            return reply;
        });
    }

    private Map<String, Object> handleRelease(String releaseCommandId, String originalReserveCommandId, String sagaId) {
        return txTemplate.execute(status -> {
            Optional<SeatReservationEntity> alreadyReleased = reservationRepository.findByReleaseCommandId(releaseCommandId);
            if (alreadyReleased.isPresent()) {
                duplicateCommandsIgnored.incrementAndGet();
                return buildReply("SeatReleasedReply", releaseCommandId, sagaId, true, "Idempotent replay: seat already released");
            }

            Optional<SeatReservationEntity> resOpt = !originalReserveCommandId.isBlank()
                    ? reservationRepository.findById(originalReserveCommandId)
                    : reservationRepository.findBySagaId(sagaId);

            if (resOpt.isPresent()) {
                SeatReservationEntity res = resOpt.get();
                if ("RESERVED".equals(res.getStatus())) {
                    courseRepository.findByIdForUpdate(res.getCourseId()).ifPresent(c -> {
                        c.setAvailableSeats(c.getAvailableSeats() + 1);
                        courseRepository.save(c);
                    });
                    res.setStatus("RELEASED");
                    res.setReleaseCommandId(releaseCommandId);
                    res.setReleasedAt(Instant.now());
                    reservationRepository.save(res);
                    releaseCommandsProcessed.incrementAndGet();
                } else if ("RELEASED".equals(res.getStatus())) {
                    duplicateCommandsIgnored.incrementAndGet();
                }
            }
            return buildReply("SeatReleasedReply", releaseCommandId, sagaId, true, "Seat released");
        });
    }

    private Map<String, Object> buildReply(String replyType, String commandId, String sagaId, boolean success, String detail) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("replyType", replyType);
        map.put("commandId", commandId);
        map.put("sagaId", sagaId);
        map.put("success", success);
        map.put("detail", detail);
        map.put("timestamp", Instant.now().toString());
        return map;
    }

    private void publishReply(Map<String, Object> reply) throws Exception {
        byte[] bytes = objectMapper.writeValueAsBytes(reply);
        MessageProperties props = new MessageProperties();
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        rabbitTemplate.send(RabbitConfig.SAGA_EXCHANGE, RabbitConfig.SAGA_REPLIES_RK, new Message(bytes, props));
    }
}
