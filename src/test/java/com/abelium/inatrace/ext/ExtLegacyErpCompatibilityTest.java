package com.abelium.inatrace.ext;

import com.abelium.inatrace.db.entities.codebook.FacilityType;
import com.abelium.inatrace.db.entities.codebook.MeasureUnitType;
import com.abelium.inatrace.db.entities.codebook.SemiProduct;
import com.abelium.inatrace.db.entities.common.Address;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.company.CompanyUser;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.facility.FacilityLocation;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ApiExtPlotMetadata;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import com.abelium.inatrace.types.CompanyStatus;
import com.abelium.inatrace.types.CompanyUserRole;
import com.abelium.inatrace.types.Language;
import com.abelium.inatrace.types.UserCustomerType;
import com.abelium.inatrace.types.UserRole;
import com.abelium.inatrace.types.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies 100% HTTP backward compatibility with Fortaleza del Valle's live accounting ERP/scale
 * integration (CP-03..CP-06) and legacy printed QR delivery receipt URLs (/api/public/delivery-receipt/{id})
 * without editing a single core Java class.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "ext" })
@Transactional
class ExtLegacyErpCompatibilityTest extends AbstractDatabaseIntegrationTest {

    @PersistenceContext
    private EntityManager em;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ExtCompanySettingsService settingsService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void fortalezaErpScaleLifecycleAndLegacyPublicQrRouteWorkEndToEnd() throws Exception {
        User erpUser = new User();
        erpUser.setEmail("service-account-erp-contable-" + UUID.randomUUID() + "@fortaleza.local");
        erpUser.setName("Service");
        erpUser.setSurname("ERP");
        erpUser.setStatus(UserStatus.ACTIVE);
        erpUser.setRole(UserRole.USER);
        erpUser.setLanguage(Language.ES);
        em.persist(erpUser);

        Company fortaleza = new Company();
        fortaleza.setName("Corporacion Fortaleza del Valle " + UUID.randomUUID());
        fortaleza.setStatus(CompanyStatus.ACTIVE);
        em.persist(fortaleza);

        CompanyUser membership = new CompanyUser();
        membership.setCompany(fortaleza);
        membership.setUser(erpUser);
        membership.setRole(CompanyUserRole.COMPANY_ADMIN);
        fortaleza.getUsers().add(membership);
        em.persist(membership);

        FacilityType ft = new FacilityType();
        ft.setCode("MATRIZ_" + UUID.randomUUID().toString().substring(0, 6));
        ft.setLabel("Centro de Acopio");
        em.persist(ft);

        MeasureUnitType lbUnit = new MeasureUnitType();
        lbUnit.setCode("PESOLIBRA_" + UUID.randomUUID().toString().substring(0, 5));
        lbUnit.setLabel("Libra");
        lbUnit.setWeight(new BigDecimal("0.45359237"));
        em.persist(lbUnit);

        SemiProduct baba = new SemiProduct();
        baba.setName("Cacao en Baba");
        baba.setMeasurementUnitType(lbUnit);
        em.persist(baba);

        FacilityLocation fl = new FacilityLocation();
        fl.setAddress(new Address());
        em.persist(fl);

        Facility matriz = new Facility();
        matriz.setName("Centro de Acopio Matriz Calceta");
        matriz.setCompany(fortaleza);
        matriz.setFacilityType(ft);
        matriz.setFacilityLocation(fl);
        em.persist(matriz);

        UserCustomer socio = new UserCustomer();
        socio.setCompany(fortaleza);
        socio.setType(UserCustomerType.FARMER);
        socio.setFarmerCompanyInternalId("1300949474");
        socio.setName("Jose Felicisimo");
        socio.setSurname("Zambrano Naranjo");
        socio.setPlots(new HashSet<>());
        em.persist(socio);

        Plot finca = new Plot();
        finca.setFarmer(socio);
        finca.setPlotName("Finca San Antonio");
        finca.setSize(3.5);
        finca.setUnit("ha");
        em.persist(finca);
        socio.getPlots().add(finca);
        em.flush();

        CustomUserDetails principal = new CustomUserDetails(erpUser);

        ApiExtCompanySettings cfg = new ApiExtCompanySettings();
        cfg.setEnableDeliveryReceipt(true);
        cfg.setEnablePublicDeliveryReceipt(true);
        cfg.setEnableQuotaBalance(true);
        cfg.setQuotaAlertThresholdPercent(80);
        cfg.setEstimateToOrderUnitFactor(new BigDecimal("100"));
        cfg.setParcelLotFreeText(false);
        cfg.setReceiptPrefix("FV");
        settingsService.updateSettingsForCompany(fortaleza.getId(), cfg, principal);

        ApiExtPlotMetadata plotMeta = new ApiExtPlotMetadata();
        plotMeta.setProductionEstimate(new BigDecimal("45.00"));
        plotMeta.setEstimateUnit("QQ");
        plotMeta.setDpaCode("130201");
        settingsService.upsertPlotMetadata(fortaleza.getId(), finca.getId(), plotMeta, principal);

        // CP-03: Preventive quota check by farmerId + parcelLot on legacy /api/chain/stock-order/quota-balance
        String cp03Resp = mockMvc.perform(get("/api/chain/stock-order/quota-balance")
                        .with(user(principal))
                        .param("companyId", fortaleza.getId().toString())
                        .param("farmerId", socio.getId().toString())
                        .param("parcelLot", "Finca San Antonio")
                        .param("semiProductId", baba.getId().toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode cp03Data = objectMapper.readTree(cp03Resp).path("data");
        assertEquals(0, new BigDecimal("4500.00").compareTo(cp03Data.path("remainingBalance").decimalValue()));
        assertFalse(cp03Data.path("isExceeded").asBoolean());

        // Negative test: generic numeric parcelLot ("1") rejected with 400
        String today = LocalDate.now().toString();
        String badPayload = buildErpJsonPayload(matriz.getId(), socio.getId(), baba.getId(), lbUnit.getId(),
                "1", today, "ERP:BAD-PLOT");
        mockMvc.perform(put("/api/chain/stock-order")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badPayload))
                .andExpect(status().isBadRequest());

        // CP-04: Valid ERP purchase on /api/chain/stock-order with top-level parcelLot, variety, and SRI/ERP comments
        String cp04Payload = buildErpJsonPayload(matriz.getId(), socio.getId(), baba.getId(), lbUnit.getId(),
                "Finca San Antonio", today, "LC:001-002-000088101|CA:0810202601139174567800110010020000881011234567811|ERP:TEST-CP04");
        String cp04Resp = mockMvc.perform(put("/api/chain/stock-order")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cp04Payload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long createdId = objectMapper.readTree(cp04Resp).path("data").path("id").asLong();
        assertTrue(createdId > 0);

        // Idempotent ERP retry with identical comments key returns same StockOrder ID without double-deducting quota
        String retryResp = mockMvc.perform(put("/api/chain/stock-order")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cp04Payload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(createdId, objectMapper.readTree(retryResp).path("data").path("id").asLong());

        // CP-05: Quota balance decreased by exactly 230.00 lb (4500.00 - 230.00 = 4270.00)
        String cp05Resp = mockMvc.perform(get("/api/chain/stock-order/quota-balance")
                        .with(user(principal))
                        .param("companyId", fortaleza.getId().toString())
                        .param("farmerId", socio.getId().toString())
                        .param("parcelLot", "Finca San Antonio"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode cp05Data = objectMapper.readTree(cp05Resp).path("data");
        assertEquals(0, new BigDecimal("230.00").compareTo(cp05Data.path("totalDelivered").decimalValue()));
        assertEquals(0, new BigDecimal("4270.00").compareTo(cp05Data.path("remainingBalance").decimalValue()));

        // Legacy QR ticket URL (/api/public/delivery-receipt/{id}) works publicly without auth and preserves metadata
        String publicQrResp = mockMvc.perform(get("/api/public/delivery-receipt/" + createdId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode qrData = objectMapper.readTree(publicQrResp).path("data");
        assertEquals("Finca San Antonio", qrData.path("parcelLot").asString());
        assertEquals("NACIONAL", qrData.path("varietyCode").asString());
        assertTrue(qrData.path("receiptNumber").asString().startsWith("FV-"));
        assertEquals("J. Z.", qrData.path("producerInitials").asString());

        // CP-06: Cancel via legacy /api/chain/stock-order/{id}/cancel restores quota back to 4500.00
        mockMvc.perform(post("/api/chain/stock-order/" + createdId + "/cancel")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Anulación de liquidación en ERP\"}"))
                .andExpect(status().isOk());

        String afterCancelResp = mockMvc.perform(get("/api/chain/stock-order/quota-balance")
                        .with(user(principal))
                        .param("companyId", fortaleza.getId().toString())
                        .param("farmerId", socio.getId().toString())
                        .param("parcelLot", "Finca San Antonio"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(0, new BigDecimal("4500.00").compareTo(
                objectMapper.readTree(afterCancelResp).path("data").path("remainingBalance").decimalValue()));
    }

    private static String buildErpJsonPayload(long facilityId,
                                              long farmerId,
                                              long semiProductId,
                                              long unitId,
                                              String parcelLot,
                                              String date,
                                              String comments) {
        return """
                {
                  "orderType": "PURCHASE_ORDER",
                  "identifier": "CP04-ZAMBRANO-01",
                  "productionDate": "%s",
                  "deliveryTime": "%s",
                  "facility": { "id": %d },
                  "producerUserCustomer": { "id": %d },
                  "semiProduct": { "id": %d },
                  "measureUnitType": { "id": %d },
                  "parcelLot": "%s",
                  "variety": "NACIONAL",
                  "organic": true,
                  "organicCertification": "Biosuisse / Fairtrade /Organico ",
                  "totalGrossQuantity": 250.00,
                  "tare": 15.00,
                  "damagedWeightDeduction": 5.00,
                  "totalQuantity": 230.00,
                  "fulfilledQuantity": 230.00,
                  "availableQuantity": 230.00,
                  "pricePerUnit": 1.40,
                  "currency": "USD",
                  "preferredWayOfPayment": "CHEQUE",
                  "comments": "%s"
                }
                """.formatted(date, date, facilityId, farmerId, semiProductId, unitId, parcelLot, comments);
    }
}
