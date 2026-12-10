package com.abelium.inatrace.components.stockorder;

import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.codebook.processing_evidence_type.ProcessingEvidenceTypeService;
import com.abelium.inatrace.components.codebook.processingevidencefield.ProcessingEvidenceFieldService;
import com.abelium.inatrace.components.codebook.semiproduct.SemiProductService;
import com.abelium.inatrace.components.company.CompanyQueries;
import com.abelium.inatrace.components.currencies.CurrencyService;
import com.abelium.inatrace.components.facility.FacilityService;
import com.abelium.inatrace.components.product.FinalProductService;
import com.abelium.inatrace.components.stockorder.api.ApiHistoryTimelineItem;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrderHistory;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrderHistoryTimelineItem;
import com.abelium.inatrace.components.codebook.measure_unit_type.api.ApiMeasureUnitType;
import com.abelium.inatrace.components.payment.api.ApiPayment;
import com.abelium.inatrace.db.entities.payment.Payment;
import com.abelium.inatrace.db.entities.payment.PaymentPurposeType;
import com.abelium.inatrace.db.entities.processingorder.ProcessingOrder;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.StockOrderStatus;
import com.abelium.inatrace.db.entities.stockorder.Transaction;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.db.entities.stockorder.enums.PreferredWayOfPayment;
import com.abelium.inatrace.db.entities.stockorder.enums.TransactionStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockOrderServiceTest {

    @Mock
    private FacilityService facilityService;
    @Mock
    private ProcessingEvidenceFieldService procEvidenceFieldService;
    @Mock
    private ProcessingEvidenceTypeService procEvidenceTypeService;
    @Mock
    private SemiProductService semiProductService;
    @Mock
    private FinalProductService finalProductService;
    @Mock
    private CurrencyService currencyService;
    @Mock
    private CompanyQueries companyQueries;
    @Mock
    private MessageSource messageSource;
    @Mock
    private EntityManager entityManager;
    @Mock
    private TypedQuery<Payment> paymentTypedQuery;

    private StockOrderService stockOrderService;
    private Method calculateNetQuantityMethod;
    private Method calculateBalanceForPurchaseOrderMethod;
    private Method calculateProducerPaymentsMethod;
    private Method calculateFarmerPaymentsMethod;
    private Method calculateRepetitionsMethod;
    private Method calculateFulfilledQuantityMethod;
    private Method calculateUsedQuantityMethod;
    private Method restrictToPublicReceiptFieldsMethod;

    @BeforeEach
    void setUp() throws Exception {
        stockOrderService = new StockOrderService(
                facilityService,
                procEvidenceFieldService,
                procEvidenceTypeService,
                semiProductService,
                finalProductService,
                currencyService,
                companyQueries,
                messageSource
        );
        ReflectionTestUtils.setField(stockOrderService, "em", entityManager);

        calculateNetQuantityMethod = StockOrderService.class.getDeclaredMethod("calculateNetQuantity", ApiStockOrder.class, StockOrder.class);
        calculateNetQuantityMethod.setAccessible(true);

        calculateBalanceForPurchaseOrderMethod = StockOrderService.class.getDeclaredMethod("calculateBalanceForPurchaseOrder", StockOrder.class);
        calculateBalanceForPurchaseOrderMethod.setAccessible(true);

        calculateProducerPaymentsMethod = StockOrderService.class.getDeclaredMethod("calculateProducerPayments", BigDecimal.class, BigDecimal.class);
        calculateProducerPaymentsMethod.setAccessible(true);

        calculateFarmerPaymentsMethod = StockOrderService.class.getDeclaredMethod("calculateFarmerPayments", ApiStockOrderHistory.class);
        calculateFarmerPaymentsMethod.setAccessible(true);

        calculateRepetitionsMethod = StockOrderService.class.getDeclaredMethod("calculateRepetitions", List.class);
        calculateRepetitionsMethod.setAccessible(true);

        calculateFulfilledQuantityMethod = StockOrderService.class.getDeclaredMethod("calculateFulfilledQuantity", List.class, Long.class);
        calculateFulfilledQuantityMethod.setAccessible(true);

        calculateUsedQuantityMethod = StockOrderService.class.getDeclaredMethod("calculateUsedQuantity", List.class, Long.class);
        calculateUsedQuantityMethod.setAccessible(true);

        restrictToPublicReceiptFieldsMethod = StockOrderService.class.getDeclaredMethod("restrictToPublicReceiptFields", ApiStockOrder.class);
        restrictToPublicReceiptFieldsMethod.setAccessible(true);
    }

    // -------------------------------------------------------------------------
    // Net Quantity & Moisture Calculations
    // -------------------------------------------------------------------------

    @Test
    void testCalculateNetQuantity_withMoisture() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setTotalGrossQuantity(new BigDecimal("1000.00"));
        api.setTare(new BigDecimal("50.00"));
        api.setDamagedWeightDeduction(new BigDecimal("20.00"));
        api.setMoisturePercentage(new BigDecimal("10.00"));

        StockOrder entity = new StockOrder();

        calculateNetQuantityMethod.invoke(stockOrderService, api, entity);

        // deliveredQuantity = 1000 - 50 = 950
        // moistureDeduction = 950 * 10 / 100 = 95.00
        // expected net = 950 - 95.00 - 20 = 835.00

        assertEquals(new BigDecimal("95.00"), entity.getMoistureWeightDeduction().setScale(2, RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("835.00"), entity.getNetQuantity().setScale(2, RoundingMode.HALF_UP));
    }

    @Test
    void testCalculateNetQuantity_unocaceHumidityDeductionContract() throws Exception {
        // UNOCACE Card #32: gross = 100 lb, tare = 0 lb, damaged = 1 lb, moisture = 30%
        // Expected: moistureDeduction = 30.00 lb, netQuantity = 69.00 lb (not 69.30 lb)
        ApiStockOrder api = new ApiStockOrder();
        api.setTotalGrossQuantity(new BigDecimal("100.00"));
        api.setTare(BigDecimal.ZERO);
        api.setDamagedWeightDeduction(new BigDecimal("1.00"));
        api.setMoisturePercentage(new BigDecimal("30.00"));

        StockOrder entity = new StockOrder();

        calculateNetQuantityMethod.invoke(stockOrderService, api, entity);

        assertEquals(new BigDecimal("30.00"), entity.getMoistureWeightDeduction().setScale(2, RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("69.00"), entity.getNetQuantity().setScale(2, RoundingMode.HALF_UP));
    }

    @Test
    void testCalculateNetQuantity_noMoisture() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setTotalGrossQuantity(new BigDecimal("500.00"));
        api.setTare(new BigDecimal("10.00"));
        api.setDamagedWeightDeduction(new BigDecimal("5.00"));
        api.setMoisturePercentage(null);

        StockOrder entity = new StockOrder();

        calculateNetQuantityMethod.invoke(stockOrderService, api, entity);

        // grossTareDamaged = 500 - 10 - 5 = 485
        // expected net = 485

        assertEquals(BigDecimal.ZERO, entity.getMoistureWeightDeduction());
        assertEquals(new BigDecimal("485.00"), entity.getNetQuantity().setScale(2, RoundingMode.HALF_UP));
    }

    @Test
    void testCalculateNetQuantity_nullsGracefully() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        StockOrder entity = new StockOrder();

        calculateNetQuantityMethod.invoke(stockOrderService, api, entity);

        assertEquals(BigDecimal.ZERO, entity.getMoistureWeightDeduction());
        assertEquals(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), entity.getNetQuantity().setScale(2, RoundingMode.HALF_UP));
    }

    // -------------------------------------------------------------------------
    // HU-16: Core calculateQuantities Processing Logic
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("calculateQuantities sets total, fulfilled and available quantities on new PURCHASE_ORDER")
    void calculateQuantities_purchaseOrder_setsQuantitiesForNewOrder() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setOrderType(OrderType.PURCHASE_ORDER);
        api.setTotalQuantity(new BigDecimal("500.00"));
        api.setFulfilledQuantity(new BigDecimal("500.00"));

        StockOrder stockOrder = new StockOrder();

        stockOrderService.calculateQuantities(api, stockOrder, null, null);

        assertEquals(new BigDecimal("500.00"), stockOrder.getTotalQuantity());
        assertEquals(new BigDecimal("500.00"), stockOrder.getFulfilledQuantity());
        assertEquals(new BigDecimal("500.00"), stockOrder.getAvailableQuantity());
    }

    @Test
    @DisplayName("calculateQuantities sets quantities from API on new GENERAL_ORDER")
    void calculateQuantities_generalOrder_setsQuantitiesForNewOrder() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setOrderType(OrderType.GENERAL_ORDER);
        api.setTotalQuantity(new BigDecimal("1000.00"));
        api.setFulfilledQuantity(new BigDecimal("400.00"));
        api.setAvailableQuantity(new BigDecimal("350.00"));

        StockOrder stockOrder = new StockOrder();

        stockOrderService.calculateQuantities(api, stockOrder, null, null);

        assertEquals(new BigDecimal("1000.00"), stockOrder.getTotalQuantity());
        assertEquals(new BigDecimal("400.00"), stockOrder.getFulfilledQuantity());
        assertEquals(new BigDecimal("350.00"), stockOrder.getAvailableQuantity());
    }

    @Test
    @DisplayName("calculateQuantities validates mandatory parameters")
    void calculateQuantities_nullValidations() {
        ApiStockOrder api = new ApiStockOrder();

        ApiException ex1 = assertThrows(ApiException.class, () ->
                stockOrderService.calculateQuantities(api, new StockOrder(), null, null));
        assertTrue(ex1.getMessage().contains("OrderType needs to be provided!"));

        api.setOrderType(OrderType.PURCHASE_ORDER);
        ApiException ex2 = assertThrows(ApiException.class, () ->
                stockOrderService.calculateQuantities(api, new StockOrder(), null, null));
        assertTrue(ex2.getMessage().contains("Total quantity cannot be null!"));

        api.setTotalQuantity(new BigDecimal("100.00"));
        ApiException ex3 = assertThrows(ApiException.class, () ->
                stockOrderService.calculateQuantities(api, new StockOrder(), null, null));
        assertTrue(ex3.getMessage().contains("Fulfilled quantity cannot be null!"));
    }

    @Test
    @DisplayName("calculateQuantities on existing entity with processing order deducts used transaction quantity")
    void calculateQuantities_existingOrderWithProcessingOrderTransactions() throws Exception {
        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 10L);
        stockOrder.setOrderType(OrderType.PROCESSING_ORDER);
        stockOrder.setFulfilledQuantity(new BigDecimal("500.00"));
        stockOrder.setAvailableQuantity(new BigDecimal("500.00"));

        Transaction tx = new Transaction();
        ReflectionTestUtils.setField(tx, "id", 101L);
        tx.setStatus(TransactionStatus.EXECUTED);
        tx.setSourceStockOrder(stockOrder);
        tx.setOutputQuantity(new BigDecimal("120.00"));
        tx.setInputQuantity(new BigDecimal("120.00"));

        ProcessingOrder processingOrder = new ProcessingOrder();
        com.abelium.inatrace.db.entities.processingaction.ProcessingAction action = new com.abelium.inatrace.db.entities.processingaction.ProcessingAction();
        action.setType(com.abelium.inatrace.types.ProcessingActionType.TRANSFER);
        processingOrder.setProcessingAction(action);
        processingOrder.setInputTransactions(Collections.singleton(tx));

        ApiStockOrder api = new ApiStockOrder();
        api.setOrderType(OrderType.PROCESSING_ORDER);
        api.setTotalQuantity(new BigDecimal("500.00"));
        api.setFulfilledQuantity(new BigDecimal("500.00"));

        stockOrderService.calculateQuantities(api, stockOrder, processingOrder, null);

        // Available quantity = fulfilledQuantity (500) - lastUsedQuantity (0) - usedQuantity (120) = 380
        assertEquals(new BigDecimal("380.00"), stockOrder.getAvailableQuantity());
    }

    // -------------------------------------------------------------------------
    // HU-16: Core calculateBalanceForPurchaseOrder Logic
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("calculateBalanceForPurchaseOrder returns null for non-purchase orders or null cost")
    void calculateBalanceForPurchaseOrder_returnsNullForInvalidOrder() throws Exception {
        StockOrder nonPurchase = new StockOrder();
        nonPurchase.setOrderType(OrderType.PROCESSING_ORDER);
        nonPurchase.setCost(new BigDecimal("1000.00"));

        BigDecimal b1 = (BigDecimal) calculateBalanceForPurchaseOrderMethod.invoke(stockOrderService, nonPurchase);
        assertNull(b1);

        StockOrder noCost = new StockOrder();
        noCost.setOrderType(OrderType.PURCHASE_ORDER);
        noCost.setCost(null);

        BigDecimal b2 = (BigDecimal) calculateBalanceForPurchaseOrderMethod.invoke(stockOrderService, noCost);
        assertNull(b2);
    }

    @Test
    @DisplayName("calculateBalanceForPurchaseOrder deducts FIRST_INSTALLMENT and collector amounts")
    void calculateBalanceForPurchaseOrder_withFirstInstallmentAndCollector() throws Exception {
        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 55L);
        stockOrder.setOrderType(OrderType.PURCHASE_ORDER);
        stockOrder.setCost(new BigDecimal("1000.00"));

        Payment payment = new Payment();
        payment.setPaymentPurposeType(PaymentPurposeType.FIRST_INSTALLMENT);
        payment.setAmount(new BigDecimal("300.00"));
        payment.setPreferredWayOfPayment(PreferredWayOfPayment.BANK_TRANSFER);
        payment.setAmountPaidToTheCollector(new BigDecimal("50.00"));

        when(entityManager.createNamedQuery("Payment.listPaymentsByPurchaseId", Payment.class)).thenReturn(paymentTypedQuery);
        when(paymentTypedQuery.setParameter("purchaseId", 55L)).thenReturn(paymentTypedQuery);
        when(paymentTypedQuery.getResultList()).thenReturn(Collections.singletonList(payment));

        BigDecimal balance = (BigDecimal) calculateBalanceForPurchaseOrderMethod.invoke(stockOrderService, stockOrder);

        // Cost (1000) - amount (300) - collector (50) = 650.00
        assertEquals(new BigDecimal("650.00"), balance);
    }

    @Test
    @DisplayName("calculateBalanceForPurchaseOrder skips collector deduction when CASH_VIA_COLLECTOR")
    void calculateBalanceForPurchaseOrder_withCashViaCollector() throws Exception {
        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 56L);
        stockOrder.setOrderType(OrderType.PURCHASE_ORDER);
        stockOrder.setCost(new BigDecimal("1000.00"));

        Payment payment = new Payment();
        payment.setPaymentPurposeType(PaymentPurposeType.FIRST_INSTALLMENT);
        payment.setAmount(new BigDecimal("300.00"));
        payment.setPreferredWayOfPayment(PreferredWayOfPayment.CASH_VIA_COLLECTOR);
        payment.setAmountPaidToTheCollector(new BigDecimal("50.00"));

        when(entityManager.createNamedQuery("Payment.listPaymentsByPurchaseId", Payment.class)).thenReturn(paymentTypedQuery);
        when(paymentTypedQuery.setParameter("purchaseId", 56L)).thenReturn(paymentTypedQuery);
        when(paymentTypedQuery.getResultList()).thenReturn(Collections.singletonList(payment));

        BigDecimal balance = (BigDecimal) calculateBalanceForPurchaseOrderMethod.invoke(stockOrderService, stockOrder);

        // When CASH_VIA_COLLECTOR: balance = cost (1000) - amount (300) = 700.00 (collector amount not deducted)
        assertEquals(new BigDecimal("700.00"), balance);
    }

    // -------------------------------------------------------------------------
    // HU-16: Core Producer & Transaction Quantities Calculations
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("calculateProducerPayments calculates price per kg correctly and handles edge cases")
    void calculateProducerPayments_calculations() throws Exception {
        BigDecimal paidEur = new BigDecimal("1500.00");
        BigDecimal coffeeKg = new BigDecimal("500.00");

        BigDecimal pricePerKg = (BigDecimal) calculateProducerPaymentsMethod.invoke(stockOrderService, paidEur, coffeeKg);
        assertEquals(new BigDecimal("3.000"), pricePerKg);

        // Zero checks: returns null if either paidEur or coffeeKg is BigDecimal.ZERO
        assertNull(calculateProducerPaymentsMethod.invoke(stockOrderService, BigDecimal.ZERO, coffeeKg));
        assertNull(calculateProducerPaymentsMethod.invoke(stockOrderService, paidEur, BigDecimal.ZERO));
    }

    @Test
    @DisplayName("calculateFulfilledQuantity and calculateUsedQuantity calculate correctly and ignore CANCELED")
    void calculateFulfilledQuantity_and_calculateUsedQuantity_logic() throws Exception {
        StockOrder so = new StockOrder();
        ReflectionTestUtils.setField(so, "id", 77L);

        Transaction activeTx = new Transaction();
        activeTx.setStatus(TransactionStatus.EXECUTED);
        activeTx.setSourceStockOrder(so);
        activeTx.setInputQuantity(new BigDecimal("200.00"));
        activeTx.setOutputQuantity(new BigDecimal("180.00"));

        Transaction canceledTx = new Transaction();
        canceledTx.setStatus(TransactionStatus.CANCELED);
        canceledTx.setSourceStockOrder(so);
        canceledTx.setInputQuantity(new BigDecimal("50.00"));
        canceledTx.setOutputQuantity(new BigDecimal("45.00"));

        List<Transaction> txList = Arrays.asList(activeTx, canceledTx);

        // Fulfilled quantity: sums inputQuantity of non-canceled tx
        BigDecimal fulfilled = (BigDecimal) calculateFulfilledQuantityMethod.invoke(stockOrderService, txList, 77L);
        assertEquals(new BigDecimal("200.00"), fulfilled);

        // Used quantity: sums outputQuantity of non-canceled tx
        BigDecimal used = (BigDecimal) calculateUsedQuantityMethod.invoke(stockOrderService, txList, 77L);
        assertEquals(new BigDecimal("180.00"), used);

        // Empty list returns ZERO
        assertEquals(BigDecimal.ZERO, calculateFulfilledQuantityMethod.invoke(stockOrderService, Collections.emptyList(), 77L));
        assertEquals(BigDecimal.ZERO, calculateUsedQuantityMethod.invoke(stockOrderService, Collections.emptyList(), 77L));
    }

    // -------------------------------------------------------------------------
    // Variety & Certification Classifiers
    // -------------------------------------------------------------------------

    @Test
    void isCcn51Variety_reconoceTextoYNumero() {
        assertTrue(StockOrderService.isCcn51Variety("CCN51"));
        assertTrue(StockOrderService.isCcn51Variety("ccn51"));
        assertTrue(StockOrderService.isCcn51Variety("2"));
        assertFalse(StockOrderService.isCcn51Variety("1"));
        assertFalse(StockOrderService.isCcn51Variety("NACIONAL"));
        assertFalse(StockOrderService.isCcn51Variety(null));
    }

    @Test
    void isNonOrganicCertificationName_convencionalYTransicion() {
        assertTrue(StockOrderService.isNonOrganicCertificationName("Convencional Fairtrade"));
        assertTrue(StockOrderService.isNonOrganicCertificationName("Transición / Fairtrade / SPP"));
        assertTrue(StockOrderService.isNonOrganicCertificationName("Transition / Fairtrade / SPP"));
        assertFalse(StockOrderService.isNonOrganicCertificationName("Organico UE/NOP/Fairtrade/SPP"));
        assertFalse(StockOrderService.isNonOrganicCertificationName(null));
    }

    // -------------------------------------------------------------------------
    // Farmer Payments, Repetitions & Quantities Edge Cases
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("calculateFarmerPayments returns weighted price per kg when all farmers are fully paid")
    void calculateFarmerPayments_farmersFullyPaid_calculatesWeightedAverage() throws Exception {
        ApiStockOrder order = new ApiStockOrder();
        order.setBalance(BigDecimal.ZERO);
        order.setFulfilledQuantity(new BigDecimal("100.00"));
        ApiMeasureUnitType unitType = new ApiMeasureUnitType();
        unitType.setWeight(new BigDecimal("1.00"));
        order.setMeasureUnitType(unitType);

        ApiPayment payment = new ApiPayment();
        payment.setAmount(new BigDecimal("300.00"));
        payment.setCurrency("USD");
        payment.setFormalCreationTime(LocalDate.of(2026, 9, 24));
        order.setPayments(Collections.singletonList(payment));

        when(currencyService.convertAtDate(eq("USD"), eq("USD"), eq(new BigDecimal("300.00")), any(Date.class)))
                .thenReturn(new BigDecimal("300.00"));

        ApiStockOrderHistoryTimelineItem item = new ApiStockOrderHistoryTimelineItem();
        item.setPurchaseOrders(Collections.singletonList(order));

        ApiStockOrderHistory history = new ApiStockOrderHistory();
        history.setTimelineItems(Collections.singletonList(item));

        BigDecimal result = (BigDecimal) calculateFarmerPaymentsMethod.invoke(stockOrderService, history);
        // 300 USD / (100 kg * 1.00) = 3.000
        assertEquals(new BigDecimal("3.000"), result);
    }

    @Test
    @DisplayName("calculateFarmerPayments returns null when any farmer has outstanding balance")
    void calculateFarmerPayments_farmerNotFullyPaid_returnsNull() throws Exception {
        ApiStockOrder order = new ApiStockOrder();
        order.setBalance(new BigDecimal("50.00")); // outstanding balance > 0
        order.setFulfilledQuantity(new BigDecimal("100.00"));

        ApiStockOrderHistoryTimelineItem item = new ApiStockOrderHistoryTimelineItem();
        item.setPurchaseOrders(Collections.singletonList(order));

        ApiStockOrderHistory history = new ApiStockOrderHistory();
        history.setTimelineItems(Collections.singletonList(item));

        BigDecimal result = (BigDecimal) calculateFarmerPaymentsMethod.invoke(stockOrderService, history);
        assertNull(result);
    }

    @Test
    @DisplayName("calculateRepetitions counts consecutive repeated event names correctly")
    void calculateRepetitions_countsConsecutiveEvents() throws Exception {
        ApiHistoryTimelineItem ev1 = new ApiHistoryTimelineItem();
        ev1.setName("HARVEST");
        ApiHistoryTimelineItem ev2 = new ApiHistoryTimelineItem();
        ev2.setName("FERMENTATION");
        ApiHistoryTimelineItem ev3 = new ApiHistoryTimelineItem();
        ev3.setName("FERMENTATION");
        ApiHistoryTimelineItem ev4 = new ApiHistoryTimelineItem();
        ev4.setName("FERMENTATION");
        ApiHistoryTimelineItem ev5 = new ApiHistoryTimelineItem();
        ev5.setName("DRYING");

        @SuppressWarnings("unchecked")
        List<Integer> repetitions = (List<Integer>) calculateRepetitionsMethod.invoke(
                stockOrderService, Arrays.asList(ev1, ev2, ev3, ev4, ev5));

        assertEquals(Arrays.asList(0, 0, 1, 2, 0), repetitions);
    }

    @Test
    @DisplayName("calculateQuantities with newInputTransactionId subtracts new transaction output quantity")
    void calculateQuantities_existingOrderWithNewInputTransactionId() throws Exception {
        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 20L);
        stockOrder.setOrderType(OrderType.PURCHASE_ORDER);
        stockOrder.setFulfilledQuantity(new BigDecimal("1000.00"));
        stockOrder.setAvailableQuantity(new BigDecimal("1000.00"));

        Transaction tx1 = new Transaction();
        ReflectionTestUtils.setField(tx1, "id", 501L);
        tx1.setOutputQuantity(new BigDecimal("250.00"));

        ProcessingOrder processingOrder = new ProcessingOrder();
        com.abelium.inatrace.db.entities.processingaction.ProcessingAction action = new com.abelium.inatrace.db.entities.processingaction.ProcessingAction();
        action.setType(com.abelium.inatrace.types.ProcessingActionType.TRANSFER);
        processingOrder.setProcessingAction(action);
        processingOrder.setInputTransactions(Collections.singleton(tx1));

        ApiStockOrder api = new ApiStockOrder();
        api.setOrderType(OrderType.PURCHASE_ORDER);
        api.setTotalQuantity(new BigDecimal("1000.00"));
        api.setFulfilledQuantity(new BigDecimal("1000.00"));

        stockOrderService.calculateQuantities(api, stockOrder, processingOrder, 501L);

        // Available quantity = 1000 - 250 = 750.00
        assertEquals(new BigDecimal("750.00"), stockOrder.getAvailableQuantity());
    }

    @Test
    @DisplayName("calculateQuantities recalculates available quantity when lastUsedQuantity is present and no processingOrder")
    void calculateQuantities_existingOrderWithoutProcessingOrder_recalculatesAvailable() throws Exception {
        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 21L);
        stockOrder.setOrderType(OrderType.PURCHASE_ORDER);
        // Fulfilled 800, available 600 -> lastUsedQuantity = 200
        stockOrder.setFulfilledQuantity(new BigDecimal("800.00"));
        stockOrder.setAvailableQuantity(new BigDecimal("600.00"));

        ApiStockOrder api = new ApiStockOrder();
        api.setOrderType(OrderType.PURCHASE_ORDER);
        api.setTotalQuantity(new BigDecimal("900.00"));
        api.setFulfilledQuantity(new BigDecimal("900.00"));

        stockOrderService.calculateQuantities(api, stockOrder, null, null);

        // Available quantity = api.fulfilledQuantity (900) - lastUsedQuantity (200) = 700.00
        assertEquals(new BigDecimal("700.00"), stockOrder.getAvailableQuantity());
    }

    @Test
    @DisplayName("assignDeliveryReceipt: does not assign receipt when company has feature disabled (FV default)")
    void assignDeliveryReceipt_disabledByDefaultForCompany() {
        StockOrder entity = new StockOrder();
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        // FV configuration with onlyOrganicProduction = true, but no enableDeliveryReceipt
        Map<String, Object> config = new HashMap<>();
        config.put("onlyOrganicProduction", true);
        company.setConfiguration(config);
        entity.setCompany(company);

        ApiStockOrder apiStockOrder = new ApiStockOrder();
        stockOrderService.assignDeliveryReceipt(entity, apiStockOrder);

        assertNull(entity.getDeliveryReceipt(), "Receipt must be null when disabled for company");
        assertNull(apiStockOrder.getDeliveryReceipt(), "API receipt must be null when disabled for company");
    }

    @Test
    @DisplayName("assignDeliveryReceipt: assigns next sequential receipt when enabled for company (UNOCACE)")
    void assignDeliveryReceipt_enabledForCompany_assignsNextSequence() {
        StockOrder entity = new StockOrder();
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 2L);
        Map<String, Object> config = new HashMap<>();
        config.put("enableDeliveryReceipt", true);
        company.setConfiguration(config);
        entity.setCompany(company);

        jakarta.persistence.Query mockQuery = mock(jakarta.persistence.Query.class);
        when(entityManager.createNativeQuery(contains("MAX(CASE WHEN deliveryreceipt"))).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(3);

        ApiStockOrder apiStockOrder = new ApiStockOrder();
        stockOrderService.assignDeliveryReceipt(entity, apiStockOrder);

        assertEquals("0004", entity.getDeliveryReceipt(), "Next sequence from 3 should be 0004");
        assertEquals("0004", apiStockOrder.getDeliveryReceipt());
    }

    @Test
    @DisplayName("assignDeliveryReceipt: preserves existing delivery receipt on entity")
    void assignDeliveryReceipt_preservesExistingReceipt() {
        StockOrder entity = new StockOrder();
        entity.setDeliveryReceipt("0005");
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 2L);
        company.setConfiguration(Map.of("enableDeliveryReceipt", true));
        entity.setCompany(company);

        ApiStockOrder apiStockOrder = new ApiStockOrder();
        stockOrderService.assignDeliveryReceipt(entity, apiStockOrder);

        assertEquals("0005", entity.getDeliveryReceipt(), "Existing receipt on entity must be preserved");
        assertEquals("0005", apiStockOrder.getDeliveryReceipt());
    }

    @Test
    @DisplayName("assignDeliveryReceipt: respects apiStockOrder supplied delivery receipt")
    void assignDeliveryReceipt_respectsApiReceipt() {
        StockOrder entity = new StockOrder();
        ApiStockOrder apiStockOrder = new ApiStockOrder();
        apiStockOrder.setDeliveryReceipt("0042");

        stockOrderService.assignDeliveryReceipt(entity, apiStockOrder);

        assertEquals("0042", entity.getDeliveryReceipt());
    }

    @Test
    @DisplayName("ensureDeliveryReceipt: computes receipt for existing order when company has feature enabled")
    void ensureDeliveryReceipt_computesForExistingOrder() {
        StockOrder entity = new StockOrder();
        ReflectionTestUtils.setField(entity, "id", 100L);
        entity.setOrderType(OrderType.PURCHASE_ORDER);
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 2L);
        company.setConfiguration(Map.of("enableDeliveryReceipt", true));
        entity.setCompany(company);

        jakarta.persistence.Query mockQuery = mock(jakarta.persistence.Query.class);
        when(entityManager.createNativeQuery(contains("count(*) FROM stockorder"))).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(7L);

        stockOrderService.ensureDeliveryReceipt(entity);

        assertEquals("0007", entity.getDeliveryReceipt());
    }

    @Test
    @DisplayName("ensureDeliveryReceipt: does nothing when company has feature disabled (FV default)")
    void ensureDeliveryReceipt_doesNothingWhenDisabled() {
        StockOrder entity = new StockOrder();
        ReflectionTestUtils.setField(entity, "id", 100L);
        entity.setOrderType(OrderType.PURCHASE_ORDER);
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Collections.emptyMap());
        entity.setCompany(company);

        stockOrderService.ensureDeliveryReceipt(entity);

        assertNull(entity.getDeliveryReceipt());
    }

    @Test
    @DisplayName("getQuotaBalance: computes remaining balance for specific plot in delivery unit (Libra)")
    void getQuotaBalance_computesRemainingBalanceForPlot() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 2L);

        com.abelium.inatrace.db.entities.common.Plot plot1 = new com.abelium.inatrace.db.entities.common.Plot();
        plot1.setPlotName("LOTE-3");
        plot1.setProductionEstimate(new BigDecimal("57.49"));
        farmer.setPlots(Set.of(plot1));

        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(2L))).thenReturn(farmer);

        // Mock deliveries query for parcel
        TypedQuery<BigDecimal> mockParcelQuery = mock(TypedQuery.class);
        when(mockParcelQuery.setParameter(anyString(), any())).thenReturn(mockParcelQuery);
        when(mockParcelQuery.getSingleResult()).thenReturn(new BigDecimal("900.00"));

        when(entityManager.createQuery(anyString(), eq(BigDecimal.class)))
                .thenReturn(mockParcelQuery);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(1L, 2L, "LOTE-3", null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("57.49"), result.getInitialQuota());
        // 57.49 qq * 100 = 5749.00 Libra
        assertEquals(new BigDecimal("5749.00"), result.getInitialQuotaInUnit());
        assertEquals(new BigDecimal("900.00"), result.getTotalDelivered());
        // 5749.00 - 900.00 = 4849.00 Libra
        assertEquals(new BigDecimal("4849.00"), result.getRemainingBalance());
        assertEquals(new BigDecimal("48.49"), result.getRemainingBalanceInQq());
        assertFalse(result.getIsExceeded());
        assertFalse(result.getIsNearLimit());
        assertEquals("Libra", result.getUnit());
    }

    @Test
    @DisplayName("getQuotaBalance: marks isExceeded when delivered quantity exceeds initial quota")
    void getQuotaBalance_marksExceededWhenDeliveredExceedsQuota() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 2L);

        com.abelium.inatrace.db.entities.common.Plot plot1 = new com.abelium.inatrace.db.entities.common.Plot();
        plot1.setPlotName("LOTE-1");
        plot1.setProductionEstimate(new BigDecimal("10.00")); // 1000 lbs
        farmer.setPlots(Set.of(plot1));

        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(2L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("1200.00")); // delivered 1200 lbs

        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(1L, 2L, "LOTE-1", null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("-200.00"), result.getRemainingBalance());
        assertTrue(result.getIsExceeded());
    }

    @Test
    @DisplayName("getQuotaBalance: returns 0 when company has enableQuotaBalance disabled (e.g. Fortaleza del Valle)")
    void getQuotaBalance_returnsZeroWhenCompanyDisabled() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 10L);
        // Sin enableQuotaBalance (o con false)
        company.setConfiguration(Map.of("onlyOrganicProduction", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(10L))).thenReturn(company);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(10L, 2L, "LOTE-1", null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("0.00"), result.getRemainingBalance());
        assertEquals(new BigDecimal("0.00"), result.getInitialQuota());
        assertFalse(result.getIsExceeded());
    }

    @Test
    @DisplayName("getQuotaBalance: defaults to 0 when farmer or plot has no quota estimate registered")
    void getQuotaBalance_defaultsToZeroWhenEstimateNull() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 2L);
        // Sin parcelas ni estimación
        farmer.setPlots(Set.of());

        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(2L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(BigDecimal.ZERO);
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(1L, 2L, null, null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("0.00"), result.getRemainingBalance());
        assertEquals(new BigDecimal("0.00"), result.getInitialQuota());
        assertTrue(result.getIsExceeded());
    }

    @Test
    @DisplayName("getQuotaBalance: uses custom quotaAlertThresholdPercent (75%) and marks isNearLimit appropriately")
    void getQuotaBalance_usesCustomAlertThreshold() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of(
                "enableQuotaBalance", true,
                "quotaAlertThresholdPercent", 75
        ));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 2L);

        com.abelium.inatrace.db.entities.common.Plot plot1 = new com.abelium.inatrace.db.entities.common.Plot();
        plot1.setPlotName("LOTE-1");
        plot1.setProductionEstimate(new BigDecimal("10.00")); // 1000 lbs
        farmer.setPlots(Set.of(plot1));

        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(2L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        // Delivered 760 lbs -> remaining 240 lbs (24% remaining <= 25% remaining threshold)
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("760.00"));
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(1L, 2L, "LOTE-1", null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("75.00"), result.getAlertThresholdPercent());
        assertEquals(new BigDecimal("240.00"), result.getRemainingBalance());
        assertFalse(result.getIsExceeded());
        assertTrue(result.getIsNearLimit());
    }

    @Test
    @DisplayName("getQuotaBalance: defaults to 80% alert threshold when not configured")
    void getQuotaBalance_defaultAlertThreshold80Percent() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 2L);

        com.abelium.inatrace.db.entities.common.Plot plot1 = new com.abelium.inatrace.db.entities.common.Plot();
        plot1.setPlotName("LOTE-1");
        plot1.setProductionEstimate(new BigDecimal("10.00")); // 1000 lbs
        farmer.setPlots(Set.of(plot1));

        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(2L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        // Delivered 750 lbs -> remaining 250 lbs (25% remaining > 20% remaining threshold for 80%)
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("750.00"));
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        com.abelium.inatrace.components.stockorder.api.ApiQuotaBalance result =
                stockOrderService.getQuotaBalance(1L, 2L, "LOTE-1", null, LocalDate.of(2026, 9, 21), null, null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("80.00"), result.getAlertThresholdPercent());
        assertEquals(new BigDecimal("250.00"), result.getRemainingBalance());
        assertFalse(result.getIsExceeded());
        assertFalse(result.getIsNearLimit());
    }

    @Test
    @DisplayName("cancelStockOrder: successfully cancels order when available equals fulfilled quantity")
    void cancelStockOrder_success() throws Exception {
        com.abelium.inatrace.db.entities.common.User userEntity = new com.abelium.inatrace.db.entities.common.User();
        ReflectionTestUtils.setField(userEntity, "id", 10L);

        com.abelium.inatrace.db.entities.company.CompanyUser companyUser = new com.abelium.inatrace.db.entities.company.CompanyUser();
        companyUser.setUser(userEntity);

        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setUsers(Set.of(companyUser));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 100L);
        stockOrder.setCompany(company);
        stockOrder.setFulfilledQuantity(new BigDecimal("150.00"));
        stockOrder.setAvailableQuantity(new BigDecimal("150.00"));
        stockOrder.setStatus(StockOrderStatus.ACTIVE);
        stockOrder.setAvailable(true);

        when(entityManager.find(eq(StockOrder.class), eq(100L))).thenReturn(stockOrder);
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.User.class), eq(10L))).thenReturn(userEntity);

        com.abelium.inatrace.security.service.CustomUserDetails userDetails = mock(com.abelium.inatrace.security.service.CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(10L);

        ApiStockOrder result = stockOrderService.cancelStockOrder(100L, "Error en pesaje", userDetails);

        assertNotNull(result);
        assertEquals(StockOrderStatus.CANCELED, result.getStatus());
        assertEquals("Error en pesaje", result.getCancellationReason());
        assertEquals(BigDecimal.ZERO, stockOrder.getAvailableQuantity());
        assertFalse(stockOrder.getAvailable());
        assertEquals(StockOrderStatus.CANCELED, stockOrder.getStatus());
        assertNotNull(stockOrder.getCancellationTimestamp());
        assertEquals(userEntity, stockOrder.getCanceledBy());
    }

    @Test
    @DisplayName("cancelStockOrder: throws validation error when order is already canceled")
    void cancelStockOrder_alreadyCanceled() {
        com.abelium.inatrace.db.entities.common.User userEntity = new com.abelium.inatrace.db.entities.common.User();
        ReflectionTestUtils.setField(userEntity, "id", 10L);

        com.abelium.inatrace.db.entities.company.CompanyUser companyUser = new com.abelium.inatrace.db.entities.company.CompanyUser();
        companyUser.setUser(userEntity);

        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setUsers(Set.of(companyUser));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 101L);
        stockOrder.setCompany(company);
        stockOrder.setStatus(StockOrderStatus.CANCELED);

        when(entityManager.find(eq(StockOrder.class), eq(101L))).thenReturn(stockOrder);

        com.abelium.inatrace.security.service.CustomUserDetails userDetails = mock(com.abelium.inatrace.security.service.CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(10L);

        ApiException ex = org.junit.jupiter.api.Assertions.assertThrows(
                ApiException.class,
                () -> stockOrderService.cancelStockOrder(101L, "Intento duplicado", userDetails)
        );

        assertTrue(ex.getMessage().contains("already canceled"));
    }

    @Test
    @DisplayName("cancelStockOrder: throws validation error when cacao was already consumed in processing")
    void cancelStockOrder_alreadyConsumed() {
        com.abelium.inatrace.db.entities.common.User userEntity = new com.abelium.inatrace.db.entities.common.User();
        ReflectionTestUtils.setField(userEntity, "id", 10L);

        com.abelium.inatrace.db.entities.company.CompanyUser companyUser = new com.abelium.inatrace.db.entities.company.CompanyUser();
        companyUser.setUser(userEntity);

        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setUsers(Set.of(companyUser));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 102L);
        stockOrder.setCompany(company);
        stockOrder.setFulfilledQuantity(new BigDecimal("200.00"));
        stockOrder.setAvailableQuantity(new BigDecimal("50.00")); // 150 lbs already consumed!
        stockOrder.setStatus(StockOrderStatus.ACTIVE);

        when(entityManager.find(eq(StockOrder.class), eq(102L))).thenReturn(stockOrder);

        com.abelium.inatrace.security.service.CustomUserDetails userDetails = mock(com.abelium.inatrace.security.service.CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(10L);

        ApiException ex = org.junit.jupiter.api.Assertions.assertThrows(
                ApiException.class,
                () -> stockOrderService.cancelStockOrder(102L, "Anular lote procesado", userDetails)
        );

        assertTrue(ex.getMessage().contains("already been processed or consumed"));
    }

    @Test
    @DisplayName("validateQuotaBalance: passes when enableQuotaBalance is disabled on company")
    void validateQuotaBalance_disabledConfig_passes() {
        StockOrder entity = new StockOrder();
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Collections.emptyMap());
        entity.setCompany(company);

        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
    }

    @Test
    @DisplayName("validateQuotaBalance: throws exception when farmer has zero remaining quota balance")
    void validateQuotaBalance_zeroRemaining_throwsException() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(5L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 123L);
        farmer.setPlots(Set.of());
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(123L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(BigDecimal.ZERO);
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setTotalGrossQuantity(new BigDecimal("100.00"));

        Throwable thrown = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
        Throwable cause = thrown.getCause() != null ? thrown.getCause() : thrown;
        assertTrue(cause instanceof ApiException);
        assertTrue(cause.getMessage().contains("no tiene saldo de cupo disponible"));
    }

    @Test
    @DisplayName("validateQuotaBalance: throws exception when delivery quantity exceeds remaining balance")
    void validateQuotaBalance_exceedsRemaining_throwsException() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(5L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 123L);

        com.abelium.inatrace.db.entities.common.Plot plot = new com.abelium.inatrace.db.entities.common.Plot();
        plot.setPlotName("Finca San Antonio");
        plot.setProductionEstimate(new BigDecimal("45.00")); // 4500 lb
        farmer.setPlots(Set.of(plot));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(123L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        // Delivered 4000 lb, remaining is 500 lb
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("4000.00"));
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setParcelLot("Finca San Antonio");
        entity.setTotalGrossQuantity(new BigDecimal("600.00")); // 600 > 500 remaining!

        Throwable thrown = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
        Throwable cause = thrown.getCause() != null ? thrown.getCause() : thrown;
        assertTrue(cause instanceof ApiException);
        assertTrue(cause.getMessage().contains("supera el saldo de cupo disponible"));
    }

    @Test
    @DisplayName("validateQuotaBalance: passes when delivery quantity is within remaining balance")
    void validateQuotaBalance_withinRemaining_passes() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setConfiguration(Map.of("enableQuotaBalance", true));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(5L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 123L);

        com.abelium.inatrace.db.entities.common.Plot plot = new com.abelium.inatrace.db.entities.common.Plot();
        plot.setPlotName("Finca San Antonio");
        plot.setProductionEstimate(new BigDecimal("45.00")); // 4500 lb
        farmer.setPlots(Set.of(plot));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(123L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        // Delivered 4000 lb, remaining is 500 lb
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("4000.00"));
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setParcelLot("Finca San Antonio");
        entity.setTotalGrossQuantity(new BigDecimal("230.00")); // 230 <= 500 remaining!

        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
    }

    @Test
    @DisplayName("validateQuotaBalance (NET): passes when gross exceeds balance (800 > 794) but net weight is within balance (319.60 <= 794)")
    void validateQuotaBalance_netBasis_grossExceedsButNetWithinRemaining_passes() {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true, "quotaBalanceBasis", "NET"));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 97L);

        com.abelium.inatrace.db.entities.common.Plot plot = new com.abelium.inatrace.db.entities.common.Plot();
        plot.setPlotName("LOTE-4");
        plot.setProductionEstimate(new BigDecimal("10.00")); // 1000 lb
        farmer.setPlots(Set.of(plot));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(97L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        // Delivered 206 lb, remaining is 794 lb
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("206.00"));
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setParcelLot("LOTE-4");
        entity.setTotalGrossQuantity(new BigDecimal("800.00"));
        entity.setNetQuantity(new BigDecimal("319.60"));

        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
    }

    @Test
    @DisplayName("validateQuotaBalance (NET): throws exception when net weight exceeds remaining balance")
    void validateQuotaBalance_netBasis_netExceedsRemaining_throwsException() {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 1L);
        company.setConfiguration(Map.of("enableQuotaBalance", true, "quotaBalanceBasis", "NET"));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(1L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 97L);

        com.abelium.inatrace.db.entities.common.Plot plot = new com.abelium.inatrace.db.entities.common.Plot();
        plot.setPlotName("LOTE-4");
        plot.setProductionEstimate(new BigDecimal("10.00")); // 1000 lb
        farmer.setPlots(Set.of(plot));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(97L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("206.00")); // remaining 794 lb
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setParcelLot("LOTE-4");
        entity.setTotalGrossQuantity(new BigDecimal("900.00"));
        entity.setNetQuantity(new BigDecimal("800.00")); // 800 > 794 remaining!

        Throwable thrown = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
        Throwable cause = thrown.getCause() != null ? thrown.getCause() : thrown;
        assertTrue(cause instanceof ApiException);
        assertTrue(cause.getMessage().contains("supera el saldo de cupo disponible"));
    }

    @Test
    @DisplayName("validateQuotaBalance (GROSS default): still rejects when gross exceeds remaining even if net is lower (FV invariant)")
    void validateQuotaBalance_grossDefault_grossExceedsEvenIfNetLower_throwsException() {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setConfiguration(Map.of("enableQuotaBalance", true)); // no quotaBalanceBasis key -> GROSS
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.company.Company.class), eq(5L))).thenReturn(company);

        com.abelium.inatrace.db.entities.common.UserCustomer farmer = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer, "id", 123L);

        com.abelium.inatrace.db.entities.common.Plot plot = new com.abelium.inatrace.db.entities.common.Plot();
        plot.setPlotName("Finca San Antonio");
        plot.setProductionEstimate(new BigDecimal("10.00")); // 1000 lb
        farmer.setPlots(Set.of(plot));
        when(entityManager.find(eq(com.abelium.inatrace.db.entities.common.UserCustomer.class), eq(123L))).thenReturn(farmer);

        TypedQuery<BigDecimal> mockQuery = mock(TypedQuery.class);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new BigDecimal("206.00")); // remaining 794 lb
        when(entityManager.createQuery(anyString(), eq(BigDecimal.class))).thenReturn(mockQuery);

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProducerUserCustomer(farmer);
        entity.setParcelLot("Finca San Antonio");
        entity.setTotalGrossQuantity(new BigDecimal("800.00"));
        entity.setNetQuantity(new BigDecimal("319.60"));

        Throwable thrown = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateQuotaBalanceForPurchaseOrder", entity, null, null)
        );
        Throwable cause = thrown.getCause() != null ? thrown.getCause() : thrown;
        assertTrue(cause instanceof ApiException);
        assertTrue(cause.getMessage().contains("supera el saldo de cupo disponible"));
    }

    @Test
    @DisplayName("validateDeliveryDateForPurchaseOrder: allows past dates when config key is absent (default true)")
    void validateDeliveryDate_defaultConfig_allowsPastDate() {
        ReflectionTestUtils.setField(stockOrderService, "clock",
                Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneId.of("America/Guayaquil")));
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setConfiguration(Collections.emptyMap());

        StockOrder entity = new StockOrder();
        entity.setCompany(company);
        entity.setProductionDate(LocalDate.of(2026, 12, 9));

        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", entity, true, null)
        );
    }

    @Test
    @DisplayName("validateDeliveryDateForPurchaseOrder: rejects yesterday and tomorrow on new delivery when allowPastDeliveryDates=false")
    void validateDeliveryDate_locked_rejectsPastAndFutureOnNew() {
        ReflectionTestUtils.setField(stockOrderService, "clock",
                Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneId.of("America/Guayaquil")));
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setConfiguration(Map.of("allowPastDeliveryDates", false));

        StockOrder yesterday = new StockOrder();
        yesterday.setCompany(company);
        yesterday.setProductionDate(LocalDate.of(2026, 12, 9));
        Throwable t1 = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", yesterday, true, null)
        );
        assertTrue((t1.getCause() != null ? t1.getCause() : t1) instanceof ApiException);

        StockOrder tomorrow = new StockOrder();
        tomorrow.setCompany(company);
        tomorrow.setProductionDate(LocalDate.of(2026, 12, 11));
        Throwable t2 = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", tomorrow, true, null)
        );
        assertTrue((t2.getCause() != null ? t2.getCause() : t2) instanceof ApiException);
    }

    @Test
    @DisplayName("validateDeliveryDateForPurchaseOrder: allows today, allows unchanged past date on edit, rejects changing date to past on edit")
    void validateDeliveryDate_locked_allowsTodayAndUnchangedEdit_rejectsChangedEdit() {
        ReflectionTestUtils.setField(stockOrderService, "clock",
                Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneId.of("America/Guayaquil")));
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setConfiguration(Map.of("allowPastDeliveryDates", false));

        StockOrder todayOrder = new StockOrder();
        todayOrder.setCompany(company);
        todayOrder.setProductionDate(LocalDate.of(2026, 12, 10));
        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", todayOrder, true, null)
        );

        // Editing an existing past order without changing its date -> passes
        StockOrder unchangedPast = new StockOrder();
        unchangedPast.setCompany(company);
        unchangedPast.setProductionDate(LocalDate.of(2026, 12, 1));
        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", unchangedPast, false, LocalDate.of(2026, 12, 1))
        );

        // Editing an existing order and changing date to yesterday -> rejects
        StockOrder changedToYesterday = new StockOrder();
        changedToYesterday.setCompany(company);
        changedToYesterday.setProductionDate(LocalDate.of(2026, 12, 9));
        Throwable t = assertThrows(Throwable.class, () ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", changedToYesterday, false, LocalDate.of(2026, 12, 1))
        );
        assertTrue((t.getCause() != null ? t.getCause() : t) instanceof ApiException);
    }

    @Test
    @DisplayName("validateDeliveryDateForPurchaseOrder: uses America/Guayaquil timezone (23:30 local = 04:30Z next day)")
    void validateDeliveryDate_locked_respectsGuayaquilTimezone() {
        // 2026-12-11T04:30:00Z is 2026-12-10 23:30 in America/Guayaquil (UTC-5)
        ReflectionTestUtils.setField(stockOrderService, "clock",
                Clock.fixed(Instant.parse("2026-12-11T04:30:00Z"), ZoneId.of("America/Guayaquil")));
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        company.setConfiguration(Map.of("allowPastDeliveryDates", false));

        StockOrder order = new StockOrder();
        order.setCompany(company);
        order.setProductionDate(LocalDate.of(2026, 12, 10));

        assertDoesNotThrow(() ->
                ReflectionTestUtils.invokeMethod(stockOrderService, "validateDeliveryDateForPurchaseOrder", order, true, null)
        );
    }

    @Test
    @DisplayName("getPublicDeliveryReceipt: throws INVALID_REQUEST when ID is null")
    void getPublicDeliveryReceipt_nullId_throwsException() {
        ApiException ex = assertThrows(ApiException.class, () ->
                stockOrderService.getPublicDeliveryReceipt(null, null)
        );
        assertEquals("ID de orden de entrega requerido", ex.getMessage());
    }

    @Test
    @DisplayName("getPublicDeliveryReceipt: throws NOT_FOUND when order does not exist")
    void getPublicDeliveryReceipt_notFound_throwsException() {
        when(entityManager.find(eq(StockOrder.class), eq(999L))).thenReturn(null);

        ApiException ex = assertThrows(ApiException.class, () ->
                stockOrderService.getPublicDeliveryReceipt(999L, null)
        );
        assertEquals("Comprobante de entrega no encontrado", ex.getMessage());
    }

    @Test
    @DisplayName("getPublicDeliveryReceipt: throws UNAUTHORIZED when public delivery receipt is disabled")
    void getPublicDeliveryReceipt_disabledConfig_throwsUnauthorized() {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setConfiguration(Map.of("enablePublicDeliveryReceipt", false));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 3242L);
        stockOrder.setCompany(company);

        when(entityManager.find(eq(StockOrder.class), eq(3242L))).thenReturn(stockOrder);

        ApiException ex = assertThrows(ApiException.class, () ->
                stockOrderService.getPublicDeliveryReceipt(3242L, null)
        );
        assertTrue(ex.getMessage().contains("no está habilitada"));
    }

    @Test
    @DisplayName("getPublicDeliveryReceipt: returns public stock order when enabled on company")
    void getPublicDeliveryReceipt_enabled_returnsOrder() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setName("Fortaleza del Valle");
        company.setConfiguration(Map.of(
                "enableDeliveryReceipt", true,
                "enablePublicDeliveryReceipt", true
        ));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 3242L);
        stockOrder.setCompany(company);
        stockOrder.setDeliveryReceipt("0042");
        stockOrder.setTotalQuantity(new BigDecimal("230.00"));
        stockOrder.setStatus(StockOrderStatus.ACTIVE);

        when(entityManager.find(eq(StockOrder.class), eq(3242L))).thenReturn(stockOrder);

        ApiStockOrder result = stockOrderService.getPublicDeliveryReceipt(3242L, null);

        assertNotNull(result);
        assertEquals(3242L, result.getId());
        assertEquals("0042", result.getDeliveryReceipt());
        assertEquals(StockOrderStatus.ACTIVE, result.getStatus());
    }

    @Test
    @DisplayName("getPublicDeliveryReceipt: returns only the fields shown by the public view")
    void getPublicDeliveryReceipt_enabled_hidesInternalData() throws Exception {
        com.abelium.inatrace.db.entities.company.Company company = new com.abelium.inatrace.db.entities.company.Company();
        ReflectionTestUtils.setField(company, "id", 5L);
        company.setName("Fortaleza del Valle");
        company.setEmail("interno@empresa.com");
        company.setConfiguration(Map.of(
                "enableDeliveryReceipt", true,
                "enablePublicDeliveryReceipt", true,
                "enableQuotaBalance", true,
                "weekColorCodes", true
        ));

        StockOrder stockOrder = new StockOrder();
        ReflectionTestUtils.setField(stockOrder, "id", 3243L);
        stockOrder.setCompany(company);
        stockOrder.setDeliveryReceipt("0043");
        stockOrder.setTotalQuantity(new BigDecimal("100.00"));
        stockOrder.setStatus(StockOrderStatus.ACTIVE);

        when(entityManager.find(eq(StockOrder.class), eq(3243L))).thenReturn(stockOrder);

        ApiStockOrder result = stockOrderService.getPublicDeliveryReceipt(3243L, null);

        assertEquals("0043", result.getDeliveryReceipt());
        assertNotNull(result.getCompany());
        assertEquals("Fortaleza del Valle", result.getCompany().getName());
        assertNull(result.getCompany().getEmail(), "company email must not be public");
        assertEquals(Map.of("weekColorCodes", true), result.getCompany().getConfiguration(),
                "only the week color flag may be exposed from the company configuration");
        assertNull(result.getPayments());
        assertNull(result.getCreatedBy());
        assertNull(result.getUpdatedBy());
        assertNull(result.getCreatorId());
    }

    // -------------------------------------------------------------------------
    // EUDR TRACES-NT GeoJSON Export & Automatic QR Code Tag Generation Tests
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("generateStockOrderQRCodeTag: auto-generates UUID v4 and sets FinalProduct on FINAL_PROCESSING")
    void generateStockOrderQRCodeTag_finalProcessing_generatesUuidAndSetsFinalProduct() {
        com.abelium.inatrace.db.entities.product.FinalProduct finalProduct = new com.abelium.inatrace.db.entities.product.FinalProduct();
        ReflectionTestUtils.setField(finalProduct, "id", 10L);
        finalProduct.setName("Cacao Seco Exportación 69kg");

        com.abelium.inatrace.db.entities.processingaction.ProcessingAction action = new com.abelium.inatrace.db.entities.processingaction.ProcessingAction();
        action.setType(com.abelium.inatrace.types.ProcessingActionType.FINAL_PROCESSING);
        action.setOutputFinalProduct(finalProduct);

        ProcessingOrder processingOrder = new ProcessingOrder();
        processingOrder.setProcessingAction(action);

        StockOrder entity = new StockOrder();
        entity.setFinalProduct(finalProduct);

        ReflectionTestUtils.invokeMethod(stockOrderService, "generateStockOrderQRCodeTag", entity, processingOrder);

        assertNotNull(entity.getQrCodeTag(), "FINAL_PROCESSING lot must receive an automatic qrCodeTag");
        assertDoesNotThrow(() -> UUID.fromString(entity.getQrCodeTag()), "qrCodeTag must be a valid UUID v4");
        assertNotNull(entity.getQrCodeTagFinalProduct(), "qrCodeTagFinalProduct must be populated to prevent UI null errors");
        assertEquals(10L, entity.getQrCodeTagFinalProduct().getId());
    }

    @Test
    @DisplayName("generateStockOrderQRCodeTag: does not generate qrCodeTag on intermediate PROCESSING semi-product orders")
    void generateStockOrderQRCodeTag_intermediateProcessing_leavesNull() {
        com.abelium.inatrace.db.entities.processingaction.ProcessingAction action = new com.abelium.inatrace.db.entities.processingaction.ProcessingAction();
        action.setType(com.abelium.inatrace.types.ProcessingActionType.PROCESSING);

        ProcessingOrder processingOrder = new ProcessingOrder();
        processingOrder.setProcessingAction(action);

        StockOrder entity = new StockOrder();

        ReflectionTestUtils.invokeMethod(stockOrderService, "generateStockOrderQRCodeTag", entity, processingOrder);

        assertNull(entity.getQrCodeTag(), "Intermediate semi-product orders must not receive an isolated qrCodeTag");
        assertNull(entity.getQrCodeTagFinalProduct());
    }

    @Test
    @DisplayName("createGeoJsonFromDeliveries: filters plots by parcelLot and outputs EUDR TRACES-NT compliant individual Features")
    @SuppressWarnings("unchecked")
    void createGeoJsonFromDeliveries_filtersByParcelLotAndEmitsTracesCompliantFeatures() throws Exception {
        com.abelium.inatrace.db.entities.common.UserCustomer farmer1 = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer1, "id", 101L);

        // Plot 1A: Polygon plot matching parcelLot "Finca San Antonio" (clockwise input to verify counter-clockwise reversal & closing)
        com.abelium.inatrace.db.entities.common.Plot plot1A = new com.abelium.inatrace.db.entities.common.Plot();
        ReflectionTestUtils.setField(plot1A, "id", 501L);
        plot1A.setPlotName("Finca San Antonio");
        plot1A.setSize(5.5);
        plot1A.setGeoId("EC-AGSTACK-501");
        plot1A.setFarmer(farmer1);

        com.abelium.inatrace.db.entities.common.PlotCoordinate c1 = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        c1.setLongitude(-80.175100);
        c1.setLatitude(-0.845100);
        com.abelium.inatrace.db.entities.common.PlotCoordinate c2 = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        c2.setLongitude(-80.175100);
        c2.setLatitude(-0.844100);
        com.abelium.inatrace.db.entities.common.PlotCoordinate c3 = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        c3.setLongitude(-80.174100);
        c3.setLatitude(-0.844100);
        com.abelium.inatrace.db.entities.common.PlotCoordinate c4 = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        c4.setLongitude(-80.174100);
        c4.setLatitude(-0.845100);
        plot1A.setCoordinates(new ArrayList<>(List.of(c1, c2, c3, c4)));

        // Plot 1B: Another plot owned by farmer1 ("Finca El Carmen") that did NOT contribute to this lot
        com.abelium.inatrace.db.entities.common.Plot plot1B = new com.abelium.inatrace.db.entities.common.Plot();
        ReflectionTestUtils.setField(plot1B, "id", 502L);
        plot1B.setPlotName("Finca El Carmen");
        plot1B.setSize(2.0);
        plot1B.setFarmer(farmer1);
        com.abelium.inatrace.db.entities.common.PlotCoordinate cOther = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        cOther.setLongitude(-80.200000);
        cOther.setLatitude(-0.900000);
        plot1B.setCoordinates(new ArrayList<>(List.of(cOther)));

        // Farmer 2: Point plot <= 4 ha
        com.abelium.inatrace.db.entities.common.UserCustomer farmer2 = new com.abelium.inatrace.db.entities.common.UserCustomer();
        ReflectionTestUtils.setField(farmer2, "id", 102L);
        com.abelium.inatrace.db.entities.common.Plot plot2 = new com.abelium.inatrace.db.entities.common.Plot();
        ReflectionTestUtils.setField(plot2, "id", 503L);
        plot2.setPlotName("Parcela La Esperanza");
        plot2.setSize(1.8);
        plot2.setGeoId("EC-AGSTACK-503");
        plot2.setFarmer(farmer2);
        com.abelium.inatrace.db.entities.common.PlotCoordinate cPoint = new com.abelium.inatrace.db.entities.common.PlotCoordinate();
        cPoint.setLongitude(-80.162345);
        cPoint.setLatitude(-0.851234);
        plot2.setCoordinates(new ArrayList<>(List.of(cPoint)));

        TypedQuery<com.abelium.inatrace.db.entities.common.Plot> plotQuery = mock(TypedQuery.class);
        when(plotQuery.setParameter(eq("customerIds"), any())).thenReturn(plotQuery);
        when(plotQuery.getResultList()).thenReturn(List.of(plot1A, plot1B, plot2));
        when(entityManager.createQuery(
                contains("SELECT DISTINCT p FROM Plot p"),
                eq(com.abelium.inatrace.db.entities.common.Plot.class)))
                .thenReturn(plotQuery);

        // Purchase orders in timeline: Farmer 1 delivered from "Finca San Antonio", Farmer 2 delivered from "Parcela La Esperanza"
        com.abelium.inatrace.components.company.api.ApiUserCustomer apiFarmer1 = new com.abelium.inatrace.components.company.api.ApiUserCustomer();
        apiFarmer1.setId(101L);
        ApiStockOrder po1 = new ApiStockOrder();
        po1.setProducerUserCustomer(apiFarmer1);
        po1.setParcelLot("Finca San Antonio");

        com.abelium.inatrace.components.company.api.ApiUserCustomer apiFarmer2 = new com.abelium.inatrace.components.company.api.ApiUserCustomer();
        apiFarmer2.setId(102L);
        ApiStockOrder po2 = new ApiStockOrder();
        po2.setProducerUserCustomer(apiFarmer2);
        po2.setParcelLot("Parcela La Esperanza");

        ApiStockOrderHistoryTimelineItem item = new ApiStockOrderHistoryTimelineItem();
        item.setPurchaseOrders(List.of(po1, po2));

        byte[] geoJsonBytes = stockOrderService.createGeoJsonFromDeliveries(List.of(item));
        assertNotNull(geoJsonBytes);
        assertTrue(geoJsonBytes.length > 0);

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(geoJsonBytes);
        assertEquals("FeatureCollection", root.get("type").asText());

        com.fasterxml.jackson.databind.JsonNode features = root.get("features");
        assertNotNull(features);
        // Must contain exactly 2 Features (plot1A and plot2); plot1B ("Finca El Carmen") must be excluded!
        assertEquals(2, features.size(), "Only plots matching parcelLot must be exported");

        com.fasterxml.jackson.databind.JsonNode f1 = features.get(0);
        assertEquals("Feature", f1.get("type").asText());
        assertEquals("Polygon", f1.get("geometry").get("type").asText());
        com.fasterxml.jackson.databind.JsonNode ring = f1.get("geometry").get("coordinates").get(0);
        assertEquals(5, ring.size(), "Polygon ring must be closed (first vertex repeated as last)");
        assertEquals(ring.get(0), ring.get(ring.size() - 1));
        assertEquals("EC", f1.get("properties").get("ProducerCountry").asText());
        assertEquals("Finca San Antonio", f1.get("properties").get("ProductionPlace").asText());
        assertEquals(5.5, f1.get("properties").get("Area").asDouble(), 0.001);
        assertEquals("EC-AGSTACK-501", f1.get("properties").get("geoID").asText());

        com.fasterxml.jackson.databind.JsonNode f2 = features.get(1);
        assertEquals("Feature", f2.get("type").asText());
        assertEquals("Point", f2.get("geometry").get("type").asText());
        assertEquals("EC", f2.get("properties").get("ProducerCountry").asText());
        assertEquals("Parcela La Esperanza", f2.get("properties").get("ProductionPlace").asText());
        assertEquals(1.8, f2.get("properties").get("Area").asDouble(), 0.001);
    }

    // -------------------------------------------------------------------------
    // Comprobante publico: que NO debe salir sin autenticacion
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("El comprobante publico no expone el precio unitario ni el importe pagado al socio")
    void restrictToPublicReceiptFields_removesPurchasePricing() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setPricePerUnit(new BigDecimal("1.25"));
        api.setCost(new BigDecimal("1375.00"));
        api.setPricePerUnitForEndCustomer(new BigDecimal("3.90"));

        restrictToPublicReceiptFieldsMethod.invoke(stockOrderService, api);

        assertNull(api.getPricePerUnit(),
                "pricePerUnit revela el precio de compra pagado al socio y no debe viajar en la vista publica");
        assertNull(api.getCost(),
                "cost revela el importe total de la entrega y no debe viajar en la vista publica");
        assertNull(api.getPricePerUnitForEndCustomer(),
                "pricePerUnitForEndCustomer ya se filtraba y debe seguir filtrandose");
    }

    @Test
    @DisplayName("El comprobante publico conserva los pesos y los identificadores del ticket")
    void restrictToPublicReceiptFields_keepsReceiptEssentials() throws Exception {
        ApiStockOrder api = new ApiStockOrder();
        api.setTotalGrossQuantity(new BigDecimal("1250.00"));
        api.setTotalQuantity(new BigDecimal("1100.00"));
        api.setNetQuantity(new BigDecimal("1100.00"));
        api.setIdentifier("ECE-001042");
        api.setParcelLot("Parcela San Antonio");

        restrictToPublicReceiptFieldsMethod.invoke(stockOrderService, api);

        assertEquals(new BigDecimal("1250.00"), api.getTotalGrossQuantity());
        assertEquals(new BigDecimal("1100.00"), api.getTotalQuantity());
        assertEquals(new BigDecimal("1100.00"), api.getNetQuantity());
        assertEquals("ECE-001042", api.getIdentifier());
        assertEquals("Parcela San Antonio", api.getParcelLot());
    }

    @Test
    @DisplayName("El comprobante publico reduce al agricultor a nombre y apellido, sin datos de contacto ni bancarios")
    void restrictToPublicReceiptFields_reducesFarmerToName() throws Exception {
        com.abelium.inatrace.components.company.api.ApiUserCustomer farmer =
                new com.abelium.inatrace.components.company.api.ApiUserCustomer();
        farmer.setName("Maria Elena");
        farmer.setSurname("Zambrano Vera");
        farmer.setPhone("+593 99 123 4567");
        farmer.setEmail("melena.zambrano@correo.test");

        ApiStockOrder api = new ApiStockOrder();
        api.setProducerUserCustomer(farmer);

        restrictToPublicReceiptFieldsMethod.invoke(stockOrderService, api);

        assertNotNull(api.getProducerUserCustomer());
        assertEquals("Maria Elena", api.getProducerUserCustomer().getName());
        assertEquals("Zambrano Vera", api.getProducerUserCustomer().getSurname());
        assertNull(api.getProducerUserCustomer().getPhone());
        assertNull(api.getProducerUserCustomer().getEmail());
    }
}
