-- Migrazione V2: la categoria diventa un'entità (tabella categories) e i prodotti la referenziano.
-- Da eseguire UNA volta su un database creato dagli script di db/init (schema v1):
--   bash:       docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1 < db/migrations/V2__categories.sql
--   PowerShell: Get-Content db\migrations\V2__categories.sql | docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1
-- Tutto in una transazione: se un passo fallisce, PostgreSQL annulla anche le tabelle create (il DDL è transazionale).
-- Rieseguirla su un database già migrato fallisce subito («relation "categories" already exists») e non cambia nulla.
BEGIN;

CREATE TABLE categories (
    category_id SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL UNIQUE
);
INSERT INTO categories (name)
SELECT DISTINCT category FROM products ORDER BY category;

ALTER TABLE products ADD COLUMN category_id SMALLINT REFERENCES categories (category_id);
UPDATE products p SET category_id = c.category_id
FROM categories c WHERE c.name = p.category;
ALTER TABLE products ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE products DROP COLUMN category;
ALTER TABLE products ADD CONSTRAINT ck_cost_le_price CHECK (unit_cost <= list_price);

CREATE VIEW v_sales_enriched AS
SELECT s.sale_id, s.sale_date, s.store_id, st.city, s.sku, p.name AS product, c.name AS category,
       s.quantity, s.unit_price, p.unit_cost,
       s.quantity * s.unit_price                 AS revenue,
       s.quantity * (s.unit_price - p.unit_cost) AS margin
FROM sales s
JOIN stores st    ON st.store_id = s.store_id
JOIN products p   ON p.sku = s.sku
JOIN categories c ON c.category_id = p.category_id;

COMMIT;
