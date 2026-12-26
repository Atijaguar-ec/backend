-- Lateral metadata columns for PG16->PG18 lossless preservation on MySQL 8.4 (CI parity).
-- Uses information_schema.COLUMNS checks because Hibernate ddl-auto=update runs before Flyway on fresh installs.

CREATE TABLE IF NOT EXISTS ext_user_customer (
    user_customer_id BIGINT NOT NULL PRIMARY KEY,
    person_type VARCHAR(32),
    farmer_status VARCHAR(32),
    max_production_quantity DECIMAL(14, 2),
    is_publicly_visible BIT(1),
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_ext_uc_usercustomer FOREIGN KEY (user_customer_id) REFERENCES UserCustomer(id) ON DELETE CASCADE
);

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_plot' AND COLUMN_NAME = 'cocoa_variety') = 0,
    'ALTER TABLE ext_plot ADD COLUMN cocoa_variety VARCHAR(64)', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_plot' AND COLUMN_NAME = 'certification_type_id') = 0,
    'ALTER TABLE ext_plot ADD COLUMN certification_type_id BIGINT', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_plot' AND COLUMN_NAME = 'certification_code') = 0,
    'ALTER TABLE ext_plot ADD COLUMN certification_code VARCHAR(128)', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_plot' AND COLUMN_NAME = 'certification_label') = 0,
    'ALTER TABLE ext_plot ADD COLUMN certification_label VARCHAR(255)', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_stock_order' AND COLUMN_NAME = 'moisture_weight_deduction') = 0,
    'ALTER TABLE ext_stock_order ADD COLUMN moisture_weight_deduction DECIMAL(14, 2)', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ext_stock_order' AND COLUMN_NAME = 'organic_certification') = 0,
    'ALTER TABLE ext_stock_order ADD COLUMN organic_certification VARCHAR(255)', 'SELECT 1');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
