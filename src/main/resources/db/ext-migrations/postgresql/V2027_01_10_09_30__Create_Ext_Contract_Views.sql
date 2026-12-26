-- Contractual read-only SQL views consumed by inatrace-satellite via PostgreSQL role inatrace_ro.
-- Shields BI, Mieru Cacao (/api/integration/v1) and regulatory adapters from internal core table changes in v4/v5.

CREATE SCHEMA IF NOT EXISTS ext_views;
CREATE SCHEMA IF NOT EXISTS bi;

CREATE OR REPLACE VIEW ext_views.v_company_settings AS
SELECT
    c.id AS company_id,
    c.name AS company_name,
    c.abbreviation AS company_abbreviation,
    c.status AS company_status,
    COALESCE(ecs.settings, '{}') AS settings_json,
    ecs.updated_at
FROM company c
LEFT JOIN ext_company_settings ecs ON ecs.company_id = c.id;

CREATE OR REPLACE VIEW ext_views.v_active_stock_orders AS
SELECT
    so.id AS stock_order_id,
    so.company_id,
    so.facility_id,
    so.producerusercustomer_id AS farmer_id,
    so.representativeofproducerusercustomer_id AS collector_id,
    so.semiproduct_id AS semi_product_id,
    so.finalproduct_id AS final_product_id,
    so.measurementunittype_id AS measure_unit_type_id,
    mut.code AS measure_unit_code,
    mut.weight AS measure_unit_kg_factor,
    so.ordertype AS order_type,
    so.identifier,
    so.internallotnumber AS internal_lot_number,
    so.qrcodetag AS qr_code_tag,
    so.repackedoriginstockorderid AS repacked_origin_stock_order_id,
    so.processingorder_id AS processing_order_id,
    so.totalgrossquantity AS gross_quantity,
    so.tare,
    so.damagedweightdeduction AS damaged_weight_deduction,
    so.totalquantity AS net_quantity,
    so.fulfilledquantity AS fulfilled_quantity,
    so.availablequantity AS available_quantity,
    so.priceperunit AS price_per_unit,
    so.currency,
    so.cost,
    so.paid,
    so.balance,
    so.organic,
    so.womenshare AS women_share,
    so.productiondate AS production_date,
    so.deliverytime AS delivery_date,
    so.sacnumber AS sac_number,
    so.comments,
    eso.plot_id,
    eso.parcel_lot,
    eso.moisture_percentage,
    eso.variety_code,
    eso.receipt_number,
    eso.quota_year
FROM stockorder so
LEFT JOIN measureunittype mut ON mut.id = so.measurementunittype_id
LEFT JOIN ext_stock_order eso ON eso.stock_order_id = so.id
WHERE eso.canceled_at IS NULL
  AND COALESCE(so.isavailable, TRUE) = TRUE;

CREATE OR REPLACE VIEW ext_views.v_lot_dag_edges AS
SELECT
    t.id AS transaction_id,
    t.company_id,
    t.sourcestockorder_id AS source_stock_order_id,
    t.targetprocessingorder_id AS processing_order_id,
    target_so.id AS target_stock_order_id,
    po.processingdate AS processing_date,
    pa.type AS processing_action_type,
    t.outputquantity AS consumed_quantity,
    t.status AS transaction_status
FROM transaction t
JOIN processingorder po ON po.id = t.targetprocessingorder_id
JOIN processingaction pa ON pa.id = po.processingaction_id
JOIN stockorder target_so ON target_so.processingorder_id = po.id
LEFT JOIN ext_stock_order src_ext ON src_ext.stock_order_id = t.sourcestockorder_id
LEFT JOIN ext_stock_order dst_ext ON dst_ext.stock_order_id = target_so.id
WHERE src_ext.canceled_at IS NULL
  AND dst_ext.canceled_at IS NULL
  AND COALESCE(t.status, '') <> 'CANCELED';

CREATE OR REPLACE VIEW ext_views.v_farmer_plots_geo AS
SELECT
    p.id AS plot_id,
    uc.company_id,
    p.farmer_id,
    uc.farmercompanyinternalid AS farmer_internal_id,
    uc.name AS farmer_name,
    uc.surname AS farmer_surname,
    p.plotname AS plot_name,
    p.size AS area_size,
    p.unit AS area_unit,
    p.geoid AS geo_id,
    ep.production_estimate,
    ep.estimate_unit,
    ep.dpa_code
FROM plot p
JOIN usercustomer uc ON uc.id = p.farmer_id
LEFT JOIN ext_plot ep ON ep.plot_id = p.id;

CREATE OR REPLACE VIEW bi.v_cacao_deliveries AS
SELECT *
FROM ext_views.v_active_stock_orders
WHERE order_type = 'PURCHASE_ORDER';
