ALTER TABLE coupons
    ADD COLUMN first_purchase_only BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN user_id UUID REFERENCES users(id),
    ADD COLUMN max_uses INTEGER,
    ADD COLUMN max_uses_per_user INTEGER,
    ADD COLUMN expires_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_coupons_max_uses CHECK (max_uses IS NULL OR max_uses > 0),
    ADD CONSTRAINT ck_coupons_max_uses_per_user CHECK (max_uses_per_user IS NULL OR max_uses_per_user > 0);

ALTER TABLE orders ADD COLUMN coupon_id UUID REFERENCES coupons(id);

UPDATE orders o SET coupon_id = c.id FROM coupons c WHERE o.coupon_code = c.code;

CREATE INDEX idx_orders_coupon_user ON orders (coupon_id, user_id);
CREATE INDEX idx_coupons_user ON coupons (user_id);