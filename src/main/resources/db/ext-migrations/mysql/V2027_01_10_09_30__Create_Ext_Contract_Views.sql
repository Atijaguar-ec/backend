-- Contractual read-only views on MySQL 8.4 (prefixed ext_v_* inside the default database for MySQL CI parity).

CREATE OR REPLACE VIEW ext_v_company_settings AS
SELECT
    c.id AS company_id,
    c.name AS company_name,
    c.abbreviation AS company_abbreviation,
    c.status AS company_status,
    COALESCE(ecs.settings, '{}') AS settings_json,
    ecs.updated_at
FROM Company c
LEFT JOIN ext_company_settings ecs ON ecs.company_id = c.id;

CREATE OR REPLACE VIEW ext_v_active_stock_orders AS
SELECT
    so.id AS stock_order_id,
    so.company_id,
    so.facility_id,
    so.producerUserCustomer_id AS farmer_id,
    so.semiProduct_id AS semi_product_id,
    so.finalProduct_id AS final_product_id,
    so.orderType AS order_type,
    so.identifier,
    so.internalLotNumber AS internal_lot_number,
    so.qrCodeTag AS qr_code_tag,
    so.totalGrossQuantity AS gross_quantity,
    so.tare,
    so.damagedWeightDeduction AS damaged_weight_deduction,
    so.totalQuantity AS net_quantity,
    so.fulfilledQuantity AS fulfilled_quantity,
    so.availableQuantity AS available_quantity,
    so.productionDate AS production_date,
    so.deliveryTime AS delivery_date,
    so.comments,
    eso.plot_id,
    eso.parcel_lot,
    eso.moisture_percentage,
    eso.variety_code,
    eso.receipt_number,
    eso.quota_year
FROM StockOrder so
LEFT JOIN ext_stock_order eso ON eso.stock_order_id = so.id
WHERE eso.canceled_at IS NULL;
