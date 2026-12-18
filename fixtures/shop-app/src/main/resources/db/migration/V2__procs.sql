CREATE PROCEDURE calc_order_total(IN p_order_id BIGINT)
BEGIN
    UPDATE orders SET status = 'OPEN'
    WHERE id = p_order_id
      AND EXISTS (SELECT 1 FROM order_line WHERE order_id = p_order_id);
END;

CREATE PROCEDURE purge_stock(IN p_days INT)
BEGIN
    DELETE FROM products WHERE active = 0;
END;

CREATE PROCEDURE recalc_stock(IN p_product BIGINT)
BEGIN
    UPDATE products SET active = 1
    WHERE id = p_product AND EXISTS (SELECT 1 FROM order_line WHERE product_id = p_product);
END;
