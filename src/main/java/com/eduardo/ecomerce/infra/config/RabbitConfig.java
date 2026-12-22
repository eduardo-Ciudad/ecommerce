package com.eduardo.ecomerce.infra.config;


import com.eduardo.ecomerce.infra.messaging.BlingRetryLevel;
import com.eduardo.ecomerce.infra.messaging.MessagingTopology;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class RabbitConfig {


    @Bean
    public TopicExchange eventsExchange() {
        return ExchangeBuilder.topicExchange(MessagingTopology.EVENTS_EXCHANGE)
                .durable(true)
                .build();
    }

    @Bean
    public DirectExchange retryExchange() {
        return ExchangeBuilder.directExchange(MessagingTopology.RETRY_EXCHANGE)
                .durable(true)
                .build();
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return ExchangeBuilder.directExchange(MessagingTopology.DEAD_LETTER_EXCHANGE)
                .durable(true)
                .build();
    }


    @Bean
    public Queue blingOrderSyncQueue() {
        return QueueBuilder.durable(MessagingTopology.BLING_ORDER_SYNC_QUEUE)
                .deadLetterExchange(MessagingTopology.RETRY_EXCHANGE)
                .deadLetterRoutingKey(MessagingTopology.BLING_ORDER_SYNC_QUEUE)
                .build();
    }

    @Bean
    public Declarables blingOrderSyncRetryTopology() {
        List<Declarable> declarables = new ArrayList<>();
        for (BlingRetryLevel level : BlingRetryLevel.values()) {
            Queue queue = QueueBuilder.durable(level.queue())
                    .ttl(level.ttlMs())
                    .deadLetterExchange("")
                    .deadLetterRoutingKey(MessagingTopology.BLING_ORDER_SYNC_QUEUE)
                    .build();
            declarables.add(queue);
            declarables.add(BindingBuilder.bind(queue)
                    .to(retryExchange())
                    .with(level.routingKey()));
        }
        return new Declarables(declarables);
    }

    @Bean
    public Queue blingOrderSyncDlq() {
        return QueueBuilder.durable(MessagingTopology.BLING_ORDER_SYNC_DLQ).build();
    }

    @Bean
    public Binding blingOrderSyncBinding() {
        return BindingBuilder.bind(blingOrderSyncQueue())
                .to(eventsExchange())
                .with(MessagingTopology.ORDER_PAID_ROUTING_KEY);
    }



    @Bean
    public Binding blingOrderSyncDlqBinding() {
        return BindingBuilder.bind(blingOrderSyncDlq())
                .to(deadLetterExchange())
                .with(MessagingTopology.BLING_ORDER_SYNC_QUEUE);
    }



    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
