-- Modello completo della catena (esercizio della guida D, giorno 21): categorie, fornitori, prodotti, negozi,
-- dipendenti con il vincolo del responsabile unico, giacenze, promozioni con tabella ponte, vendite.
--
-- NON è lo schema usato dal progetto: il progetto parte da db/init (v1) e arriva a db/migrations/V2__categories.sql,
-- che ha soltanto stores, categories, products e sales. Questo file è il traguardo descritto da docs/er-diagram.md;
-- si esegue su un database VUOTO, per esempio: createdb retail_full && psql -d retail_full -f db/reference/schema_full.sql
-- Le tre violazioni da provare sono in fondo, commentate.

CREATE TABLE categories (
    category_id SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE suppliers (
    supplier_id INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(150) NOT NULL,
    vat_number  CHAR(11)     NOT NULL UNIQUE,
    email       VARCHAR(200)
);

CREATE TABLE products (
    sku         VARCHAR(20)   PRIMARY KEY,
    name        VARCHAR(150)  NOT NULL,
    category_id SMALLINT      NOT NULL REFERENCES categories (category_id),
    supplier_id INTEGER       REFERENCES suppliers (supplier_id),
    list_price  NUMERIC(10,2) NOT NULL CHECK (list_price > 0),
    unit_cost   NUMERIC(10,2) NOT NULL CHECK (unit_cost >= 0),
    CHECK (unit_cost <= list_price)
);

CREATE TABLE stores (
    store_id   VARCHAR(10)  PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    city       VARCHAR(100) NOT NULL,
    sqm        NUMERIC(7,1) NOT NULL CHECK (sqm > 0),
    opened_on  DATE
);

CREATE TABLE employees (
    employee_id INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id    VARCHAR(10)  NOT NULL REFERENCES stores (store_id),
    full_name   VARCHAR(150) NOT NULL,
    role        VARCHAR(30)  NOT NULL CHECK (role IN ('store_manager', 'sales_assistant', 'cashier')),
    hired_on    DATE         NOT NULL
);
CREATE UNIQUE INDEX ux_one_manager_per_store ON employees (store_id) WHERE role = 'store_manager';

CREATE TABLE stock (
    store_id VARCHAR(10) REFERENCES stores (store_id),
    sku      VARCHAR(20) REFERENCES products (sku),
    quantity INTEGER     NOT NULL CHECK (quantity >= 0),
    PRIMARY KEY (store_id, sku)
);

CREATE TABLE promotions (
    promotion_id INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    discount_pct NUMERIC(4,1) NOT NULL CHECK (discount_pct > 0 AND discount_pct < 100),
    valid_from   DATE NOT NULL,
    valid_to     DATE NOT NULL,
    CHECK (valid_to >= valid_from)
);

CREATE TABLE product_promotions (
    promotion_id INTEGER     REFERENCES promotions (promotion_id) ON DELETE CASCADE,
    sku          VARCHAR(20) REFERENCES products (sku),
    PRIMARY KEY (promotion_id, sku)
);

CREATE TABLE sales (
    sale_id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id   VARCHAR(10)   NOT NULL REFERENCES stores (store_id),
    sku        VARCHAR(20)   NOT NULL REFERENCES products (sku),
    sale_date  DATE          NOT NULL,
    quantity   INTEGER       NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(10,2) NOT NULL CHECK (unit_price >= 0)
);
CREATE INDEX ix_sales_store_date ON sales (store_id, sale_date);
CREATE INDEX ix_sales_sku ON sales (sku);

-- Tre violazioni da provare (ognuna deve fallire):
--   1) un secondo responsabile nello stesso negozio:
--      INSERT INTO employees (store_id, full_name, role, hired_on) VALUES ('S1', 'A', 'store_manager', '2026-01-01'), ('S1', 'B', 'store_manager', '2026-01-02');
--      -> duplicate key value violates unique constraint "ux_one_manager_per_store"
--   2) un prodotto con costo superiore al prezzo:
--      INSERT INTO categories (name) VALUES ('x'); INSERT INTO products (sku, name, category_id, list_price, unit_cost) VALUES ('ZZ-01', 'z', 1, 10, 20);
--      -> new row for relation "products" violates check constraint
--   3) una vendita con SKU inesistente:
--      INSERT INTO sales (store_id, sku, sale_date, quantity, unit_price) VALUES ('S1', 'XX-99', '2026-11-01', 1, 10);
--      -> insert or update on table "sales" violates foreign key constraint
