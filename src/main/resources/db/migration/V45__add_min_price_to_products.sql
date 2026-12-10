ALTER TABLE products ADD COLUMN min_price DECIMAL(10, 2);

UPDATE products p
SET min_price = sub.min_price
FROM (
    SELECT product_id, MIN(price) AS min_price
    FROM product_variants
    WHERE price > 0
    GROUP BY product_id
) sub
WHERE sub.product_id = p.id;

CREATE INDEX idx_products_min_price ON products (min_price);