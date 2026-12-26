-- Lateral metadata extensions, Mieru Cacao v1.0 contractual views (ext_views.*),
-- BI compatibility schema (ext_bi_compat.*), and canonical Cacao BI views (bi.rpt_cacao_*).
-- Zero core tables in public.* are altered.

CREATE TABLE IF NOT EXISTS ext_user_customer (
    user_customer_id BIGINT NOT NULL PRIMARY KEY REFERENCES usercustomer(id) ON DELETE CASCADE,
    person_type VARCHAR(32),
    farmer_status VARCHAR(32),
    max_production_quantity NUMERIC(14, 2),
    is_publicly_visible BOOLEAN,
    updated_at TIMESTAMP(6) NOT NULL
);

ALTER TABLE ext_plot
    ADD COLUMN IF NOT EXISTS cocoa_variety VARCHAR(64),
    ADD COLUMN IF NOT EXISTS certification_type_id BIGINT,
    ADD COLUMN IF NOT EXISTS certification_code VARCHAR(128),
    ADD COLUMN IF NOT EXISTS certification_label VARCHAR(255);

ALTER TABLE ext_stock_order
    ADD COLUMN IF NOT EXISTS moisture_weight_deduction NUMERIC(14, 2),
    ADD COLUMN IF NOT EXISTS organic_certification VARCHAR(255);

-- =====================================================================================
-- 1. Authorization & Mieru Cacao v1.0 Read-Only Contractual Views (ext_views.*)
-- =====================================================================================

CREATE OR REPLACE VIEW ext_views.v_auth_user_companies AS
SELECT
    u.id AS user_id,
    u.email AS user_email,
    u.role AS user_role,
    u.status AS user_status,
    cu.company_id,
    c.name AS company_name,
    cu.role AS company_role
FROM "User" u
LEFT JOIN companyuser cu ON cu.user_id = u.id
LEFT JOIN company c ON c.id = cu.company_id
WHERE u.status = 'ACTIVE';

CREATE OR REPLACE VIEW ext_views.v_integration_companies AS
SELECT
    c.id AS company_id,
    c.name,
    c.name AS business_name,
    c.abbreviation,
    c.status,
    COALESCE(ecs.settings, '{}') AS settings_json,
    ecs.updated_at
FROM company c
LEFT JOIN ext_company_settings ecs ON ecs.company_id = c.id
WHERE c.status = 'ACTIVE';

CREATE OR REPLACE VIEW ext_views.v_integration_facilities AS
SELECT
    f.id AS facility_id,
    f.company_id,
    COALESCE(
        NULLIF(trim(f.name), ''),
        (SELECT ft.name FROM facilitytranslation ft WHERE ft.facility_id = f.id AND ft.name IS NOT NULL AND trim(ft.name) <> '' ORDER BY CASE WHEN ft.language = 'ES' THEN 0 ELSE 1 END LIMIT 1),
        'Facility #' || f.id::text
    ) AS facility_name,
    COALESCE(f.iscollectionfacility, FALSE) AS is_collection_center,
    COALESCE(f.isdeactivated, FALSE) AS is_deactivated,
    fl.address_address AS address,
    fl.address_city AS city,
    fl.address_state AS state,
    fl.latitude,
    fl.longitude,
    f.updatetimestamp AS updated_at
FROM facility f
LEFT JOIN facilitylocation fl ON fl.id = f.facilitylocation_id
WHERE COALESCE(f.isdeactivated, FALSE) = FALSE;

CREATE OR REPLACE VIEW ext_views.v_integration_semi_products AS
SELECT
    sp.id AS semi_product_id,
    COALESCE(
        NULLIF(trim(sp.name), ''),
        (SELECT spt.name FROM semiproducttranslation spt WHERE spt.semiproduct_id = sp.id AND spt.name IS NOT NULL AND trim(spt.name) <> '' ORDER BY CASE WHEN spt.language = 'ES' THEN 0 ELSE 1 END LIMIT 1),
        'SemiProduct #' || sp.id::text
    ) AS semi_product_name,
    mut.code AS measure_unit_code,
    mut.label AS measure_unit_label,
    mut.weight AS measure_unit_weight
FROM semiproduct sp
LEFT JOIN measureunittype mut ON mut.id = sp.measurementunittype_id;

CREATE OR REPLACE VIEW ext_views.v_integration_farmers AS
SELECT
    uc.id AS farmer_id,
    uc.company_id,
    c.name AS company_name,
    uc.farmercompanyinternalid AS farmer_internal_id,
    uc.name,
    uc.surname,
    uc.gender,
    COALESCE(euc.farmer_status, 'ACTIVE') AS status,
    co.code AS country_code,
    ucl.address_address AS address,
    ucl.address_city AS city,
    ucl.address_state AS state,
    COALESCE(euc.is_publicly_visible, ucl.ispubliclyvisible, FALSE) AS is_publicly_visible,
    COALESCE(uc.farm_areaunit, 'ha') AS area_unit,
    uc.farm_totalcultivatedarea AS total_area,
    COALESCE(uc.farm_organic, FALSE) AS organic,
    COALESCE(
        euc.max_production_quantity,
        (SELECT SUM(ep.production_estimate) FROM plot p2 JOIN ext_plot ep ON ep.plot_id = p2.id WHERE p2.farmer_id = uc.id)
    ) AS max_production_quantity,
    euc.updated_at
FROM usercustomer uc
JOIN company c ON c.id = uc.company_id
LEFT JOIN usercustomerlocation ucl ON ucl.id = uc.usercustomerlocation_id
LEFT JOIN country co ON co.id = ucl.address_country_id
LEFT JOIN ext_user_customer euc ON euc.user_customer_id = uc.id
WHERE uc.type = 'FARMER';

CREATE OR REPLACE VIEW ext_views.v_integration_plots AS
SELECT
    p.id AS plot_id,
    p.farmer_id,
    uc.company_id,
    p.plotname AS plot_name,
    p.size,
    COALESCE(p.unit, 'ha') AS size_unit,
    p.numberofplants AS number_of_plants,
    p.geoid AS geo_id,
    ep.production_estimate,
    COALESCE(ep.estimate_unit, 'QQ') AS estimate_unit,
    ep.dpa_code,
    ep.cocoa_variety,
    ep.certification_type_id,
    ep.certification_code,
    ep.certification_label,
    COALESCE(euc.is_publicly_visible, ucl.ispubliclyvisible, FALSE) AS is_publicly_visible,
    COALESCE(p.lastupdated, ep.updated_at) AS updated_at
FROM plot p
JOIN usercustomer uc ON uc.id = p.farmer_id
LEFT JOIN usercustomerlocation ucl ON ucl.id = uc.usercustomerlocation_id
LEFT JOIN ext_user_customer euc ON euc.user_customer_id = uc.id
LEFT JOIN ext_plot ep ON ep.plot_id = p.id;

CREATE OR REPLACE VIEW ext_views.v_integration_plot_coordinates AS
SELECT
    pc.id AS coordinate_id,
    pc.plot_id,
    pc.latitude,
    pc.longitude
FROM plotcoordinate pc;

CREATE OR REPLACE VIEW ext_views.v_integration_deliveries AS
SELECT
    so.id AS delivery_id,
    eso.receipt_number AS delivery_receipt,
    so.company_id,
    c.name AS company_name,
    so.facility_id,
    COALESCE(
        NULLIF(trim(f.name), ''),
        (SELECT ft.name FROM facilitytranslation ft WHERE ft.facility_id = f.id AND ft.name IS NOT NULL AND trim(ft.name) <> '' ORDER BY CASE WHEN ft.language = 'ES' THEN 0 ELSE 1 END LIMIT 1)
    ) AS facility_name,
    so.producerusercustomer_id AS farmer_id,
    uc.farmercompanyinternalid AS farmer_internal_id,
    COALESCE(so.deliverytime, so.productiondate) AS delivery_date,
    so.semiproduct_id AS semi_product_id,
    COALESCE(
        NULLIF(trim(sp.name), ''),
        (SELECT spt.name FROM semiproducttranslation spt WHERE spt.semiproduct_id = sp.id AND spt.name IS NOT NULL AND trim(spt.name) <> '' ORDER BY CASE WHEN spt.language = 'ES' THEN 0 ELSE 1 END LIMIT 1)
    ) AS semi_product_name,
    eso.variety_code,
    COALESCE(eso.parcel_lot, bl.pinname) AS parcel_lot,
    eso.plot_id,
    COALESCE(so.organic, FALSE) AS organic,
    mut.code AS unit_code,
    so.totalgrossquantity AS gross_quantity,
    so.tare,
    so.damagedweightdeduction AS damaged_weight_deduction,
    eso.moisture_percentage,
    COALESCE(
        eso.moisture_weight_deduction,
        GREATEST(COALESCE(so.totalgrossquantity, 0) - COALESCE(so.tare, 0) - COALESCE(so.damagedweightdeduction, 0) - COALESCE(so.totalquantity, 0), 0)
    ) AS moisture_weight_deduction,
    so.totalquantity AS net_quantity,
    (eso.canceled_at IS NOT NULL OR COALESCE(so.isavailable, TRUE) = FALSE AND eso.canceled_at IS NOT NULL) AS is_canceled,
    so.creationtimestamp AS created_at,
    so.updatetimestamp AS updated_at
FROM stockorder so
JOIN company c ON c.id = so.company_id
LEFT JOIN facility f ON f.id = so.facility_id
LEFT JOIN usercustomer uc ON uc.id = so.producerusercustomer_id
LEFT JOIN semiproduct sp ON sp.id = so.semiproduct_id
LEFT JOIN measureunittype mut ON mut.id = so.measurementunittype_id
LEFT JOIN batchlocation bl ON bl.id = so.productionlocation_id
LEFT JOIN ext_stock_order eso ON eso.stock_order_id = so.id
WHERE so.ordertype = 'PURCHASE_ORDER';

CREATE OR REPLACE VIEW ext_views.v_integration_shipments AS
SELECT
    so.id AS shipment_id,
    so.internallotnumber AS internal_lot_number,
    so.orderid AS order_id,
    so.qrcodetag AS qr_code_tag,
    so.sacnumber AS sac_number,
    COALESCE(so.deliverytime, so.productiondate) AS shipment_date,
    so.company_id,
    c.name AS company_name,
    so.facility_id,
    COALESCE(
        NULLIF(trim(f.name), ''),
        (SELECT ft.name FROM facilitytranslation ft WHERE ft.facility_id = f.id AND ft.name IS NOT NULL AND trim(ft.name) <> '' ORDER BY CASE WHEN ft.language = 'ES' THEN 0 ELSE 1 END LIMIT 1)
    ) AS facility_name,
    so.consumercompanycustomer_id AS buyer_id,
    cc.name AS buyer_name,
    so.semiproduct_id AS semi_product_id,
    COALESCE(
        NULLIF(trim(sp.name), ''),
        (SELECT spt.name FROM semiproducttranslation spt WHERE spt.semiproduct_id = sp.id AND spt.name IS NOT NULL AND trim(spt.name) <> '' ORDER BY CASE WHEN spt.language = 'ES' THEN 0 ELSE 1 END LIMIT 1)
    ) AS semi_product_name,
    so.totalquantity AS quantity,
    mut.code AS unit_code,
    COALESCE(so.organic, FALSE) AS organic,
    so.updatetimestamp AS updated_at
FROM stockorder so
JOIN company c ON c.id = so.company_id
LEFT JOIN facility f ON f.id = so.facility_id
LEFT JOIN companycustomer cc ON cc.id = so.consumercompanycustomer_id
LEFT JOIN semiproduct sp ON sp.id = so.semiproduct_id
LEFT JOIN measureunittype mut ON mut.id = so.measurementunittype_id
LEFT JOIN ext_stock_order eso ON eso.stock_order_id = so.id
WHERE so.ordertype <> 'PURCHASE_ORDER'
  AND eso.canceled_at IS NULL;

CREATE OR REPLACE VIEW ext_views.v_integration_deletions AS
SELECT
    CASE WHEN so.ordertype = 'PURCHASE_ORDER' THEN 'delivery' ELSE 'shipment' END AS entity,
    so.id AS entity_id,
    so.company_id,
    eso.canceled_at AS deleted_at,
    COALESCE(eso.cancellation_reason, 'STOCK_ORDER_CANCELED') AS reason
FROM ext_stock_order eso
JOIN stockorder so ON so.id = eso.stock_order_id
WHERE eso.canceled_at IS NOT NULL;

-- =====================================================================================
-- 2. BI Compatibility Schema (ext_bi_compat.*) & Canonical Cacao BI Views (bi.rpt_cacao_*)
--    Allows inatrace-bi/script/cacao_bi_cube.sql (+ cube_unocace.sql / cube_fortaleza.sql)
--    to execute unmodified via `SET search_path TO ext_bi_compat, public;`
-- =====================================================================================

CREATE SCHEMA IF NOT EXISTS ext_bi_compat;

CREATE OR REPLACE VIEW ext_bi_compat.company AS
SELECT
    c.*,
    COALESCE(NULLIF(trim(ecs.settings), ''), '{}')::jsonb AS configuration
FROM public.company c
LEFT JOIN public.ext_company_settings ecs ON ecs.company_id = c.id;

CREATE OR REPLACE VIEW ext_bi_compat.usercustomer AS
SELECT
    uc.*,
    COALESCE(euc.person_type, 'NATURAL')::varchar(32) AS persontype,
    COALESCE(euc.farmer_status, 'ACTIVE')::varchar(32) AS status,
    COALESCE(
        euc.max_production_quantity,
        (SELECT SUM(ep.production_estimate) FROM public.plot p2 JOIN public.ext_plot ep ON ep.plot_id = p2.id WHERE p2.farmer_id = uc.id)
    )::numeric(14, 2) AS farm_maxproductionquantity
FROM public.usercustomer uc
LEFT JOIN public.ext_user_customer euc ON euc.user_customer_id = uc.id;

CREATE OR REPLACE VIEW ext_bi_compat.plot AS
SELECT
    p.*,
    ep.production_estimate AS productionestimate,
    ep.cocoa_variety AS cocoavariety,
    ep.certification_type_id AS certificationtype_id
FROM public.plot p
LEFT JOIN public.ext_plot ep ON ep.plot_id = p.id;

CREATE OR REPLACE VIEW ext_bi_compat.stockorder AS
SELECT
    so.*,
    eso.moisture_percentage AS moisturepercentage,
    COALESCE(
        eso.moisture_weight_deduction,
        GREATEST(COALESCE(so.totalgrossquantity, 0) - COALESCE(so.tare, 0) - COALESCE(so.damagedweightdeduction, 0) - COALESCE(so.totalquantity, 0), 0)
    )::numeric(14, 2) AS moistureweightdeduction,
    so.totalquantity AS netquantity,
    so.damagedpricededuction AS finalpricediscount,
    EXTRACT(WEEK FROM COALESCE(so.deliverytime, so.productiondate))::integer AS weeknumber,
    COALESCE(eso.parcel_lot, bl.pinname) AS parcellot,
    eso.variety_code AS variety,
    eso.organic_certification AS organiccertification,
    eso.receipt_number AS deliveryreceipt,
    CASE WHEN eso.canceled_at IS NOT NULL THEN 'CANCELED' ELSE 'ACTIVE' END::varchar(32) AS status
FROM public.stockorder so
LEFT JOIN public.ext_stock_order eso ON eso.stock_order_id = so.id
LEFT JOIN public.batchlocation bl ON bl.id = so.productionlocation_id;

CREATE OR REPLACE VIEW ext_bi_compat.plotdeforestationanalysis AS
SELECT
    epda.id,
    epda.plot_id,
    epda.status,
    epda.risk_level AS riskpcrop,
    CASE WHEN UPPER(epda.risk_level) = 'LOW' THEN 'no'::varchar(32) ELSE 'high'::varchar(32) END AS indicatordisturbanceafter2020,
    'no'::varchar(32) AS indicatordisturbancebefore2020,
    'yes'::varchar(32) AS indicatortreecover,
    NULL::numeric AS area,
    NULL::varchar(128) AS whisptoken,
    epda.analyzed_at AS completedat
FROM public.ext_plot_deforestation_analysis epda;

CREATE OR REPLACE VIEW ext_bi_compat.usercustomerlocation AS SELECT * FROM public.usercustomerlocation;
CREATE OR REPLACE VIEW ext_bi_compat.facility AS SELECT * FROM public.facility;
CREATE OR REPLACE VIEW ext_bi_compat.facilitytranslation AS SELECT * FROM public.facilitytranslation;
CREATE OR REPLACE VIEW ext_bi_compat.semiproduct AS SELECT * FROM public.semiproduct;
CREATE OR REPLACE VIEW ext_bi_compat.semiproducttranslation AS SELECT * FROM public.semiproducttranslation;
CREATE OR REPLACE VIEW ext_bi_compat.measureunittype AS SELECT * FROM public.measureunittype;
CREATE OR REPLACE VIEW ext_bi_compat."transaction" AS SELECT * FROM public."transaction";
CREATE OR REPLACE VIEW ext_bi_compat.processingorder AS SELECT * FROM public.processingorder;
CREATE OR REPLACE VIEW ext_bi_compat.processingaction AS SELECT * FROM public.processingaction;
CREATE OR REPLACE VIEW ext_bi_compat.plotcoordinate AS SELECT * FROM public.plotcoordinate;
CREATE OR REPLACE VIEW ext_bi_compat.payment AS SELECT * FROM public.payment;
CREATE OR REPLACE VIEW ext_bi_compat.companycustomer AS SELECT * FROM public.companycustomer;
CREATE OR REPLACE VIEW ext_bi_compat.processingevidencefield AS SELECT * FROM public.processingevidencefield;
CREATE OR REPLACE VIEW ext_bi_compat.stockorderpefieldvalue AS SELECT * FROM public.stockorderpefieldvalue;

-- Baseline analytical views in schema bi.* (superseded seamlessly when full inatrace-bi cube is applied)
CREATE OR REPLACE VIEW bi.rpt_cacao_acopio_semanal AS
SELECT
    d.company_id AS organization_id,
    d.facility_id,
    d.facility_name,
    EXTRACT(YEAR FROM d.delivery_date)::integer AS collection_year,
    EXTRACT(WEEK FROM d.delivery_date)::integer AS collection_week,
    COUNT(*) AS deliveries_count,
    SUM(COALESCE(d.gross_quantity, 0)) AS total_gross_quantity,
    SUM(COALESCE(d.net_quantity, 0)) AS total_net_quantity
FROM ext_views.v_integration_deliveries d
WHERE d.is_canceled = FALSE
GROUP BY d.company_id, d.facility_id, d.facility_name,
         EXTRACT(YEAR FROM d.delivery_date), EXTRACT(WEEK FROM d.delivery_date);

CREATE OR REPLACE VIEW bi.rpt_cacao_process_performance AS
SELECT
    s.company_id AS organization_id,
    s.shipment_id AS stock_order_id,
    s.facility_id,
    s.facility_name,
    s.internal_lot_number,
    s.semi_product_name,
    s.shipment_date,
    s.quantity,
    s.unit_code
FROM ext_views.v_integration_shipments s;

CREATE OR REPLACE VIEW bi.rpt_cacao_capacity_anomalies AS
SELECT
    p.company_id AS organization_id,
    p.farmer_id,
    p.plot_id,
    p.plot_name,
    p.production_estimate,
    p.estimate_unit,
    COALESCE(SUM(d.net_quantity), 0) AS delivered_net_quantity
FROM ext_views.v_integration_plots p
LEFT JOIN ext_views.v_integration_deliveries d
  ON d.plot_id = p.plot_id AND d.is_canceled = FALSE
GROUP BY p.company_id, p.farmer_id, p.plot_id, p.plot_name, p.production_estimate, p.estimate_unit;

CREATE OR REPLACE VIEW bi.rpt_cacao_payment_reconciliation AS
SELECT
    so.company_id AS organization_id,
    so.stock_order_id,
    so.farmer_id,
    so.delivery_date,
    so.net_quantity,
    so.price_per_unit,
    so.cost,
    so.paid,
    so.balance,
    so.currency
FROM ext_views.v_active_stock_orders so
WHERE so.order_type = 'PURCHASE_ORDER';

CREATE OR REPLACE VIEW bi.rpt_cacao_agrocalidad_guia AS
SELECT
    d.company_id AS organization_id,
    d.company_name AS operator_name,
    d.delivery_id AS stock_order_id,
    d.delivery_date,
    d.facility_name,
    d.farmer_internal_id,
    d.parcel_lot,
    COALESCE(p.dpa_code, '999999') AS dpa_inec_code,
    d.semi_product_name,
    d.net_quantity,
    d.unit_code
FROM ext_views.v_integration_deliveries d
LEFT JOIN ext_views.v_integration_plots p ON p.plot_id = d.plot_id
WHERE d.is_canceled = FALSE;

CREATE OR REPLACE VIEW bi.rpt_cacao_compras_certificadas AS
SELECT
    so.company_id AS organization_id,
    so.stock_order_id,
    so.receipt_number AS delivery_receipt,
    so.farmer_id,
    so.parcel_lot,
    so.variety_code,
    so.organic,
    so.delivery_date,
    so.gross_quantity,
    so.tare,
    so.moisture_percentage,
    so.damaged_weight_deduction,
    so.net_quantity,
    so.price_per_unit,
    so.cost
FROM ext_views.v_active_stock_orders so
WHERE so.order_type = 'PURCHASE_ORDER'
  AND COALESCE(so.organic, FALSE) = TRUE;

CREATE OR REPLACE VIEW bi.rpt_cacao_beneficio_fortaleza AS
SELECT
    so.company_id AS organization_id,
    so.stock_order_id,
    so.facility_id,
    so.order_type,
    so.internal_lot_number,
    so.production_date,
    so.gross_quantity,
    so.net_quantity,
    so.available_quantity,
    so.measure_unit_code
FROM ext_views.v_active_stock_orders so;
