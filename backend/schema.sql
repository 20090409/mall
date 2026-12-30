CREATE TABLE IF NOT EXISTS school (
 id VARCHAR(64) PRIMARY KEY, name VARCHAR(160) NOT NULL, region VARCHAR(160), note VARCHAR(1000),
 image_url VARCHAR(1000), sort_order INT NOT NULL DEFAULT 0, enabled BOOLEAN NOT NULL DEFAULT TRUE, demo BOOLEAN NOT NULL DEFAULT FALSE,
 UNIQUE KEY uk_school_name(name)
);
CREATE TABLE IF NOT EXISTS product (
 id VARCHAR(64) PRIMARY KEY, school_id VARCHAR(64) NOT NULL, name VARCHAR(160) NOT NULL,
 category VARCHAR(40) NOT NULL, stage VARCHAR(40), part VARCHAR(20) NOT NULL, description VARCHAR(3000),
 image_urls_json TEXT NOT NULL, sale_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', size_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
 small_price DECIMAL(12,2) NOT NULL DEFAULT 0, large_price DECIMAL(12,2) NOT NULL DEFAULT 0,
 INDEX idx_product_school (school_id), FOREIGN KEY (school_id) REFERENCES school(id)
);
CREATE TABLE IF NOT EXISTS sku (
 id VARCHAR(64) PRIMARY KEY, product_id VARCHAR(64) NOT NULL, size VARCHAR(40) NOT NULL,
 stock_status VARCHAR(20) NOT NULL, price DECIMAL(12,2) NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 UNIQUE KEY uk_sku_size (product_id,size), FOREIGN KEY (product_id) REFERENCES product(id)
);
CREATE TABLE IF NOT EXISTS uniform_bundle (
 id VARCHAR(64) PRIMARY KEY, school_id VARCHAR(64) NOT NULL, name VARCHAR(160) NOT NULL,
 top_product_id VARCHAR(64) NOT NULL, bottom_product_id VARCHAR(64) NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 FOREIGN KEY (school_id) REFERENCES school(id), FOREIGN KEY (top_product_id) REFERENCES product(id), FOREIGN KEY (bottom_product_id) REFERENCES product(id)
);
CREATE TABLE IF NOT EXISTS app_user (
 id VARCHAR(64) PRIMARY KEY, username VARCHAR(100) NOT NULL, nickname VARCHAR(100), role VARCHAR(20) NOT NULL,
 password_hash VARCHAR(100) NOT NULL, created_at DATETIME(3) NOT NULL, openid VARCHAR(64), avatar_url VARCHAR(1000),
 UNIQUE KEY uk_username (username), UNIQUE KEY uk_openid (openid)
);
CREATE TABLE IF NOT EXISTS cart_item (
 id VARCHAR(64) PRIMARY KEY, user_id VARCHAR(64) NOT NULL, sku_id VARCHAR(64) NOT NULL,
 bundle_id VARCHAR(64), pair_sku_id VARCHAR(64), quantity INT NOT NULL, selected BOOLEAN NOT NULL DEFAULT TRUE,
 school_id VARCHAR(64) NOT NULL, school_name VARCHAR(160) NOT NULL, product_id VARCHAR(64) NOT NULL, product_name VARCHAR(160) NOT NULL,
 size VARCHAR(40) NOT NULL, image_url VARCHAR(1000), unit_price DECIMAL(12,2) NOT NULL, pair_product_name VARCHAR(160), pair_size VARCHAR(40), pair_unit_price DECIMAL(12,2) NOT NULL DEFAULT 0,
 INDEX idx_cart_user (user_id), FOREIGN KEY (user_id) REFERENCES app_user(id)
);
CREATE TABLE IF NOT EXISTS user_address (
 id VARCHAR(64) PRIMARY KEY, user_id VARCHAR(64) NOT NULL, recipient VARCHAR(100) NOT NULL, phone VARCHAR(40) NOT NULL,
 region VARCHAR(200), detail VARCHAR(500) NOT NULL, is_default BOOLEAN NOT NULL DEFAULT FALSE,
 INDEX idx_address_user (user_id), FOREIGN KEY (user_id) REFERENCES app_user(id)
);
CREATE TABLE IF NOT EXISTS mall_order (
 id VARCHAR(64) PRIMARY KEY, order_no VARCHAR(64) NOT NULL, user_id VARCHAR(64) NOT NULL,
 school_id VARCHAR(64) NOT NULL, school_name VARCHAR(160) NOT NULL, status VARCHAR(20) NOT NULL, payment_mode VARCHAR(20) NOT NULL,
 amount DECIMAL(12,2) NOT NULL, refund_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL, paid_at DATETIME(3), consignee VARCHAR(100), phone VARCHAR(40), address VARCHAR(1000),
 remark VARCHAR(1000), delivery_method VARCHAR(20) NOT NULL, tracking_no VARCHAR(100), shipping_note VARCHAR(1000),
 idempotency_key VARCHAR(100) NOT NULL, UNIQUE KEY uk_order_no(order_no), UNIQUE KEY uk_order_idempotency(user_id,idempotency_key),
 INDEX idx_order_school(school_id), INDEX idx_order_user(user_id), FOREIGN KEY (user_id) REFERENCES app_user(id)
);
CREATE TABLE IF NOT EXISTS order_item (
 id VARCHAR(64) PRIMARY KEY, order_id VARCHAR(64) NOT NULL, product_id VARCHAR(64) NOT NULL, product_name VARCHAR(160) NOT NULL,
 sku_id VARCHAR(64) NOT NULL, size VARCHAR(40) NOT NULL, image_url VARCHAR(1000), bundle_group VARCHAR(64),
 quantity INT NOT NULL, unit_price DECIMAL(12,2) NOT NULL, INDEX idx_item_order(order_id), FOREIGN KEY (order_id) REFERENCES mall_order(id)
);
CREATE TABLE IF NOT EXISTS order_cart_item (
 id VARCHAR(64) PRIMARY KEY, order_id VARCHAR(64) NOT NULL, cart_item_id VARCHAR(64) NOT NULL,
 sku_id VARCHAR(64) NOT NULL, bundle_id VARCHAR(64), pair_sku_id VARCHAR(64),
 quantity INT NOT NULL, remaining_quantity INT NOT NULL,
 UNIQUE KEY uk_order_cart_item(order_id,cart_item_id), INDEX idx_order_cart_source(cart_item_id),
 FOREIGN KEY (order_id) REFERENCES mall_order(id)
);
CREATE TABLE IF NOT EXISTS aftersale (
 id VARCHAR(64) PRIMARY KEY, user_id VARCHAR(64) NOT NULL, order_id VARCHAR(64) NOT NULL, order_no VARCHAR(64) NOT NULL,
 school_id VARCHAR(64) NOT NULL, school_name VARCHAR(160) NOT NULL, order_item_id VARCHAR(64) NOT NULL, product_name VARCHAR(160) NOT NULL,
 type VARCHAR(20) NOT NULL, status VARCHAR(20) NOT NULL, reason VARCHAR(2000) NOT NULL, target_size VARCHAR(40), note VARCHAR(2000),
 amount DECIMAL(12,2) NOT NULL DEFAULT 0, created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 INDEX idx_after_order(order_id), INDEX idx_after_school(school_id), INDEX idx_after_user(user_id), FOREIGN KEY (order_id) REFERENCES mall_order(id), FOREIGN KEY (order_item_id) REFERENCES order_item(id)
);
CREATE TABLE IF NOT EXISTS payment_event (
 id VARCHAR(64) PRIMARY KEY, order_id VARCHAR(64) NOT NULL, school_id VARCHAR(64) NOT NULL,
 idempotency_key VARCHAR(100) NOT NULL, payment_mode VARCHAR(20) NOT NULL, amount DECIMAL(12,2) NOT NULL, paid_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_payment_order(order_id), UNIQUE KEY uk_payment_key(idempotency_key), INDEX idx_payment_date(school_id,paid_at), FOREIGN KEY (order_id) REFERENCES mall_order(id)
);
CREATE TABLE IF NOT EXISTS refund_event (
 id VARCHAR(64) PRIMARY KEY, order_id VARCHAR(64) NOT NULL, school_id VARCHAR(64) NOT NULL,
 aftersale_id VARCHAR(64) NOT NULL, amount DECIMAL(12,2) NOT NULL, refunded_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_refund_after(aftersale_id), INDEX idx_refund_date(school_id,refunded_at), FOREIGN KEY (order_id) REFERENCES mall_order(id), FOREIGN KEY (aftersale_id) REFERENCES aftersale(id)
);
CREATE TABLE IF NOT EXISTS store_setting (
 id VARCHAR(64) PRIMARY KEY, store_name VARCHAR(160) NOT NULL, notice VARCHAR(2000), delivery_description VARCHAR(2000),
 contact_phone VARCHAR(100), after_sale_description VARCHAR(2000), home_banners_json TEXT
);
CREATE TABLE IF NOT EXISTS stock_change (
 id VARCHAR(64) PRIMARY KEY, product_id VARCHAR(64) NOT NULL, sku_id VARCHAR(64) NOT NULL, size VARCHAR(40) NOT NULL,
 old_status VARCHAR(20), new_status VARCHAR(20), operator_id VARCHAR(64) NOT NULL, changed_at DATETIME(3) NOT NULL,
 INDEX idx_stock_product(product_id,changed_at)
);
