package com.abelium.inatrace.components.bi;

import com.abelium.inatrace.components.bi.api.ApiBiDashboard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Catalog of official Superset dashboards and authorized bi.* views per tenant.
 * Reads from PostgreSQL bi_catalog tables synced by Superset provisioning when
 * available, with strict cross-tenant guards and static Java fallback.
 */
@Component
public class BiOfficialCatalog {

	private static final Logger log = LoggerFactory.getLogger(BiOfficialCatalog.class);

	public static final List<String> ALL_COMPANY_ROLES = List.of(
			"USER", "COMPANY_ADMIN", "REGIONAL_ADMIN", "SYSTEM_ADMIN"
	);

	public static final Set<String> VALID_ALLOWED_ROLES = Set.copyOf(ALL_COMPANY_ROLES);

	@PersistenceContext
	private EntityManager em;

	public BiOfficialCatalog() {
	}

	BiOfficialCatalog(EntityManager em) {
		this.em = em;
	}

	private static final List<String> FORTALEZA_ALLOWED_DATASETS = List.of(
			"bi.rpt_cacao_arqueo_bascula_fortaleza",
			"bi.rpt_cacao_beneficio_fortaleza",
			"bi.rpt_cacao_existencia_bodega_fortaleza",
			"bi.rpt_cacao_salidas_despachos_fortaleza",
			"bi.rpt_cacao_cuarentena_rendimiento_fortaleza"
	);

	private static final List<String> UNOCACE_ALLOWED_DATASETS = List.of(
			"bi.fact_cacao_purchase",
			"bi.rpt_cacao_acopio_semanal",
			"bi.fact_cacao_process",
			"bi.rpt_cacao_process_performance",
			"bi.fact_cacao_plot",
			"bi.fact_cacao_dispatch_export",
			"bi.rpt_cacao_capacity_anomalies",
			"bi.rpt_cacao_payment_reconciliation",
			"bi.rpt_cacao_agrocalidad_guia",
			"bi.rpt_cacao_compras_certificadas",
			"bi.rpt_cacao_cupos_organicos_unocace_indicadores",
			"bi.rpt_cacao_cupos_organicos_unocace_trazabilidad",
			"bi.rpt_cacao_cupos_organicos_unocace_mensual",
			"bi.rpt_cacao_eudr_unocace_resumen",
			"bi.rpt_cacao_eudr_unocace_lotes",
			"bi.rpt_cacao_eudr_unocace_parcelas",
			"bi.rpt_cacao_eudr_unocace_lote_parcelas"
	);

	public List<ApiBiDashboard> getOfficialDashboards(String organizationSlug, String environment) {
		String org = normalize(organizationSlug);
		String env = StringUtils.defaultIfBlank(normalize(environment), "staging");
		if (StringUtils.isBlank(org)) {
			return List.of();
		}

		List<ApiBiDashboard> fromDb = loadOfficialDashboardsFromDb(org, env);
		if (!fromDb.isEmpty()) {
			return fromDb;
		}

		if ("fortaleza".equals(org)) {
			return List.of(
					new ApiBiDashboard(
							"fortaleza-cacao-arqueo-bascula-" + env,
							"REGISTRO DE PESO POR PRODUCTOR",
							"Informe de Arqueo de Peso de Bascula.",
							true,
							10,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-fermentacion-" + env,
							"REG. RECEPCIÓN Y FERMENTACIÓN",
							"REG. DE RECEPCIÓN Y PROCESO DE FERMENTACIÓN.",
							true,
							20,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-almacenamiento-" + env,
							"REG. INGRESO ALMACENAMIENTO",
							"DATOS DE INGRESO EN ALMACENAMIENTO.",
							true,
							30,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-secado-" + env,
							"REG. SECADO",
							"REG. DE PROCESO DE SECADO.",
							true,
							40,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-existencia-" + env,
							"CACAO EN EXISTENCIA",
							"SALDO / EXISTENCIA.",
							true,
							50,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-salidas-" + env,
							"REGISTRO DE SALIDA",
							"DATOS DE SALIDA.",
							true,
							60,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"fortaleza-cacao-cuarentena-calificacion-" + env,
							"Cuarentena y Calificación",
							"PRODUCTORES EN CUARENTENA y REGISTRO DE INGRESO DE CACAO EN BABA Y OBTENIDO EN SECO POR SEMANA Y CALIFICACION.",
							true,
							70,
							ALL_COMPANY_ROLES
					)
			);
		}

		if ("unocace".equals(org)) {
			return List.of(
					new ApiBiDashboard(
							"unocace-cacao-agrocalidad-guia-" + env,
							"Agrocalidad (Sistema GUIA)",
							"Reporte regulatorio oficial para exportación al Sistema GUIA.",
							true,
							10,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-compras-certificadas-" + env,
							"Compras Certificadas",
							"Desglose por certificación (Orgánico, Transición, Convencional Fairtrade).",
							true,
							20,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-cupos-organicos-" + env,
							"Control de Cupos Orgánicos (UE 2018/848)",
							"Seguimiento de cupos anuales, alertas 80-99%/100% y tope $27,000 (ciclo 2026-2027).",
							true,
							25,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-eudr-" + env,
							"Cumplimiento EUDR (UE 2023/1115)",
							"Auditoría geodésica Art. 9, estado satelital Whisp y trazabilidad DAG lote-parcela.",
							true,
							28,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-acopio-calidad-" + env,
							"Acopio Semanal & Calidad",
							"Evolución semanal de compras por variedad.",
							true,
							30,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-procesos-rendimientos-" + env,
							"Rendimientos & Procesamiento",
							"Rendimientos de transformación y trazabilidad de lotes procesados.",
							true,
							40,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-productores-parcelas-" + env,
							"Productores & Parcelas",
							"Georreferenciación y distribución de parcelas de productores.",
							true,
							50,
							ALL_COMPANY_ROLES
					),
					new ApiBiDashboard(
							"unocace-cacao-pagos-conciliacion-" + env,
							"Liquidación & Pagos",
							"Conciliación de pagos frente a costos de compra registrados.",
							true,
							60,
							ALL_COMPANY_ROLES
					)
			);
		}

		return List.of();
	}

	public List<String> getAllowedDatasets(String organizationSlug) {
		String org = normalize(organizationSlug);
		if (StringUtils.isBlank(org)) {
			return List.of();
		}
		List<String> fromDb = loadAllowedDatasetsFromDb(org);
		if (!fromDb.isEmpty()) {
			return fromDb;
		}
		if ("fortaleza".equals(org)) {
			return FORTALEZA_ALLOWED_DATASETS;
		}
		if ("unocace".equals(org)) {
			return UNOCACE_ALLOWED_DATASETS;
		}
		return List.of();
	}

	private boolean hasBiCatalogTables() {
		if (em == null) {
			return false;
		}
		try {
			Object result = em.createNativeQuery(
					"SELECT to_regclass('bi_catalog.official_dashboard') IS NOT NULL " +
							"AND to_regclass('bi_catalog.allowed_dataset') IS NOT NULL"
			).getSingleResult();
			if (result instanceof Boolean flag) {
				return flag;
			}
			return result != null && Boolean.parseBoolean(result.toString());
		} catch (Exception ex) {
			log.debug("bi_catalog check skipped, using Java catalog fallback: {}", ex.getMessage());
			return false;
		}
	}

	@SuppressWarnings("unchecked")
	private List<ApiBiDashboard> loadOfficialDashboardsFromDb(String org, String env) {
		if (!hasBiCatalogTables()) {
			return List.of();
		}
		try {
			List<Object[]> rows = em.createNativeQuery(
							"SELECT slug, label, description, sort_order, allowed_roles " +
									"FROM bi_catalog.official_dashboard " +
									"WHERE organization_slug = :org AND environment = :env AND enabled = TRUE " +
									"ORDER BY sort_order ASC, slug ASC"
					)
					.setParameter("org", org)
					.setParameter("env", env)
					.getResultList();
			List<ApiBiDashboard> result = new ArrayList<>();
			for (Object[] row : rows) {
				if (row == null || row.length < 5) {
					continue;
				}
				String slug = normalize(row[0] != null ? row[0].toString() : null);
				if (!isReservedOfficialPrefix(org, slug) || isForbiddenForOrganization(org, slug)) {
					log.warn("Ignoring forbidden/cross-tenant bi_catalog.official_dashboard row slug='{}' for org='{}'", slug, org);
					continue;
				}
				String label = row[1] != null ? row[1].toString() : slug;
				String description = row[2] != null ? row[2].toString() : "";
				Integer sortOrder = row[3] instanceof Number num ? num.intValue() : 100;
				List<String> roles = parseAllowedRoles(row[4] != null ? row[4].toString() : null);
				result.add(new ApiBiDashboard(slug, label, description, true, sortOrder, roles));
			}
			return result.isEmpty() ? List.of() : List.copyOf(result);
		} catch (Exception ex) {
			log.warn("Failed reading bi_catalog.official_dashboard for org='{}', falling back to Java catalog: {}", org, ex.getMessage());
			return List.of();
		}
	}

	@SuppressWarnings("unchecked")
	private List<String> loadAllowedDatasetsFromDb(String org) {
		if (!hasBiCatalogTables()) {
			return List.of();
		}
		try {
			List<Object> rows = em.createNativeQuery(
							"SELECT dataset_key " +
									"FROM bi_catalog.allowed_dataset " +
									"WHERE organization_slug = :org AND enabled = TRUE " +
									"ORDER BY sort_order ASC, dataset_key ASC"
					)
					.setParameter("org", org)
					.getResultList();
			List<String> result = new ArrayList<>();
			for (Object row : rows) {
				if (row == null) {
					continue;
				}
				String key = normalize(row.toString());
				if (isForbiddenDatasetForOrganization(org, key)) {
					log.warn("Ignoring forbidden/cross-tenant bi_catalog.allowed_dataset row key='{}' for org='{}'", key, org);
					continue;
				}
				result.add(key);
			}
			return result.isEmpty() ? List.of() : List.copyOf(result);
		} catch (Exception ex) {
			log.warn("Failed reading bi_catalog.allowed_dataset for org='{}', falling back to Java catalog: {}", org, ex.getMessage());
			return List.of();
		}
	}

	private static boolean isForbiddenDatasetForOrganization(String org, String datasetKey) {
		if (StringUtils.isBlank(org) || StringUtils.isBlank(datasetKey) || !datasetKey.startsWith("bi.")) {
			return true;
		}
		if ("fortaleza".equals(org)) {
			return "bi.rpt_cacao_compras_certificadas".equals(datasetKey) || datasetKey.contains("unocace");
		}
		if ("unocace".equals(org)) {
			return datasetKey.contains("fortaleza");
		}
		return true;
	}

	private static List<String> parseAllowedRoles(String rawRoles) {
		if (StringUtils.isBlank(rawRoles)) {
			return ALL_COMPANY_ROLES;
		}
		List<String> parsed = Arrays.stream(rawRoles.split(","))
				.map(String::trim)
				.filter(StringUtils::isNotBlank)
				.filter(VALID_ALLOWED_ROLES::contains)
				.distinct()
				.toList();
		return parsed.isEmpty() ? ALL_COMPANY_ROLES : parsed;
	}

	private static final Set<String> FORTALEZA_EXCLUSIVE_SLUG_TOKENS = Set.of(
			"arqueo-bascula",
			"fermentacion",
			"almacenamiento",
			"secado",
			"existencia",
			"salidas",
			"cuarentena-calificacion"
	);

	private static final Set<String> UNOCACE_EXCLUSIVE_SLUG_TOKENS = Set.of(
			"compras-certificadas",
			"cupos-organicos",
			"eudr",
			"agrocalidad-guia",
			"acopio-calidad",
			"procesos-rendimientos",
			"productores-parcelas",
			"pagos-conciliacion"
	);

	public boolean isForbiddenForOrganization(String organizationSlug, String slug) {
		String org = normalize(organizationSlug);
		String normalizedSlug = normalize(slug);
		if (StringUtils.isBlank(org)) {
			return true;
		}
		if (StringUtils.isBlank(normalizedSlug)) {
			return false;
		}
		if ("fortaleza".equals(org)) {
			if (normalizedSlug.startsWith("unocace-")) {
				return true;
			}
			return UNOCACE_EXCLUSIVE_SLUG_TOKENS.stream().anyMatch(normalizedSlug::contains);
		}
		if ("unocace".equals(org)) {
			if (normalizedSlug.startsWith("fortaleza-")) {
				return true;
			}
			return FORTALEZA_EXCLUSIVE_SLUG_TOKENS.stream().anyMatch(normalizedSlug::contains);
		}
		return true;
	}

	public boolean isReservedOfficialPrefix(String organizationSlug, String slug) {
		String org = normalize(organizationSlug);
		return StringUtils.isNotBlank(org) && slug != null && normalize(slug).startsWith(org + "-cacao-");
	}

	private static String normalize(String value) {
		return StringUtils.lowerCase(StringUtils.trimToEmpty(value));
	}
}
