CREATE TABLE order_recovery_contacts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders(id),
    channel VARCHAR(20) NOT NULL,
    contacted_by UUID REFERENCES users(id),
    note VARCHAR(500),
    contacted_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_order_recovery_contacts_channel CHECK (channel IN ('WHATSAPP', 'EMAIL'))
);

CREATE INDEX idx_order_recovery_contacts_order ON order_recovery_contacts (order_id, contacted_at DESC);
CREATE INDEX idx_orders_status_channel_created ON orders (status, channel, created_at);