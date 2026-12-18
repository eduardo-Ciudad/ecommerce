package com.eduardo.ecomerce.infra.config;


import com.eduardo.ecomerce.infra.messaging.MessagingTopology;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    private final int retryDelayMs;

    public RabbitConfig(@Value("${app.messaging.bling-order-sync.retry-delay-ms}")  int retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }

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
    public Queue blingOrderSyncRetryQueue() {
        return QueueBuilder.durable(MessagingTopology.BLING_ORDER_SYNC_RETRY_QUEUE)
                .ttl((int) retryDelayMs)
                .deadLetterExchange("")
                .deadLetterRoutingKey(MessagingTopology.BLING_ORDER_SYNC_QUEUE)
                .build();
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
    public Binding blingOrderSyncRetryBinding() {
        return BindingBuilder.bind(blingOrderSyncRetryQueue())
                .to(retryExchange())
                .with(MessagingTopology.BLING_ORDER_SYNC_QUEUE);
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
