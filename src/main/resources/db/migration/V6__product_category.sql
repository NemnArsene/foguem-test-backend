-- Product catalog grouping, required by the admin dashboard ("Sales by Category").
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS category VARCHAR(30) NOT NULL DEFAULT 'OTHER';

-- Backfill the existing catalog from the product names so the first dashboard
-- render already shows a meaningful split.
UPDATE products SET category = 'ELECTRONICS'
WHERE category = 'OTHER'
  AND (name ILIKE '%laptop%'
    OR name ILIKE '%notebook%'
    OR name ILIKE '%monitor%'
    OR name ILIKE '%mouse%'
    OR name ILIKE '%keyboard%'
    OR name ILIKE '%ssd%'
    OR name ILIKE '%headphone%'
    OR name ILIKE '%ups%'
    OR name ILIKE '%router%'
    OR name ILIKE '%hub%'
    OR name ILIKE '%usb%'
    OR name ILIKE '%camera%'
    OR name ILIKE '%speaker%');

UPDATE products SET category = 'FASHION'
WHERE category = 'OTHER'
  AND (name ILIKE '%shirt%' OR name ILIKE '%dress%' OR name ILIKE '%shoe%' OR name ILIKE '%jacket%');

UPDATE products SET category = 'HOME_LIVING'
WHERE category = 'OTHER'
  AND (name ILIKE '%lamp%' OR name ILIKE '%sofa%' OR name ILIKE '%chair%' OR name ILIKE '%mattress%');

UPDATE products SET category = 'BEAUTY'
WHERE category = 'OTHER'
  AND (name ILIKE '%cream%' OR name ILIKE '%serum%' OR name ILIKE '%shampoo%' OR name ILIKE '%perfume%');

UPDATE products SET category = 'SPORTS'
WHERE category = 'OTHER'
  AND (name ILIKE '%yoga%' OR name ILIKE '%dumbbell%' OR name ILIKE '%running%' OR name ILIKE '%bike%');
