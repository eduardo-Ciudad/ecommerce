package com.eduardo.ecomerce.infra.messaging;

public class MessagingTopology {

    public static final String EVENTS_EXCHANGE = "gabikids.events";
    public static final String RETRY_EXCHANGE = "gabikids.retry";
    public static final String DEAD_LETTER_EXCHANGE = "gabikids.dlx";

    public static final String ORDER_PAID_ROUTING_KEY = "order.paid";

    public static final String BLING_ORDER_SYNC_QUEUE = "bling.order-sync";
    public static final String BLING_ORDER_SYNC_RETRY_QUEUE = "bling.order-sync.retry";
    public static final String BLING_ORDER_SYNC_RETRY_2M_QUEUE = "bling.order-sync.retry.2m";
    public static final String BLING_ORDER_SYNC_RETRY_10M_QUEUE = "bling.order-sync.retry.10m";
    public static final String BLING_ORDER_SYNC_RETRY_30M_QUEUE = "bling.order-sync.retry.30m";
    public static final String BLING_RETRY_ATTEMPT_HEADER = "bling-retry-attempt";

    public static final String BLING_ORDER_SYNC_DLQ = "bling.order-sync.dlq";

    private MessagingTopology() {

    }
}
