-- Lateral tables for neutral extension module (@Profile("ext")) on MySQL 8.4.
-- Matches PhysicalNamingStrategyStandardImpl CamelCase core table names on Linux MySQL.

CREATE TABLE IF NOT EXISTS ext_company_settings (
    company_id BIGINT NOT NULL PRIMARY KEY,
    settings LONGTEXT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_ext_company_settings_company FOREIGN KEY (company_id) REFERENCES Company(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS ext_plot (
    plot_id BIGINT NOT NULL PRIMARY KEY,
    production_estimate DECIMAL(14, 2),
    estimate_unit VARCHAR(32),
    dpa_code VARCHAR(16),
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_ext_plot_plot FOREIGN KEY (plot_id) REFERENCES Plot(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS ext_stock_order (
    stock_order_id BIGINT NOT NULL PRIMARY KEY,
    plot_id BIGINT,
    parcel_lot VARCHAR(255),
    moisture_percentage DECIMAL(5, 2),
    variety_code VARCHAR(64),
    receipt_number VARCHAR(64),
    quota_year INT,
    canceled_at DATETIME(6),
    cancellation_reason LONGTEXT,
    canceled_by_user_id BIGINT,
    CONSTRAINT fk_ext_stock_order_so FOREIGN KEY (stock_order_id) REFERENCES StockOrder(id) ON DELETE CASCADE,
    CONSTRAINT fk_ext_stock_order_plot FOREIGN KEY (plot_id) REFERENCES Plot(id) ON DELETE SET NULL,
    INDEX idx_ext_stock_order_plot_year (plot_id, quota_year),
    INDEX idx_ext_stock_order_receipt (receipt_number)
);

CREATE TABLE IF NOT EXISTS ext_delivery_receipt_sequence (
    company_id BIGINT NOT NULL,
    receipt_year INT NOT NULL,
    last_number BIGINT NOT NULL,
    PRIMARY KEY (company_id, receipt_year),
    CONSTRAINT fk_ext_receipt_seq_company FOREIGN KEY (company_id) REFERENCES Company(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS ext_plot_deforestation_analysis (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    plot_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    cutoff_date DATE NOT NULL,
    raw_payload LONGTEXT NOT NULL,
    analyzed_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_ext_whisp_plot FOREIGN KEY (plot_id) REFERENCES Plot(id) ON DELETE CASCADE,
    INDEX idx_ext_whisp_plot (plot_id, analyzed_at)
);

CREATE TABLE IF NOT EXISTS ext_processing_sync_ledger (
    idempotency_key VARCHAR(128) NOT NULL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    processing_order_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_ext_sync_company FOREIGN KEY (company_id) REFERENCES Company(id) ON DELETE CASCADE,
    CONSTRAINT fk_ext_sync_po FOREIGN KEY (processing_order_id) REFERENCES ProcessingOrder(id) ON DELETE CASCADE
);
