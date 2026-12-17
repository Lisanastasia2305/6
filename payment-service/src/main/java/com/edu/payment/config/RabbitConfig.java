package com.edu.payment.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    public static final String SAGA_EXCHANGE = "edu.saga.exchange";
    public static final String PAYMENT_COMMANDS_QUEUE = "payment.commands.queue";
    public static final String PAYMENT_COMMANDS_RK = "payment.command";
    public static final String SAGA_REPLIES_QUEUE = "saga.replies.queue";
    public static final String SAGA_REPLIES_RK = "saga.reply";

    @Bean
    public DirectExchange sagaExchange() {
        return ExchangeBuilder.directExchange(SAGA_EXCHANGE).durable(true).build();
    }

    @Bean
    public Queue paymentCommandsQueue() {
        return QueueBuilder.durable(PAYMENT_COMMANDS_QUEUE).build();
    }

    @Bean
    public Queue sagaRepliesQueue() {
        return QueueBuilder.durable(SAGA_REPLIES_QUEUE).build();
    }

    @Bean
    public Binding paymentCommandsBinding(Queue paymentCommandsQueue, DirectExchange sagaExchange) {
        return BindingBuilder.bind(paymentCommandsQueue).to(sagaExchange).with(PAYMENT_COMMANDS_RK);
    }

    @Bean
    public Binding sagaRepliesBinding(Queue sagaRepliesQueue, DirectExchange sagaExchange) {
        return BindingBuilder.bind(sagaRepliesQueue).to(sagaExchange).with(SAGA_REPLIES_RK);
    }
}
