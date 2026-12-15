ALTER TABLE order_items ALTER COLUMN variant_id DROP NOT NULL;

ALTER TABLE order_items
    ADD CONSTRAINT chk_order_items_variant_or_name
    CHECK (variant_id IS NOT NULL OR product_name IS NOT NULL);