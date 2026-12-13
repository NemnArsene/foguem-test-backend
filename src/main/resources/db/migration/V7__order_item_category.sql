ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS product_category VARCHAR(30);

UPDATE order_items oi
SET product_category = COALESCE(p.category, 'OTHER')
FROM products p
WHERE oi.product_id = p.id
  AND oi.product_category IS NULL;

UPDATE order_items
SET product_category = 'OTHER'
WHERE product_category IS NULL;
