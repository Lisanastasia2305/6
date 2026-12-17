package com.edu.achievement.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitTopologyConfig {
    public static final String EXCHANGE_NAME = "edu.events.exchange";
    public static final String ROUTING_KEY = "enrollment.created";
    public static final String QUEUE_NAME = "enrollment.created.queue";
    public static final String DLX_EXCHANGE_NAME = "edu.dlx.exchange";
    public static final String DLQ_ROUTING_KEY = "enrollment.dlq";
    public static final String DLQ_QUEUE_NAME = "enrollment.created.dlq";

    public static final String SAGA_EXCHANGE = "edu.saga.exchange";
    public static final String CONFIRMED_ROUTING_KEY = "enrollment.confirmed";
    public static final String CONFIRMED_QUEUE = "enrollment.confirmed.queue";

    @Bean public DirectExchange eventsExchange() { return ExchangeBuilder.directExchange(EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange dlxExchange() { return ExchangeBuilder.directExchange(DLX_EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange sagaExchange() { return ExchangeBuilder.directExchange(SAGA_EXCHANGE).durable(true).build(); }

    @Bean
    public Queue enrollmentQueue() {
        return QueueBuilder.durable(QUEUE_NAME)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY).build();
    }
    @Bean public Queue dlqQueue() { return QueueBuilder.durable(DLQ_QUEUE_NAME).build(); }
    @Bean
    public Queue enrollmentConfirmedQueue() {
        return QueueBuilder.durable(CONFIRMED_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY).build();
    }
    @Bean public Binding enrollmentBinding() { return BindingBuilder.bind(enrollmentQueue()).to(eventsExchange()).with(ROUTING_KEY); }
    @Bean public Binding dlqBinding() { return BindingBuilder.bind(dlqQueue()).to(dlxExchange()).with(DLQ_ROUTING_KEY); }
    @Bean public Binding confirmedBinding() { return BindingBuilder.bind(enrollmentConfirmedQueue()).to(sagaExchange()).with(CONFIRMED_ROUTING_KEY); }
}
