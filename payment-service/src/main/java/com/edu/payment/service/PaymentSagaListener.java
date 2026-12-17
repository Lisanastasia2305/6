package com.edu.payment.service;

import com.edu.payment.config.RabbitConfig;
import com.edu.payment.domain.PaymentTransactionEntity;
import com.edu.payment.repository.PaymentTransactionRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class PaymentSagaListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentSagaListener.class);

    private final PaymentTransactionRepository paymentRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;

    private final AtomicReference<String> defaultMode = new AtomicReference<>("SUCCESS"); // SUCCESS, DECLINED, DELAYED
    private final AtomicLong defaultDelayMs = new AtomicLong(4000L);
    private final AtomicBoolean refundEnabled = new AtomicBoolean(true);

    private final AtomicInteger debitProcessedCount = new AtomicInteger(0);
    private final AtomicInteger refundProcessedCount = new AtomicInteger(0);
    private final AtomicInteger refundFailedCount = new AtomicInteger(0);
    private final AtomicInteger duplicateCommandsIgnored = new AtomicInteger(0);

    public PaymentSagaListener(
            PaymentTransactionRepository paymentRepository,
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager) {
        this.paymentRepository = paymentRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public void configure(String mode, Long delayMs, Boolean refundEnabled) {
        if (mode != null && !mode.isBlank()) this.defaultMode.set(mode.toUpperCase());
        if (delayMs != null) this.defaultDelayMs.set(delayMs);
        if (refundEnabled != null) this.refundEnabled.set(refundEnabled);
    }

    public void resetAll() {
        defaultMode.set("SUCCESS");
        defaultDelayMs.set(4000L);
        refundEnabled.set(true);
        debitProcessedCount.set(0);
        refundProcessedCount.set(0);
        refundFailedCount.set(0);
        duplicateCommandsIgnored.set(0);
    }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("defaultMode", defaultMode.get());
        m.put("defaultDelayMs", defaultDelayMs.get());
        m.put("refundEnabled", refundEnabled.get());
        m.put("debitProcessedCount", debitProcessedCount.get());
        m.put("refundProcessedCount", refundProcessedCount.get());
        m.put("refundFailedCount", refundFailedCount.get());
        m.put("duplicateCommandsIgnored", duplicateCommandsIgnored.get());
        return m;
    }

    @RabbitListener(queues = RabbitConfig.PAYMENT_COMMANDS_QUEUE)
    public void onCommand(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            JsonNode node = objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String commandType = node.path("commandType").asText("");
            String commandId = node.path("commandId").asText("");
            String sagaId = node.path("sagaId").asText("");

            Map<String, Object> reply;
            if ("DebitPaymentCommand".equals(commandType)) {
                long userId = node.path("userId").asLong();
                BigDecimal amount = node.has("amount") && !node.get("amount").isNull()
                        ? new BigDecimal(node.path("amount").asText("12000.00"))
                        : new BigDecimal("12000.00");
                String mode = node.path("paymentMode").asText("");
                if (mode.isBlank()) mode = defaultMode.get();
                long delayMs = node.has("paymentDelayMs") && !node.get("paymentDelayMs").isNull()
                        ? node.path("paymentDelayMs").asLong(defaultDelayMs.get())
                        : defaultDelayMs.get();
                reply = handleDebit(commandId, sagaId, userId, amount, mode.toUpperCase(), delayMs);
            } else if ("RefundPaymentCommand".equals(commandType)) {
                String originalDebitCommandId = node.path("originalDebitCommandId").asText("");
                int attempt = node.path("attempt").asInt(1);
                reply = handleRefund(commandId, originalDebitCommandId, sagaId, attempt);
            } else {
                channel.basicAck(tag, false);
                return;
            }

            publishReply(reply);
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("PaymentSagaListener error: {}", ex.getMessage());
            channel.basicNack(tag, false, false);
        }
    }

    private Map<String, Object> handleDebit(
            String commandId, String sagaId, long userId, BigDecimal amount, String mode, long delayMs) throws InterruptedException {

        Optional<PaymentTransactionEntity> existingBefore = paymentRepository.findById(commandId);
        if (existingBefore.isPresent()) {
            duplicateCommandsIgnored.incrementAndGet();
            PaymentTransactionEntity tx = existingBefore.get();
            boolean ok = !"DECLINED".equals(tx.getStatus());
            return buildReply(ok ? "PaymentSucceededReply" : "PaymentDeclinedReply",
                    commandId, sagaId, ok, 1, "Idempotent replay: already " + tx.getStatus());
        }

        if ("DELAYED".equals(mode) && delayMs > 0) {
            log.info("Simulating delayed payment ({}ms) for sagaId={}, commandId={}", delayMs, sagaId, commandId);
            Thread.sleep(delayMs);
        }

        try {
            return txTemplate.execute(status -> {
                Optional<PaymentTransactionEntity> existing = paymentRepository.findById(commandId);
                if (existing.isPresent()) {
                    duplicateCommandsIgnored.incrementAndGet();
                    PaymentTransactionEntity tx = existing.get();
                    boolean ok = !"DECLINED".equals(tx.getStatus());
                    return buildReply(ok ? "PaymentSucceededReply" : "PaymentDeclinedReply",
                            commandId, sagaId, ok, 1, "Idempotent replay: already " + tx.getStatus());
                }

                if ("DECLINED".equals(mode)) {
                    paymentRepository.saveAndFlush(new PaymentTransactionEntity(commandId, sagaId, userId, amount, "DECLINED"));
                    debitProcessedCount.incrementAndGet();
                    return buildReply("PaymentDeclinedReply", commandId, sagaId, false, 1, "Payment declined by bank");
                }

                paymentRepository.saveAndFlush(new PaymentTransactionEntity(commandId, sagaId, userId, amount, "PAID"));
                debitProcessedCount.incrementAndGet();
                return buildReply("PaymentSucceededReply", commandId, sagaId, true, 1,
                        "DELAYED".equals(mode) ? "Delayed payment succeeded after " + delayMs + "ms" : "Payment succeeded");
            });
        } catch (DataIntegrityViolationException ex) {
            duplicateCommandsIgnored.incrementAndGet();
            PaymentTransactionEntity tx = paymentRepository.findById(commandId).orElseThrow();
            boolean ok = !"DECLINED".equals(tx.getStatus());
            return buildReply(ok ? "PaymentSucceededReply" : "PaymentDeclinedReply",
                    commandId, sagaId, ok, 1, "Idempotent replay after race: " + tx.getStatus());
        }
    }

    private Map<String, Object> handleRefund(String refundCommandId, String originalDebitCommandId, String sagaId, int attempt) {
        return txTemplate.execute(status -> {
            Optional<PaymentTransactionEntity> alreadyRefunded = paymentRepository.findByRefundCommandId(refundCommandId);
            if (alreadyRefunded.isPresent()) {
                duplicateCommandsIgnored.incrementAndGet();
                return buildReply("PaymentRefundedReply", refundCommandId, sagaId, true, attempt,
                        "Idempotent replay: payment already refunded");
            }

            if (!refundEnabled.get()) {
                refundFailedCount.incrementAndGet();
                return buildReply("PaymentRefundFailedReply", refundCommandId, sagaId, false, attempt,
                        "Refund disabled (attempt " + attempt + ")");
            }

            Optional<PaymentTransactionEntity> txOpt = !originalDebitCommandId.isBlank()
                    ? paymentRepository.findById(originalDebitCommandId)
                    : paymentRepository.findBySagaId(sagaId);

            if (txOpt.isPresent()) {
                PaymentTransactionEntity tx = txOpt.get();
                if ("PAID".equals(tx.getStatus())) {
                    tx.setStatus("REFUNDED");
                    tx.setRefundCommandId(refundCommandId);
                    tx.setRefundedAt(Instant.now());
                    paymentRepository.save(tx);
                    refundProcessedCount.incrementAndGet();
                } else if ("REFUNDED".equals(tx.getStatus())) {
                    duplicateCommandsIgnored.incrementAndGet();
                }
            }
            return buildReply("PaymentRefundedReply", refundCommandId, sagaId, true, attempt, "Payment refunded");
        });
    }

    private Map<String, Object> buildReply(String replyType, String commandId, String sagaId, boolean success, int attempt, String detail) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("replyType", replyType);
        map.put("commandId", commandId);
        map.put("sagaId", sagaId);
        map.put("success", success);
        map.put("attempt", attempt);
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
