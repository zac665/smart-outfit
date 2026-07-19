package com.smartfitout.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String CONTENT_LIKE_EXCHANGE = "content.like.exchange";
    public static final String CONTENT_LIKE_QUEUE = "content.like.queue";
    public static final String CONTENT_LIKE_ROUTING_KEY = "content.like";

    @Bean
    public DirectExchange contentLikeExchange() {
        return new DirectExchange(CONTENT_LIKE_EXCHANGE);
    }

    @Bean
    public Queue contentLikeQueue() {
        return QueueBuilder.durable(CONTENT_LIKE_QUEUE).build();
    }

    @Bean
    public Binding contentLikeBinding(Queue contentLikeQueue, DirectExchange contentLikeExchange) {
        return BindingBuilder.bind(contentLikeQueue).to(contentLikeExchange).with(CONTENT_LIKE_ROUTING_KEY);
    }
}
