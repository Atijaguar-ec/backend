package com.abelium.inatrace.ext;

import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.company.api.ApiUserCustomer;
import com.abelium.inatrace.components.facility.api.ApiFacility;
import com.abelium.inatrace.components.codebook.semiproduct.api.ApiSemiProduct;
import com.abelium.inatrace.components.codebook.measure_unit_type.api.ApiMeasureUnitType;
import com.abelium.inatrace.components.stockorder.StockOrderService;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrderLocation;
import com.abelium.inatrace.db.entities.codebook.FacilityType;
import com.abelium.inatrace.db.entities.codebook.MeasureUnitType;
import com.abelium.inatrace.db.entities.codebook.SemiProduct;
import com.abelium.inatrace.db.entities.common.Address;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.PlotCoordinate;
import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.company.CompanyUser;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.facility.FacilityLocation;
import com.abelium.inatrace.db.entities.product.FinalProduct;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.ext.cancellation.ApiExtCancellationRequest;
import com.abelium.inatrace.ext.cancellation.ExtStockOrderCancellationService;
import com.abelium.inatrace.ext.intake.ApiExtStockOrderRequest;
import com.abelium.inatrace.ext.intake.ApiExtStockOrderResponse;
import com.abelium.inatrace.ext.intake.ExtStockOrderFacadeService;
import com.abelium.inatrace.ext.receipt.ApiPublicDeliveryReceipt;
import com.abelium.inatrace.ext.receipt.ExtDeliveryReceiptService;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ApiExtPlotMetadata;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import com.abelium.inatrace.ext.traceability.ExtProcessingSyncService;
import com.abelium.inatrace.ext.whisp.ApiExtWhispAnalysis;
import com.abelium.inatrace.ext.whisp.ExtWhispService;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end transactional tests covering CUJ 1 (wet-bean intake, mandatory plot, annual quota
 * alert/100% block, sequential receipt, sanitized public QR), CUJ 2 (auto UUID qrCodeTag &
 * closed-ring Whisp > 4 ha), CUJ 4 (safe StockOrder cancellation + instant quota restoration),
 * and P1 direct core bypass guard.
 */
@SpringBootTest
@ActiveProfiles({ "test", "ext" })
@Transactional
class ExtIntakeAndCancellationTest extends AbstractDatabaseIntegrationTest {

    @PersistenceContext
    private EntityManager em;

    @Autowired
    private ExtCompanySettingsService settingsService;

    @Autowired
    private ExtStockOrderFacadeService intakeFacade;

    @Autowired
    private ExtDeliveryReceiptService receiptService;

    @Autowired
    private ExtStockOrderCancellationService cancellationService;

    @Autowired
    private ExtWhispService whispService;

    @Autowired
    private ExtProcessingSyncService processingSyncService;

    @Autowired
    private StockOrderService stockOrderService;

    @Test
    void fullIntakeQuotaReceiptCancellationQrAndWhispLifecycle() throws Exception {
        // 1) Setup tenant, admin user, facility, unit, semi-product, farmer, and 5.2 ha plot
        User admin = new User();
        admin.setEmail("coop-admin-" + UUID.randomUUID() + "@inatrace.local");
        admin.setName("Maria");
        admin.setSurname("Zambrano");
        admin.setStatus(UserStatus.ACTIVE);
        admin.setRole(UserRole.USER);
        admin.setLanguage(Language.ES);
        em.persist(admin);

        Company company = new Company();
        company.setName("Cooperativa Agro " + UUID.randomUUID());
        company.setStatus(CompanyStatus.ACTIVE);
        em.persist(company);

        CompanyUser membership = new CompanyUser();
        membership.setCompany(company);
        membership.setUser(admin);
        membership.setRole(CompanyUserRole.COMPANY_ADMIN);
        company.getUsers().add(membership);
        em.persist(membership);

        FacilityType ft = new FacilityType();
        ft.setCode("COLLECTION_" + UUID.randomUUID().toString().substring(0, 8));
        ft.setLabel("Collection Center");
        em.persist(ft);

        MeasureUnitType lbUnit = new MeasureUnitType();
        lbUnit.setCode("LB_" + UUID.randomUUID().toString().substring(0, 6));
        lbUnit.setLabel("Pound");
        lbUnit.setWeight(new BigDecimal("0.45359237"));
        em.persist(lbUnit);

        SemiProduct wetBean = new SemiProduct();
        wetBean.setName("Wet Bean");
        wetBean.setMeasurementUnitType(lbUnit);
        em.persist(wetBean);

        FacilityLocation fl = new FacilityLocation();
        fl.setAddress(new Address());
        em.persist(fl);

        Facility facility = new Facility();
        facility.setName("Centro Acopio Central");
        facility.setCompany(company);
        facility.setFacilityType(ft);
        facility.setFacilityLocation(fl);
        em.persist(facility);

        UserCustomer farmer = new UserCustomer();
        farmer.setCompany(company);
        farmer.setType(UserCustomerType.FARMER);
        farmer.setName("Juan");
        farmer.setSurname("Perez");
        farmer.setPhone("+593999000111");
        farmer.setEmail("juan.perez.private@example.com");
        farmer.setPlots(new HashSet<>());
        em.persist(farmer);

        Plot plot = new Plot();
        plot.setFarmer(farmer);
        plot.setPlotName("Finca San Antonio");
        plot.setSize(5.2);
        plot.setUnit("ha");
        plot.setCoordinates(new ArrayList<>(List.of(
                coord(plot, -0.851234, -80.121234),
                coord(plot, -0.851234, -80.118234),
                coord(plot, -0.848234, -80.118234),
                coord(plot, -0.848234, -80.121234)
        )));
        em.persist(plot);
        farmer.getPlots().add(plot);
        em.flush();

        CustomUserDetails principal = new CustomUserDetails(admin);

        // 2) Configure portable company settings (preserving custom unknown keys) + plot estimate (10 units * 100 = 1000.00 max)
        ApiExtCompanySettings cfg = new ApiExtCompanySettings();
        cfg.setEnableDeliveryReceipt(true);
        cfg.setEnablePublicDeliveryReceipt(true);
        cfg.setEnableQuotaBalance(true);
        cfg.setQuotaAlertThresholdPercent(80);
        cfg.setEstimateToOrderUnitFactor(new BigDecimal("100"));
        cfg.setQualityDeductionStrategy("WET_BEAN");
        cfg.setParcelLotFreeText(false);
        cfg.setReceiptPrefix("REC");
        cfg.setAdditionalProperties(Map.of("futureCountryExtensionKey", "preserved-value"));
        ApiExtCompanySettings savedCfg = settingsService.updateSettingsForCompany(company.getId(), cfg, principal);
        assertEquals("preserved-value", savedCfg.getAdditionalProperties().get("futureCountryExtensionKey"));

        ApiExtPlotMetadata plotMeta = new ApiExtPlotMetadata();
        plotMeta.setProductionEstimate(new BigDecimal("10.00"));
        plotMeta.setEstimateUnit("QQ");
        plotMeta.setDpaCode("130702");
        settingsService.upsertPlotMetadata(company.getId(), plot.getId(), plotMeta, principal);

        // 3) Reject generic numeric parcelLot ("1") when parcelLotFreeText = false
        ApiExtStockOrderRequest badParcelReq = buildIntakeRequest(
                facility, wetBean, lbUnit, farmer, "1", new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThrows(ApiException.class, () -> intakeFacade.createOrUpdateIntake(badParcelReq, principal, Language.ES));

        // 4) Valid intake: gross 900, tare 0, moisture 10% -> net 810.00 (81% of 1000 quota -> nearLimit = true)
        ApiExtStockOrderRequest validReq = buildIntakeRequest(
                facility, wetBean, lbUnit, farmer, "Finca San Antonio",
                new BigDecimal("900.00"), BigDecimal.ZERO, new BigDecimal("10.00"));
        ApiExtStockOrderResponse created = intakeFacade.createOrUpdateIntake(validReq, principal, Language.ES);

        assertNotNull(created.getId());
        assertEquals(0, new BigDecimal("810.00").compareTo(created.getStockOrder().getTotalQuantity()));
        assertTrue(created.getReceiptNumber().startsWith("REC-" + LocalDate.now().getYear() + "-000001"));
        assertTrue(created.getQuotaStatus().isNearLimit());
        assertFalse(created.getQuotaStatus().isExceeded());
        assertEquals(0, new BigDecimal("81.00").compareTo(created.getQuotaStatus().getProjectedUsedPercent()));
        assertEquals(0, new BigDecimal("810.00").compareTo(created.getQuotaStatus().getRequestedQuantity()));

        // 5) Public QR receipt works without login, sanitizes PII, and returns 403 if public flag is turned off
        ApiPublicDeliveryReceipt publicReceipt = receiptService.getPublicReceipt(created.getId());
        assertEquals(created.getReceiptNumber(), publicReceipt.getReceiptNumber());
        assertEquals("J. P.", publicReceipt.getProducerInitials());
        assertEquals("Finca San Antonio", publicReceipt.getParcelLot());

        cfg.setEnablePublicDeliveryReceipt(false);
        settingsService.updateSettingsForCompany(company.getId(), cfg, principal);
        ApiException forbiddenEx = assertThrows(ApiException.class, () -> receiptService.getPublicReceipt(created.getId()));
        assertEquals(HttpStatus.FORBIDDEN, forbiddenEx.getHttpStatus());
        cfg.setEnablePublicDeliveryReceipt(true);
        settingsService.updateSettingsForCompany(company.getId(), cfg, principal);

        // 6) Quota hard block at 100% — both on /api/ext/stock-order AND on direct core StockOrderService (@Primary P1 guard)
        ApiExtStockOrderRequest overQuotaReq = buildIntakeRequest(
                facility, wetBean, lbUnit, farmer, "Finca San Antonio",
                new BigDecimal("250.00"), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThrows(ApiException.class, () -> intakeFacade.createOrUpdateIntake(overQuotaReq, principal, Language.ES));

        ApiStockOrder directBypassAttempt = buildCorePurchaseOrder(facility, wetBean, lbUnit, farmer, "Finca San Antonio", new BigDecimal("250.00"));
        assertThrows(ApiException.class, () -> stockOrderService.createOrUpdateStockOrder(directBypassAttempt, principal, null));

        // 7) Cancel the 810.00 order -> restores quota so the 250.00 delivery now succeeds!
        ApiExtCancellationRequest cancelReq = new ApiExtCancellationRequest();
        cancelReq.setReason("Error de digitación en pesaje");
        ApiExtStockOrderResponse canceled = cancellationService.cancelStockOrder(created.getId(), cancelReq, principal, Language.ES);
        assertTrue(canceled.isCanceled());
        assertFalse(canceled.getStockOrder().isAvailable);

        ApiExtStockOrderResponse afterRestore = intakeFacade.createOrUpdateIntake(overQuotaReq, principal, Language.ES);
        assertEquals(0, new BigDecimal("250.00").compareTo(afterRestore.getStockOrder().getTotalQuantity()));

        // 8) Consumed stock order (available < fulfilled) cannot be canceled
        StockOrder partialEntity = em.find(StockOrder.class, afterRestore.getId());
        partialEntity.setAvailableQuantity(new BigDecimal("100.00"));
        em.flush();
        assertThrows(ApiException.class,
                () -> cancellationService.cancelStockOrder(afterRestore.getId(), cancelReq, principal, Language.ES));

        // 9) Hibernate PreInsert listener auto-generates UUID v4 qrCodeTag for FinalProduct StockOrder
        FinalProduct finalProduct = new FinalProduct();
        finalProduct.setName("Export Bag 69kg");
        finalProduct.setDescription("Export Fine Aroma Cacao 69kg");
        finalProduct.setMeasurementUnitType(lbUnit);
        em.persist(finalProduct);

        StockOrder finalLot = new StockOrder();
        finalLot.setCreatedBy(admin);
        finalLot.setCompany(company);
        finalLot.setFacility(facility);
        finalLot.setFinalProduct(finalProduct);
        finalLot.setMeasurementUnitType(lbUnit);
        finalLot.setOrderType(OrderType.PROCESSING_ORDER);
        finalLot.setTotalQuantity(new BigDecimal("152.12"));
        finalLot.setFulfilledQuantity(new BigDecimal("152.12"));
        finalLot.setAvailableQuantity(new BigDecimal("152.12"));
        em.persist(finalLot);
        em.flush();
        assertNotNull(finalLot.getQrCodeTag(), "ExtFinalProductQrListener must populate UUID v4 qrCodeTag automatically");
        assertNotNull(UUID.fromString(finalLot.getQrCodeTag()));

        // 10) Whisp closedRing (> 4 ha polygon auto-closes [first == last]) + Idempotency-Key validation
        ApiExtWhispAnalysis whisp = whispService.recordOrEvaluatePlot(plot.getId(), null, principal);
        assertEquals("Polygon", whisp.getGeometryType());
        assertEquals(5, whisp.getRingCoordinates().size(), "4-vertex unclosed polygon must auto-close to 5 points");
        assertEquals(whisp.getRingCoordinates().get(0), whisp.getRingCoordinates().get(4));
        assertEquals(LocalDate.of(2020, 12, 31), whisp.getCutoffDate());

        assertThrows(ApiException.class,
                () -> processingSyncService.syncProcessingOrder("   ", null, principal, Language.ES));
    }

    private static PlotCoordinate coord(Plot plot, double lat, double lon) {
        PlotCoordinate c = new PlotCoordinate();
        c.setPlot(plot);
        c.setLatitude(lat);
        c.setLongitude(lon);
        return c;
    }

    private static ApiExtStockOrderRequest buildIntakeRequest(Facility facility,
                                                              SemiProduct sp,
                                                              MeasureUnitType unit,
                                                              UserCustomer farmer,
                                                              String parcelLot,
                                                              BigDecimal gross,
                                                              BigDecimal tare,
                                                              BigDecimal moisture) {
        ApiStockOrder so = buildCorePurchaseOrder(facility, sp, unit, farmer, parcelLot, gross);
        so.setTotalGrossQuantity(gross);
        so.setTare(tare);
        so.setDamagedWeightDeduction(BigDecimal.ZERO);

        ApiExtStockOrderRequest req = new ApiExtStockOrderRequest();
        req.setStockOrder(so);
        req.setParcelLot(parcelLot);
        req.setMoisturePercentage(moisture);
        req.setVarietyCode("CCN51");
        return req;
    }

    private static ApiStockOrder buildCorePurchaseOrder(Facility facility,
                                                        SemiProduct sp,
                                                        MeasureUnitType unit,
                                                        UserCustomer farmer,
                                                        String parcelLot,
                                                        BigDecimal qty) {
        ApiStockOrder so = new ApiStockOrder();
        so.setOrderType(OrderType.PURCHASE_ORDER);

        ApiFacility af = new ApiFacility();
        af.setId(facility.getId());
        so.setFacility(af);

        ApiSemiProduct asp = new ApiSemiProduct();
        asp.setId(sp.getId());
        so.setSemiProduct(asp);

        ApiMeasureUnitType amu = new ApiMeasureUnitType();
        amu.setId(unit.getId());
        so.setMeasureUnitType(amu);

        ApiUserCustomer auc = new ApiUserCustomer();
        auc.setId(farmer.getId());
        so.setProducerUserCustomer(auc);

        ApiStockOrderLocation loc = new ApiStockOrderLocation();
        loc.setPinName(parcelLot);
        so.setProductionLocation(loc);

        so.setProductionDate(LocalDate.now());
        so.setDeliveryTime(LocalDate.now());
        so.setTotalQuantity(qty);
        so.setFulfilledQuantity(qty);
        so.setAvailableQuantity(qty);
        so.setPricePerUnit(new BigDecimal("1.50"));
        so.setCurrency("USD");
        return so;
    }
}
