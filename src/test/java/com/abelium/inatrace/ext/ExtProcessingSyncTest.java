package com.abelium.inatrace.ext;

import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.processingaction.api.ApiProcessingAction;
import com.abelium.inatrace.components.processingorder.api.ApiProcessingOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.transaction.api.ApiTransaction;
import com.abelium.inatrace.db.entities.codebook.FacilityType;
import com.abelium.inatrace.db.entities.codebook.MeasureUnitType;
import com.abelium.inatrace.db.entities.codebook.ProductType;
import com.abelium.inatrace.db.entities.codebook.SemiProduct;
import com.abelium.inatrace.db.entities.common.Address;
import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.company.CompanyUser;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.facility.FacilityLocation;
import com.abelium.inatrace.db.entities.processingaction.ProcessingAction;
import com.abelium.inatrace.db.entities.processingaction.ProcessingActionFacility;
import com.abelium.inatrace.db.entities.processingaction.ProcessingActionOutputSemiProduct;
import com.abelium.inatrace.db.entities.product.Product;
import com.abelium.inatrace.db.entities.product.ProductCompany;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.db.entities.value_chain.ValueChain;
import com.abelium.inatrace.db.entities.value_chain.enums.ValueChainStatus;
import com.abelium.inatrace.ext.traceability.ApiExtProcessingSyncResponse;
import com.abelium.inatrace.ext.traceability.ApiExtSemiProductSyncRequest;
import com.abelium.inatrace.ext.traceability.ApiExtSemiProductSyncResponse;
import com.abelium.inatrace.ext.traceability.ApiExtStockOrderAdjustRequest;
import com.abelium.inatrace.ext.traceability.ApiExtStockOrderAdjustResponse;
import com.abelium.inatrace.ext.traceability.ApiExtStockOrderVoidRequest;
import com.abelium.inatrace.ext.traceability.ApiExtStockOrderVoidResponse;
import com.abelium.inatrace.ext.traceability.ExtProcessingSyncService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import com.abelium.inatrace.types.CompanyStatus;
import com.abelium.inatrace.types.CompanyUserRole;
import com.abelium.inatrace.types.Language;
import com.abelium.inatrace.types.ProcessingActionType;
import com.abelium.inatrace.types.ProductCompanyType;
import com.abelium.inatrace.types.ProductStatus;
import com.abelium.inatrace.types.UserRole;
import com.abelium.inatrace.types.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the domain-neutral industrial plant traceability REST bridge used by external
 * microservices (such as {@code ms-shrimp}) against INATrace Core v3:
 * 1) Idempotent dynamic semi-product registration + value chain & action linkage (OKF-10).
 * 2) Idempotent processing order sync by action prefix + minimal source StockOrder hydration.
 */
@SpringBootTest
@ActiveProfiles({ "test", "ext" })
@Transactional
class ExtProcessingSyncTest extends AbstractDatabaseIntegrationTest {

    @PersistenceContext
    private EntityManager em;

    @Autowired
    private ExtProcessingSyncService syncService;

    @Test
    void syncsDynamicSemiProductAndIdempotentPlantProcessingOrderWithoutDirectSql() throws Exception {
        User operator = new User();
        operator.setEmail("plant-op-" + UUID.randomUUID() + "@inatrace.local");
        operator.setName("Planta");
        operator.setSurname("Operador");
        operator.setStatus(UserStatus.ACTIVE);
        operator.setRole(UserRole.USER);
        operator.setLanguage(Language.ES);
        em.persist(operator);

        Company company = new Company();
        company.setName("Industrial Plant " + UUID.randomUUID());
        company.setStatus(CompanyStatus.ACTIVE);
        em.persist(company);

        CompanyUser cu = new CompanyUser();
        cu.setCompany(company);
        cu.setUser(operator);
        cu.setRole(CompanyUserRole.COMPANY_ADMIN);
        company.getUsers().add(cu);
        em.persist(cu);

        ProductType pt = new ProductType();
        pt.setCode("AQUA_" + UUID.randomUUID().toString().substring(0, 6));
        pt.setName("Aquaculture");
        em.persist(pt);

        ValueChain vc = new ValueChain();
        vc.setName("Industrial Chain " + UUID.randomUUID());
        vc.setDescription("Value chain for industrial processing");
        vc.setValueChainStatus(ValueChainStatus.ENABLED);
        vc.setCreatedBy(operator);
        vc.setProductType(pt);
        em.persist(vc);

        Product product = new Product();
        product.setName("Export Lot Product");
        product.setDescription("Industrial export product");
        product.setCompany(company);
        product.setValueChain(vc);
        product.setStatus(ProductStatus.ACTIVE);
        product.setProcess(null);
        product.setResponsibility(null);
        product.setSustainability(null);
        product.setJourney(null);
        product.setSettings(null);
        product.setBusinessToCustomerSettings(null);
        em.persist(product);

        ProductCompany pc = new ProductCompany();
        pc.setProduct(product);
        pc.setCompany(company);
        pc.setType(ProductCompanyType.OWNER);
        product.getAssociatedCompanies().add(pc);
        em.persist(pc);

        MeasureUnitType lbs = new MeasureUnitType();
        lbs.setCode("LBS");
        lbs.setLabel("Libras");
        lbs.setWeight(new BigDecimal("0.45359237"));
        em.persist(lbs);

        SemiProduct baseRaw = new SemiProduct();
        baseRaw.setName("Entero");
        baseRaw.setMeasurementUnitType(lbs);
        em.persist(baseRaw);

        FacilityType ft = new FacilityType();
        ft.setCode("PACK_" + UUID.randomUUID().toString().substring(0, 6));
        ft.setLabel("Packing Area");
        em.persist(ft);

        FacilityLocation fl = new FacilityLocation();
        fl.setAddress(new Address());
        em.persist(fl);

        Facility facility = new Facility();
        facility.setName("Planta Empaque");
        facility.setCompany(company);
        facility.setFacilityType(ft);
        facility.setFacilityLocation(fl);
        em.persist(facility);

        ProcessingAction clasAction = new ProcessingAction();
        clasAction.setCompany(company);
        clasAction.setPrefix("CLAS");
        clasAction.setType(ProcessingActionType.PROCESSING);
        clasAction.setInputSemiProduct(baseRaw);
        em.persist(clasAction);

        ProcessingAction packAction = new ProcessingAction();
        packAction.setCompany(company);
        packAction.setPrefix("PACK");
        packAction.setType(ProcessingActionType.PROCESSING);
        packAction.setInputSemiProduct(baseRaw);
        em.persist(packAction);

        ProcessingActionFacility paf = new ProcessingActionFacility();
        paf.setProcessingAction(packAction);
        paf.setFacility(facility);
        packAction.getProcessingActionFacilities().add(paf);
        em.persist(paf);

        CustomUserDetails principal = new CustomUserDetails(operator);

        // 1) Dynamic SemiProduct sync (OKF-10 equivalent): creates "Talla 36/40", links to ValueChain and CLAS action
        ApiExtSemiProductSyncRequest spReq = new ApiExtSemiProductSyncRequest();
        spReq.setCompanyId(company.getId());
        spReq.setName("Talla 36/40");
        spReq.setDescription("Calibre clasificado 36/40");
        spReq.setUnitCode("LBS");
        spReq.setActionPrefix("CLAS");
        spReq.setInputSemiProductHint("Entero");

        ApiExtSemiProductSyncResponse spCreated = syncService.syncSemiProduct(spReq, principal);
        assertTrue(spCreated.isCreated());
        assertTrue(spCreated.isLinkedToAction());
        assertNotNull(spCreated.getSemiProductId());

        // Idempotent replay returns existing ID with created=false
        ApiExtSemiProductSyncResponse spReplay = syncService.syncSemiProduct(spReq, principal);
        assertFalse(spReplay.isCreated());
        assertEquals(spCreated.getSemiProductId(), spReplay.getSemiProductId());

        SemiProduct sizeSp = em.find(SemiProduct.class, spCreated.getSemiProductId());
        ProcessingActionOutputSemiProduct packOut = new ProcessingActionOutputSemiProduct();
        packOut.setProcessingAction(packAction);
        packOut.setOutputSemiProduct(sizeSp);
        packAction.getOutputSemiProducts().add(packOut);
        em.persist(packOut);

        // 2) Seed source StockOrder (e.g. classified sub-lot 504-2 with 400.00 lbs available)
        StockOrder sourceLot = new StockOrder();
        sourceLot.setCreatedBy(operator);
        sourceLot.setCompany(company);
        sourceLot.setFacility(facility);
        sourceLot.setSemiProduct(sizeSp);
        sourceLot.setMeasurementUnitType(lbs);
        sourceLot.setOrderType(OrderType.PROCESSING_ORDER);
        sourceLot.setInternalLotNumber("504-2");
        sourceLot.setTotalQuantity(new BigDecimal("400.00"));
        sourceLot.setFulfilledQuantity(new BigDecimal("400.00"));
        sourceLot.setAvailableQuantity(new BigDecimal("400.00"));
        em.persist(sourceLot);
        em.flush();

        // 3) Sync transformation using ONLY action prefix + minimal sourceStockOrder { id }
        ApiProcessingOrder poReq = new ApiProcessingOrder();
        ApiProcessingAction apiAction = new ApiProcessingAction();
        apiAction.setPrefix("PACK");
        poReq.setProcessingAction(apiAction);

        ApiTransaction inputTx = new ApiTransaction();
        ApiStockOrder minSource = new ApiStockOrder();
        minSource.setId(sourceLot.getId());
        inputTx.setSourceStockOrder(minSource);
        inputTx.setInputQuantity(new BigDecimal("380.00"));
        poReq.setInputTransactions(List.of(inputTx));

        ApiStockOrder outTarget = new ApiStockOrder();
        outTarget.setInternalLotNumber("504-2");
        outTarget.setTotalQuantity(new BigDecimal("380.00"));
        outTarget.setTotalGrossQuantity(new BigDecimal("380.00"));
        outTarget.setComments("{\"origen\":\"ms-shrimp\",\"proceso\":\"IQF\",\"talla\":\"36/40\"}");
        poReq.setTargetStockOrders(List.of(outTarget));

        String idemKey = "shrimp:PACK:" + UUID.randomUUID();
        ApiExtProcessingSyncResponse firstSync = syncService.syncProcessingOrder(idemKey, poReq, principal, Language.ES);
        assertFalse(firstSync.isDuplicate());
        assertNotNull(firstSync.getProcessingOrderId());

        // Source stock order availableQuantity depleted from 400.00 -> 20.00
        em.flush();
        StockOrder updatedSource = em.find(StockOrder.class, sourceLot.getId());
        assertEquals(0, new BigDecimal("20.00").compareTo(updatedSource.getAvailableQuantity()));

        // Replay with identical Idempotency-Key returns same processingOrderId with replayed=true and does NOT double-deplete!
        ApiExtProcessingSyncResponse secondSync = syncService.syncProcessingOrder(idemKey, poReq, principal, Language.ES);
        assertTrue(secondSync.isDuplicate());
        assertEquals(firstSync.getProcessingOrderId(), secondSync.getProcessingOrderId());
        assertEquals(0, new BigDecimal("20.00").compareTo(em.find(StockOrder.class, sourceLot.getId()).getAvailableQuantity()));

        // 4) Audited sub-lot adjustment (positive delta) and negative rejection guard
        ApiExtStockOrderAdjustRequest adjustUp = new ApiExtStockOrderAdjustRequest();
        adjustUp.setCompanyId(company.getId());
        adjustUp.setInternalLotNumber("504-2");
        adjustUp.setDeltaQuantity(new BigDecimal("15.00"));
        adjustUp.setAuditNote(" | [ADJUST] +15.00 lbs");
        ApiExtStockOrderAdjustResponse adjusted = syncService.adjustProcessingStockOrder(adjustUp, principal);
        assertEquals(0, new BigDecimal("380.00").compareTo(adjusted.getPreviousQuantity()));
        assertEquals(0, new BigDecimal("395.00").compareTo(adjusted.getNewQuantity()));
        assertTrue(em.find(StockOrder.class, adjusted.getStockOrderId()).getComments().contains("[ADJUST]"));

        ApiExtStockOrderAdjustRequest adjustTooLow = new ApiExtStockOrderAdjustRequest();
        adjustTooLow.setCompanyId(company.getId());
        adjustTooLow.setInternalLotNumber("504-2");
        adjustTooLow.setDeltaQuantity(new BigDecimal("-999.00"));
        ApiException negEx = assertThrows(ApiException.class,
                () -> syncService.adjustProcessingStockOrder(adjustTooLow, principal));
        assertEquals(ApiStatus.VALIDATION_ERROR, negEx.getApiStatus());

        // 5) Audited void across lotBase and lotBase-* sub-lots records ExtStockOrder cancellation
        StockOrder baseLot = new StockOrder();
        baseLot.setCreatedBy(operator);
        baseLot.setCompany(company);
        baseLot.setFacility(facility);
        baseLot.setSemiProduct(sizeSp);
        baseLot.setMeasurementUnitType(lbs);
        baseLot.setOrderType(OrderType.PROCESSING_ORDER);
        baseLot.setInternalLotNumber("504");
        baseLot.setTotalQuantity(new BigDecimal("100.00"));
        baseLot.setFulfilledQuantity(new BigDecimal("100.00"));
        baseLot.setAvailableQuantity(new BigDecimal("100.00"));
        baseLot.setAvailable(Boolean.TRUE);
        em.persist(baseLot);
        em.flush();

        ApiExtStockOrderVoidRequest voidReq = new ApiExtStockOrderVoidRequest();
        voidReq.setCompanyId(company.getId());
        voidReq.setLotBase("504");
        voidReq.setReason("Reclasificación solicitada por planta");
        voidReq.setAuditNote(" | [VOID] Reclasificación");
        ApiExtStockOrderVoidResponse voidResp = syncService.voidProcessingStockOrders(voidReq, principal);
        assertTrue(voidResp.getVoidedCount() >= 2);
        assertTrue(voidResp.getVoidedStockOrderIds().contains(baseLot.getId()));
        assertTrue(voidResp.getVoidedStockOrderIds().contains(sourceLot.getId()));

        StockOrder voidedBase = em.find(StockOrder.class, baseLot.getId());
        assertEquals(Boolean.FALSE, voidedBase.getAvailable());
        assertEquals(0, BigDecimal.ZERO.compareTo(voidedBase.getTotalQuantity()));
        ExtStockOrder extCanceled = em.find(ExtStockOrder.class, baseLot.getId());
        assertNotNull(extCanceled);
        assertNotNull(extCanceled.getCanceledAt());
        assertEquals("Reclasificación solicitada por planta", extCanceled.getCancellationReason());
    }
}
