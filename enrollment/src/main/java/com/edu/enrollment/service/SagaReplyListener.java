package com.edu.enrollment.service;

import com.edu.enrollment.config.RabbitConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class SagaReplyListener {

    private static final Logger log = LoggerFactory.getLogger(SagaReplyListener.class);

    private final PaidEnrollmentSagaService sagaService;
    private final ObjectMapper objectMapper;

    public SagaReplyListener(PaidEnrollmentSagaService sagaService, ObjectMapper objectMapper) {
        this.sagaService = sagaService;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = RabbitConfig.SAGA_REPLIES_QUEUE)
    public void onReply(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            JsonNode node = objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            sagaService.handleReply(node);
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("Failed handling Saga reply: {}", ex.getMessage());
            channel.basicNack(tag, false, false);
        }
    }
}
