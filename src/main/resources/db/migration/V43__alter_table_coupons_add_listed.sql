ALTER TABLE coupons ADD COLUMN listed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_coupons_listed_active ON coupons (listed, active);