package com.edu.enrollment.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitConfig.class);

    // Lab 4 exchange & queue (continuity)
    public static final String EXCHANGE_NAME = "edu.events.exchange";
    public static final String ROUTING_KEY = "enrollment.created";
    public static final String QUEUE_NAME = "enrollment.created.queue";
    public static final String DLX_EXCHANGE_NAME = "edu.dlx.exchange";
    public static final String DLQ_ROUTING_KEY = "enrollment.dlq";
    public static final String DLQ_QUEUE_NAME = "enrollment.created.dlq";

    // Lab 5 Saga exchange & queues
    public static final String SAGA_EXCHANGE = "edu.saga.exchange";
    public static final String CATALOG_COMMANDS_QUEUE = "catalog.commands.queue";
    public static final String CATALOG_COMMANDS_RK = "catalog.command";
    public static final String PAYMENT_COMMANDS_QUEUE = "payment.commands.queue";
    public static final String PAYMENT_COMMANDS_RK = "payment.command";
    public static final String SAGA_REPLIES_QUEUE = "saga.replies.queue";
    public static final String SAGA_REPLIES_RK = "saga.reply";
    public static final String ENROLLMENT_CONFIRMED_QUEUE = "enrollment.confirmed.queue";
    public static final String ENROLLMENT_CONFIRMED_RK = "enrollment.confirmed";

    private final RabbitTemplate rabbitTemplate;

    public RabbitConfig(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @PostConstruct
    public void configureReturnsCallback() {
        rabbitTemplate.setMandatory(true);
        rabbitTemplate.setReturnsCallback(returned ->
                log.warn("RabbitMQ RETURNED unroutable message: exchange={}, routingKey={}, replyCode={}, replyText={}",
                        returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText()));
    }

    @Bean public DirectExchange eventsExchange() { return ExchangeBuilder.directExchange(EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange dlxExchange() { return ExchangeBuilder.directExchange(DLX_EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange sagaExchange() { return ExchangeBuilder.directExchange(SAGA_EXCHANGE).durable(true).build(); }

    @Bean
    public Queue enrollmentQueue() {
        return QueueBuilder.durable(QUEUE_NAME)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY)
                .build();
    }

    @Bean public Queue dlqQueue() { return QueueBuilder.durable(DLQ_QUEUE_NAME).build(); }
    @Bean public Queue catalogCommandsQueue() { return QueueBuilder.durable(CATALOG_COMMANDS_QUEUE).build(); }
    @Bean public Queue paymentCommandsQueue() { return QueueBuilder.durable(PAYMENT_COMMANDS_QUEUE).build(); }
    @Bean public Queue sagaRepliesQueue() { return QueueBuilder.durable(SAGA_REPLIES_QUEUE).build(); }

    @Bean
    public Queue enrollmentConfirmedQueue() {
        return QueueBuilder.durable(ENROLLMENT_CONFIRMED_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY)
                .build();
    }

    @Bean public Binding enrollmentBinding() { return BindingBuilder.bind(enrollmentQueue()).to(eventsExchange()).with(ROUTING_KEY); }
    @Bean public Binding dlqBinding() { return BindingBuilder.bind(dlqQueue()).to(dlxExchange()).with(DLQ_ROUTING_KEY); }
    @Bean public Binding catalogCmdBinding() { return BindingBuilder.bind(catalogCommandsQueue()).to(sagaExchange()).with(CATALOG_COMMANDS_RK); }
    @Bean public Binding paymentCmdBinding() { return BindingBuilder.bind(paymentCommandsQueue()).to(sagaExchange()).with(PAYMENT_COMMANDS_RK); }
    @Bean public Binding sagaRepliesBinding() { return BindingBuilder.bind(sagaRepliesQueue()).to(sagaExchange()).with(SAGA_REPLIES_RK); }
    @Bean public Binding confirmedBinding() { return BindingBuilder.bind(enrollmentConfirmedQueue()).to(sagaExchange()).with(ENROLLMENT_CONFIRMED_RK); }
}
