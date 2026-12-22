package com.eduardo.ecomerce.infra.messaging;

import java.util.Optional;

public enum BlingRetryLevel {

    THIRTY_SECONDS(MessagingTopology.BLING_ORDER_SYNC_RETRY_QUEUE,
            MessagingTopology.BLING_ORDER_SYNC_QUEUE, 30_000),
    TWO_MINUTES(MessagingTopology.BLING_ORDER_SYNC_RETRY_2M_QUEUE,
            MessagingTopology.BLING_ORDER_SYNC_RETRY_2M_QUEUE, 120_000),
    TEN_MINUTES(MessagingTopology.BLING_ORDER_SYNC_RETRY_10M_QUEUE,
            MessagingTopology.BLING_ORDER_SYNC_RETRY_10M_QUEUE, 600_000),
    THIRTY_MINUTES(MessagingTopology.BLING_ORDER_SYNC_RETRY_30M_QUEUE,
            MessagingTopology.BLING_ORDER_SYNC_RETRY_30M_QUEUE, 1_800_000);

    private final String queue;
    private final String routingKey;
    private final int ttlMs;

    BlingRetryLevel(String queue, String routingKey, int ttlMs) {
        this.queue = queue;
        this.routingKey = routingKey;
        this.ttlMs = ttlMs;
    }

    public static Optional<BlingRetryLevel> forAttempt(int attempt) {
        if (attempt < 0 || attempt >= values().length) {
            return Optional.empty();
        }
        return Optional.of(values()[attempt]);
    }

    public String queue() {
        return queue;
    }

    public String routingKey() {
        return routingKey;
    }

    public int ttlMs() {
        return ttlMs;
    }
}