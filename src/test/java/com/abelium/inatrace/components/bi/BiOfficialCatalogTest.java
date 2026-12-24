package com.abelium.inatrace.components.bi;

import com.abelium.inatrace.components.bi.api.ApiBiDashboard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BiOfficialCatalogTest {

	@Mock
	private EntityManager em;

	@Test
	void fallsBackToJavaCatalogWhenEntityManagerIsNullOrSchemaMissing() {
		BiOfficialCatalog noEmCatalog = new BiOfficialCatalog();
		assertEquals(8, noEmCatalog.getOfficialDashboards("unocace", "staging").size());
		assertEquals(7, noEmCatalog.getOfficialDashboards("fortaleza", "staging").size());
		assertEquals(17, noEmCatalog.getAllowedDatasets("unocace").size());
		assertEquals(5, noEmCatalog.getAllowedDatasets("fortaleza").size());

		Query regclassQuery = mock(Query.class);
		when(regclassQuery.getSingleResult()).thenReturn(Boolean.FALSE);
		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("to_regclass"))))
				.thenReturn(regclassQuery);

		BiOfficialCatalog missingSchemaCatalog = new BiOfficialCatalog(em);
		List<ApiBiDashboard> unocaceDashboards = missingSchemaCatalog.getOfficialDashboards("unocace", "staging");
		assertEquals(8, unocaceDashboards.size());
		assertTrue(unocaceDashboards.stream().anyMatch(d -> "unocace-cacao-compras-certificadas-staging".equals(d.slug)));
		assertTrue(unocaceDashboards.stream().anyMatch(d -> "unocace-cacao-cupos-organicos-staging".equals(d.slug)));
		assertTrue(unocaceDashboards.stream().anyMatch(d -> "unocace-cacao-eudr-staging".equals(d.slug)));
		assertEquals(7, missingSchemaCatalog.getOfficialDashboards("fortaleza", "staging").size());
	}

	@Test
	void readsOfficialDashboardsAndAllowedDatasetsFromBiCatalogAndFiltersCrossTenantRows() {
		Query regclassQuery = mock(Query.class);
		when(regclassQuery.getSingleResult()).thenReturn(Boolean.TRUE);

		Query dashQuery = mock(Query.class);
		when(dashQuery.setParameter(eq("org"), eq("unocace"))).thenReturn(dashQuery);
		when(dashQuery.setParameter(eq("env"), eq("staging"))).thenReturn(dashQuery);
		when(dashQuery.getResultList()).thenReturn(List.of(
				new Object[]{
						"unocace-cacao-piloto-staging",
						"Piloto Dinámico",
						"Tablero sincronizado desde bi_catalog",
						10,
						"USER,COMPANY_ADMIN,REGIONAL_ADMIN,SYSTEM_ADMIN"
				},
				new Object[]{
						"fortaleza-cacao-secado-staging",
						"Contaminado FV",
						"No debe aparecer jamás en UNOCACE",
						20,
						"USER"
				}
		));

		Query datasetQuery = mock(Query.class);
		when(datasetQuery.setParameter(eq("org"), eq("unocace"))).thenReturn(datasetQuery);
		when(datasetQuery.getResultList()).thenReturn(List.of(
				"bi.rpt_cacao_compras_certificadas",
				"bi.rpt_cacao_beneficio_fortaleza"
		));

		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("to_regclass"))))
				.thenReturn(regclassQuery);
		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("FROM bi_catalog.official_dashboard"))))
				.thenReturn(dashQuery);
		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("FROM bi_catalog.allowed_dataset"))))
				.thenReturn(datasetQuery);

		BiOfficialCatalog catalog = new BiOfficialCatalog(em);
		List<ApiBiDashboard> dashboards = catalog.getOfficialDashboards("unocace", "staging");
		assertEquals(1, dashboards.size());
		assertEquals("unocace-cacao-piloto-staging", dashboards.get(0).slug);
		assertFalse(dashboards.stream().anyMatch(d -> d.slug.contains("fortaleza")));

		List<String> datasets = catalog.getAllowedDatasets("unocace");
		assertEquals(List.of("bi.rpt_cacao_compras_certificadas"), datasets);
	}

	@Test
	void filtersUnocaceContaminationInsideFortalezaBiCatalogRows() {
		Query regclassQuery = mock(Query.class);
		when(regclassQuery.getSingleResult()).thenReturn(Boolean.TRUE);

		Query dashQuery = mock(Query.class);
		when(dashQuery.setParameter(eq("org"), eq("fortaleza"))).thenReturn(dashQuery);
		when(dashQuery.setParameter(eq("env"), eq("staging"))).thenReturn(dashQuery);
		when(dashQuery.getResultList()).thenReturn(List.of(
				new Object[]{
						"fortaleza-cacao-secado-staging",
						"REG. SECADO",
						"REG. DE PROCESO DE SECADO.",
						40,
						"USER,COMPANY_ADMIN,REGIONAL_ADMIN,SYSTEM_ADMIN"
				},
				new Object[]{
						"fortaleza-cacao-compras-certificadas-staging",
						"Compras Certificadas contaminado",
						"Prohibido en Fortaleza",
						99,
						"USER"
				},
				new Object[]{
						"fortaleza-cacao-cupos-organicos-staging",
						"Cupos contaminado",
						"Prohibido en Fortaleza",
						100,
						"USER"
				},
				new Object[]{
						"fortaleza-cacao-eudr-staging",
						"EUDR contaminado",
						"Prohibido en Fortaleza",
						101,
						"USER"
				}
		));

		Query datasetQuery = mock(Query.class);
		when(datasetQuery.setParameter(eq("org"), eq("fortaleza"))).thenReturn(datasetQuery);
		when(datasetQuery.getResultList()).thenReturn(List.of(
				"bi.rpt_cacao_beneficio_fortaleza",
				"bi.rpt_cacao_compras_certificadas",
				"bi.rpt_cacao_cupos_organicos_unocace_trazabilidad",
				"bi.rpt_cacao_eudr_unocace_lotes"
		));

		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("to_regclass"))))
				.thenReturn(regclassQuery);
		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("FROM bi_catalog.official_dashboard"))))
				.thenReturn(dashQuery);
		when(em.createNativeQuery(argThat(sql -> sql != null && sql.contains("FROM bi_catalog.allowed_dataset"))))
				.thenReturn(datasetQuery);

		BiOfficialCatalog catalog = new BiOfficialCatalog(em);
		List<ApiBiDashboard> dashboards = catalog.getOfficialDashboards("fortaleza", "staging");
		assertEquals(1, dashboards.size());
		assertEquals("fortaleza-cacao-secado-staging", dashboards.get(0).slug);

		List<String> datasets = catalog.getAllowedDatasets("fortaleza");
		assertEquals(List.of("bi.rpt_cacao_beneficio_fortaleza"), datasets);
	}
}
