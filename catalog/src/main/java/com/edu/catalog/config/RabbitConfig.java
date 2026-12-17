package com.edu.catalog.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    public static final String SAGA_EXCHANGE = "edu.saga.exchange";
    public static final String CATALOG_COMMANDS_QUEUE = "catalog.commands.queue";
    public static final String CATALOG_COMMANDS_RK = "catalog.command";
    public static final String SAGA_REPLIES_QUEUE = "saga.replies.queue";
    public static final String SAGA_REPLIES_RK = "saga.reply";

    @Bean
    public DirectExchange sagaExchange() {
        return ExchangeBuilder.directExchange(SAGA_EXCHANGE).durable(true).build();
    }

    @Bean
    public Queue catalogCommandsQueue() {
        return QueueBuilder.durable(CATALOG_COMMANDS_QUEUE).build();
    }

    @Bean
    public Queue sagaRepliesQueue() {
        return QueueBuilder.durable(SAGA_REPLIES_QUEUE).build();
    }

    @Bean
    public Binding catalogCommandsBinding(Queue catalogCommandsQueue, DirectExchange sagaExchange) {
        return BindingBuilder.bind(catalogCommandsQueue).to(sagaExchange).with(CATALOG_COMMANDS_RK);
    }

    @Bean
    public Binding sagaRepliesBinding(Queue sagaRepliesQueue, DirectExchange sagaExchange) {
        return BindingBuilder.bind(sagaRepliesQueue).to(sagaExchange).with(SAGA_REPLIES_RK);
    }
}
