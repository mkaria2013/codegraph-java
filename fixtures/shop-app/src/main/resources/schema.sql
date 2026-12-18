CREATE TABLE customers (
    id BIGINT PRIMARY KEY,
    email VARCHAR(200) NOT NULL,
    last_seen TIMESTAMP
);

CREATE TABLE orders (
    id BIGINT PRIMARY KEY,
    status VARCHAR(20) NOT NULL,
    customer_id BIGINT NOT NULL,
    ship_to_street VARCHAR(200),
    ship_to_city VARCHAR(100),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id)
);

CREATE TABLE products (
    id BIGINT PRIMARY KEY,
    sku VARCHAR(40) NOT NULL,
    active INT NOT NULL DEFAULT 1
);

CREATE TABLE order_line (
    id BIGINT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    price DECIMAL(12, 2) NOT NULL,
    CONSTRAINT fk_line_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_line_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE categories (
    id BIGINT PRIMARY KEY,
    name VARCHAR(100) NOT NULL
);

CREATE TABLE product_category (
    product_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL
);

CREATE TABLE customer_notes (
    id BIGINT PRIMARY KEY,
    text VARCHAR(500)
);
