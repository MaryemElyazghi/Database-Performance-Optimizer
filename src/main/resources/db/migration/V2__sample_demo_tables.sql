-- ============================================
-- Sample tables for demo/testing
-- Compatible with H2 (Oracle mode) and Oracle
-- ============================================

-- Sample ORDERS table (1M+ records simulation)
CREATE TABLE IF NOT EXISTS demo_orders (
    id BIGINT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    order_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(20) DEFAULT 'PENDING',
    total_amount DECIMAL(12,2),
    shipping_address VARCHAR(500),
    category VARCHAR(50),
    region VARCHAR(50),
    priority INT DEFAULT 0,
    created_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Sample CUSTOMERS table
CREATE TABLE IF NOT EXISTS demo_customers (
    id BIGINT PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    email VARCHAR(200),
    tier VARCHAR(20) DEFAULT 'STANDARD',
    country VARCHAR(50),
    created_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Sample PRODUCTS table
CREATE TABLE IF NOT EXISTS demo_products (
    id BIGINT PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    category VARCHAR(50),
    price DECIMAL(10,2),
    stock_quantity INT DEFAULT 0,
    supplier_id BIGINT,
    created_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Sample ORDER_ITEMS table
CREATE TABLE IF NOT EXISTS demo_order_items (
    id BIGINT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT DEFAULT 1,
    unit_price DECIMAL(10,2),
    FOREIGN KEY (order_id) REFERENCES demo_orders(id),
    FOREIGN KEY (product_id) REFERENCES demo_products(id)
);

-- ============================================
-- Example slow queries for testing the optimizer
-- ============================================

-- Query 1: Full table scan on large table (no index on status)
-- SELECT * FROM demo_orders WHERE status = 'PENDING' AND created_date > SYSDATE - 30;

-- Query 2: Missing composite index for join
-- SELECT o.*, c.name FROM demo_orders o 
--   JOIN demo_customers c ON o.customer_id = c.id 
--   WHERE o.status = 'SHIPPED' AND c.tier = 'PREMIUM';

-- Query 3: Cardinality estimation challenge
-- SELECT category, COUNT(*), SUM(total_amount) 
--   FROM demo_orders 
--   WHERE region IN ('US-EAST', 'US-WEST', 'EU-WEST')
--   GROUP BY category ORDER BY SUM(total_amount) DESC;

-- Query 4: Nested subquery without index
-- SELECT * FROM demo_products p 
--   WHERE p.id IN (SELECT product_id FROM demo_order_items 
--                   WHERE order_id IN (SELECT id FROM demo_orders WHERE status = 'RETURNED'));
