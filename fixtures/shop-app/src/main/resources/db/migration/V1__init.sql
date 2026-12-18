-- Table without an entity. Only SQL code writes to it.
CREATE TABLE audit_log (
    id BIGINT PRIMARY KEY,
    message VARCHAR(500) NOT NULL
);

CREATE VIEW v_order_totals AS
SELECT o.id AS order_id, SUM(l.price * l.quantity) AS total
FROM orders o
JOIN order_line l ON l.order_id = o.id
GROUP BY o.id;
