package com.abelium.inatrace.components.stockorder;

import com.abelium.inatrace.db.entities.codebook.CertificationType;
import com.abelium.inatrace.db.entities.codebook.CertificationTypeTranslation;
import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.ApiPaginatedList;
import com.abelium.inatrace.api.ApiPaginatedRequest;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.codebook.measure_unit_type.MeasureUnitTypeMapper;
import com.abelium.inatrace.components.codebook.processing_evidence_type.ProcessingEvidenceTypeService;
import com.abelium.inatrace.components.codebook.processingevidencefield.ProcessingEvidenceFieldService;
import com.abelium.inatrace.components.codebook.semiproduct.SemiProductService;
import com.abelium.inatrace.components.common.BaseService;
import com.abelium.inatrace.components.common.api.ApiActivityProof;
import com.abelium.inatrace.components.common.api.ApiCertification;
import com.abelium.inatrace.components.company.CompanyApiTools;
import com.abelium.inatrace.components.company.CompanyQueries;
import com.abelium.inatrace.components.currencies.CurrencyService;
import com.abelium.inatrace.components.facility.FacilityService;
import com.abelium.inatrace.components.facility.api.ApiFacility;
import com.abelium.inatrace.components.payment.api.ApiPayment;
import com.abelium.inatrace.components.processingorder.api.ApiProcessingOrder;
import com.abelium.inatrace.components.processingorder.mappers.ProcessingOrderMapper;
import com.abelium.inatrace.components.product.FinalProductService;
import com.abelium.inatrace.components.stockorder.api.*;
import com.abelium.inatrace.components.stockorder.mappers.StockOrderEvidenceTypeValueMapper;
import com.abelium.inatrace.components.stockorder.mappers.StockOrderMapper;
import com.abelium.inatrace.components.transaction.api.ApiTransaction;
import com.abelium.inatrace.components.transaction.mappers.TransactionMapper;
import com.abelium.inatrace.db.entities.common.*;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.company.CompanyCertification;
import com.abelium.inatrace.db.entities.company.CompanyCustomer;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.payment.Payment;
import com.abelium.inatrace.db.entities.payment.PaymentPurposeType;
import com.abelium.inatrace.db.entities.processingaction.ProcessingAction;
import com.abelium.inatrace.db.entities.processingorder.ProcessingOrder;
import com.abelium.inatrace.db.entities.product.ProductCompany;
import com.abelium.inatrace.db.entities.productorder.ProductOrder;
import com.abelium.inatrace.db.entities.stockorder.*;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.db.entities.stockorder.enums.PreferredWayOfPayment;
import com.abelium.inatrace.db.entities.stockorder.enums.TransactionStatus;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import com.abelium.inatrace.tools.PaginationTools;
import com.abelium.inatrace.tools.Queries;
import com.abelium.inatrace.tools.DeliveryReceiptTools;
import com.abelium.inatrace.tools.PlotGeometryTools;
import com.abelium.inatrace.tools.QueryTools;
import com.abelium.inatrace.tools.TranslateTools;
import com.abelium.inatrace.tools.WeekNumberTools;
import com.abelium.inatrace.types.Language;
import com.abelium.inatrace.types.ProcessingActionType;
import com.abelium.inatrace.types.ProductCompanyType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.torpedoquery.jakarta.jpa.OnGoingLogicalCondition;
import org.torpedoquery.jakarta.jpa.Torpedo;
import org.torpedoquery.jakarta.jpa.TorpedoFunction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Lazy
@Service
public class StockOrderService extends BaseService {

    private static final String CUPPING_SCORE_FIELD_NAME = "CUPPING_SCORE";
    private static final String CUPPING_FLAVOUR_FIELD_NAME = "CUPPING_FLAVOUR";
    private static final String ROASTING_PROFILE_FIELD_NAME = "ROASTING_PROFILE";

    private final FacilityService facilityService;

    private final ProcessingEvidenceFieldService procEvidenceFieldService;

    private final ProcessingEvidenceTypeService procEvidenceTypeService;

    private final SemiProductService semiProductService;

    private final FinalProductService finalProductService;

    private final CurrencyService currencyService;

    private final CompanyQueries companyQueries;

    private final MessageSource messageSource;

    private Clock clock = Clock.system(ZoneId.of("America/Guayaquil"));

    @Autowired
    public StockOrderService(FacilityService facilityService,
                             ProcessingEvidenceFieldService procEvidenceFieldService,
                             ProcessingEvidenceTypeService procEvidenceTypeService,
                             SemiProductService semiProductService,
                             FinalProductService finalProductService,
                             CurrencyService currencyService,
                             CompanyQueries companyQueries,
                             MessageSource messageSource) {
        this.facilityService = facilityService;
        this.procEvidenceFieldService = procEvidenceFieldService;
        this.procEvidenceTypeService = procEvidenceTypeService;
        this.semiProductService = semiProductService;
        this.finalProductService = finalProductService;
        this.currencyService = currencyService;
        this.companyQueries = companyQueries;
        this.messageSource = messageSource;
    }

    public ApiStockOrder getStockOrder(long id, CustomUserDetails user, Language language, Boolean withProcessingOrder) throws ApiException {

        StockOrder stockOrder = fetchEntity(id, StockOrder.class);

        // Check that the request user is form a company which is connected to the company that owns the quote order (or is a user of that company)
        PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(stockOrder.getCompany().getId()), user);

        return StockOrderMapper.toApiStockOrder(stockOrder, user.getUserId(), language, withProcessingOrder);
    }

    public ApiProcessingOrder getStockOrderProcessingOrder(long id, CustomUserDetails user, Language language) throws ApiException {

        StockOrder stockOrder = fetchEntity(id, StockOrder.class);

        // Check that the request user is form a company which is connected to the company that owns the quote order (or is a user of that company)
        PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(stockOrder.getCompany().getId()), user);

        // If Stock order has no Processing order set, exit with exception
        if (stockOrder.getProcessingOrder() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "The Stock order with ID: " + id + " doesn't have Processing order.");
        }

        return ProcessingOrderMapper.toApiProcessingOrder(stockOrder.getProcessingOrder(), language);
    }

    public ApiPaginatedList<ApiStockOrder> getAvailableStockOrderListForFacility(ApiPaginatedRequest request,
                                                                                 StockOrderQueryRequest queryRequest,
                                                                                 CustomUserDetails user,
                                                                                 Language language) throws ApiException {

        if (queryRequest.facilityId == null) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Facility ID should be provided!");
        }

        // Get the owner company of the facility
        // Using this, we can get the company products and check if the user is enrolled in any of the connected companies
        Facility facility = facilityService.fetchFacility(queryRequest.facilityId);
        PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(facility.getCompany().getId()), user);

        return PaginationTools.createPaginatedResponse(em, request,
                () -> stockOrderQueryObject(
                        request,
                        queryRequest
                ), stockOrder -> StockOrderMapper.toApiStockOrder(stockOrder, user.getUserId(), language));
    }

    public ApiPaginatedList<ApiStockOrder> getStockOrderListForCompany(ApiPaginatedRequest request,
                                                             StockOrderQueryRequest queryRequest,
                                                             CustomUserDetails user,
                                                             Language language) throws ApiException {

        if (queryRequest.companyId == null && queryRequest.quoteCompanyId == null && queryRequest.facilityId == null) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Company ID or Facility ID should be provided!");
        }

        // If company or quote company ID is provided, validate that the request user is enrolled in this company
        if (queryRequest.companyId != null) {
            Company company = companyQueries.fetchCompany(queryRequest.companyId);
            PermissionsUtil.checkUserIfCompanyEnrolled(company.getUsers().stream().toList(), user);
        } else if (queryRequest.quoteCompanyId != null) {
            Company company = companyQueries.fetchCompany(queryRequest.quoteCompanyId);
            PermissionsUtil.checkUserIfCompanyEnrolled(company.getUsers().stream().toList(), user);
        } else {

            // If company ID is not provided, fetch the facility's company and validate user company enrollment
            Facility facility = facilityService.fetchFacility(queryRequest.facilityId);
            PermissionsUtil.checkUserIfCompanyEnrolled(facility.getCompany().getUsers().stream().toList(), user);
        }

        return PaginationTools.createPaginatedResponse(em, request,
                () -> stockOrderQueryObject(
                        request,
                        queryRequest
                ), stockOrder -> StockOrderMapper.toApiStockOrder(stockOrder, user.getUserId(), language));
    }

    private StockOrder stockOrderQueryObject(ApiPaginatedRequest request,
                                             StockOrderQueryRequest queryRequest) {

        StockOrder stockOrderProxy = Torpedo.from(StockOrder.class);
        OnGoingLogicalCondition condition = Torpedo.condition();

        if (queryRequest.companyId != null) {
            condition = condition.and(stockOrderProxy.getCompany().getId()).eq(queryRequest.companyId);
        }

        if (queryRequest.facilityId != null) {
            condition = condition.and(stockOrderProxy.getFacility().getId()).eq(queryRequest.facilityId);
        }

        // User for fetching quote orders (filter by Quote company)
        if (queryRequest.quoteCompanyId != null) {
            condition = condition.and(stockOrderProxy.getQuoteCompany().getId()).eq(queryRequest.quoteCompanyId);
        }

        // Used for fetching quote orders
        if (queryRequest.quoteFacilityId != null) {
            condition = condition.and(stockOrderProxy.getQuoteFacility().getId()).eq(queryRequest.quoteFacilityId);
        }

        // Used for fetching quote orders (filter by Quote facility)
        if (queryRequest.companyCustomerId != null) {
            condition = condition.and(stockOrderProxy.getConsumerCompanyCustomer()).isNotNull();
            condition = condition.and(stockOrderProxy.getConsumerCompanyCustomer().getId()).eq(queryRequest.companyCustomerId);
        }

        // Query parameter filters
        if (queryRequest.farmerId != null) {
            condition = condition.and(stockOrderProxy.getProducerUserCustomer()).isNotNull();
            condition = condition.and(stockOrderProxy.getProducerUserCustomer().getId()).eq(queryRequest.farmerId);
        }

        // Filer by collector (used in purchase orders)
        if (queryRequest.representativeOfProducerUserCustomerId != null) {
            condition = condition.and(stockOrderProxy.getRepresentativeOfProducerUserCustomer()).isNotNull();
            condition = condition.and(stockOrderProxy.getRepresentativeOfProducerUserCustomer().getId())
                    .eq(queryRequest.representativeOfProducerUserCustomerId);
        }

        // Used for filtering stock orders by semi-product
        if (queryRequest.semiProductId != null) {
            condition = condition.and(stockOrderProxy.getSemiProduct()).isNotNull();
            condition = condition.and(stockOrderProxy.getSemiProduct().getId()).eq(queryRequest.semiProductId);
        }

        // Used for filtering stock orders by final product
        if (queryRequest.finalProductId != null) {
            condition = condition.and(stockOrderProxy.getFinalProduct()).isNotNull();
            condition = condition.and(stockOrderProxy.getFinalProduct().getId()).eq(queryRequest.finalProductId);
        }

        if (queryRequest.isOpenBalanceOnly != null && queryRequest.isOpenBalanceOnly) {
            condition = condition.and(stockOrderProxy.getBalance()).isNotNull();
            condition = condition.and(stockOrderProxy.getBalance()).gt(BigDecimal.ZERO);
        }

        if (queryRequest.isPurchaseOrderOnly != null && queryRequest.isPurchaseOrderOnly) {
            condition = condition.and(stockOrderProxy.getOrderType()).eq(OrderType.PURCHASE_ORDER);
        }

        if (queryRequest.isWomenShare != null) {
            condition = condition.and(stockOrderProxy.getWomenShare()).eq(queryRequest.isWomenShare);
        }

        if (queryRequest.organicOnly != null) {
            condition = condition.and(stockOrderProxy.getOrganic()).eq(queryRequest.organicOnly);
        }

        if (queryRequest.status != null) {
            if (queryRequest.status == StockOrderStatus.ACTIVE) {
                condition = condition.and(Torpedo.condition(stockOrderProxy.getStatus()).eq(StockOrderStatus.ACTIVE)
                        .or(Torpedo.condition(stockOrderProxy.getStatus()).isNull()));
            } else {
                condition = condition.and(stockOrderProxy.getStatus()).eq(queryRequest.status);
            }
        } else if (!Boolean.TRUE.equals(queryRequest.includeCanceled)) {
            condition = condition.and(Torpedo.condition(stockOrderProxy.getStatus()).eq(StockOrderStatus.ACTIVE)
                    .or(Torpedo.condition(stockOrderProxy.getStatus()).isNull()));
        }

        // If LOT name is provided filter by LOT prefix or LOT name
        if (StringUtils.isNotBlank(queryRequest.internalLotName)) {
            String lotQuery = queryRequest.internalLotName.toLowerCase();
            OnGoingLogicalCondition likeInternalLotName = Torpedo.condition(TorpedoFunction.lower(stockOrderProxy.getInternalLotNumber())).like().any(lotQuery);
            OnGoingLogicalCondition likeLotPrefix = Torpedo.condition(TorpedoFunction.lower(stockOrderProxy.getLotPrefix())).like().any(lotQuery);
            condition = condition.and(Torpedo.condition(likeInternalLotName.or(likeLotPrefix)));
        }

        if (queryRequest.wayOfPayment != null) {
            condition = condition.and(stockOrderProxy.getPreferredWayOfPayment()).eq(queryRequest.wayOfPayment);
        }

        if (queryRequest.orderType != null) {
            condition = condition.and(stockOrderProxy.getOrderType()).eq(queryRequest.orderType);
        }

        if (queryRequest.productionDateStart != null) {
            condition = condition.and(stockOrderProxy.getProductionDate()).gte(queryRequest.productionDateStart);
        }

        if (queryRequest.productionDateEnd != null) {
            condition = condition.and(stockOrderProxy.getProductionDate()).lte(queryRequest.productionDateEnd);
        }

        // Search by farmers name (query)
        if (queryRequest.producerUserCustomerName != null) {
            condition = condition.and(stockOrderProxy.getProducerUserCustomer()).isNotNull();
            String farmerQuery = queryRequest.producerUserCustomerName.toLowerCase();
            OnGoingLogicalCondition likeName = Torpedo.condition(TorpedoFunction.lower(stockOrderProxy.getProducerUserCustomer().getName())).like().any(farmerQuery);
            OnGoingLogicalCondition likeSurname = Torpedo.condition(TorpedoFunction.lower(stockOrderProxy.getProducerUserCustomer().getSurname())).like().any(farmerQuery);
            condition = condition.and(Torpedo.condition(likeName.or(likeSurname)));
        }

        // Get only stock orders that have available quantity
        if (BooleanUtils.isTrue(queryRequest.isAvailable)) {
            condition = condition.and(stockOrderProxy.getAvailableQuantity()).gt(BigDecimal.ZERO);
        }

        // Used for fetching open quote orders
        if (BooleanUtils.isTrue(queryRequest.isOpenOnly)) {
            condition = condition.and(stockOrderProxy.getIsOpenOrder()).eq(true);
        }

        Torpedo.where(condition);

        // Order by
        switch (request.sortBy) {
            case "date":
                QueryTools.orderBy(request.sort, stockOrderProxy.getProductionDate());
                break;
            case "deliveryTime":
                QueryTools.orderBy(request.sort, stockOrderProxy.getDeliveryTime());
                break;
            case "updateTimestamp":
                QueryTools.orderBy(request.sort, stockOrderProxy.getUpdateTimestamp());
                break;
            default:
                QueryTools.orderBy(request.sort, stockOrderProxy.getId());
        }

        return stockOrderProxy;
    }

    /**
     * Return the public data for the stock order(s) with the provided QR code tag. Multiple stock orders can contain the provided QR code tag.
     * @param qrTag The QR code tag for which public data is returned.
     *
     * @param language The user selected language.
     * @return The public data to be used by the public B2C page.
     */
    public ApiQRTagPublic getQRTagPublicData(String qrTag, Boolean withHistory, Language language) throws ApiException {

        ApiQRTagPublic apiQRTagPublic = new ApiQRTagPublic();

        // Get the top level Stock order for the provided QR tag (the Stock order that is
        // not used as an input transaction in other Processing orders)
        StockOrder topLevelStockOrder = em.createNamedQuery("StockOrder.getTopLevelStockOrdersForQrTag", StockOrder.class)
                .setParameter("qrTag", qrTag)
                .getResultList()
                .stream()
                .findFirst()
                .orElse(null);

        // Fallback: if the lot was partially or fully consumed in a consolidated multi-lot shipment
        // that received its own container-level QR tag, still resolve the sack's QR tag to its latest StockOrder
        if (topLevelStockOrder == null) {
            topLevelStockOrder = em.createQuery(
                    "SELECT so FROM StockOrder so WHERE so.qrCodeTag = :qrTag ORDER BY so.id DESC",
                    StockOrder.class)
                    .setParameter("qrTag", qrTag)
                    .setMaxResults(1)
                    .getResultList()
                    .stream()
                    .findFirst()
                    .orElse(null);
        }

        if (topLevelStockOrder != null) {

            // Get and set the orderId
            String orderId;
            if (topLevelStockOrder.getProductOrder() != null) {
                orderId = topLevelStockOrder.getProductOrder().getOrderId();
            } else {
                orderId = topLevelStockOrder.getOrderId();
            }

            apiQRTagPublic.setOrderId(orderId);
            apiQRTagPublic.setQrTag(topLevelStockOrder.getQrCodeTag());

            // Set the aggregated history (if requested from the API call)
            if (BooleanUtils.isTrue(withHistory)) {

                ApiHistoryTimeline historyTimeline = new ApiHistoryTimeline();
                apiQRTagPublic.setHistoryTimeline(historyTimeline);

                // Set holding company IDs that are participating in this Stock order chain
                Set<Long> participatingCompaniesIds = new HashSet<>();

                // Get the history for the selected Stock order
                ApiStockOrderHistory stockOrderHistory = getStockOrderAggregatedHistoryList(topLevelStockOrder.getId(), language, null, false);

                // Map the Stock order history timeline to the public QR code tag data
                historyTimeline.setItems(stockOrderHistory.getTimelineItems()
                        .stream()
                        .map(processing -> {

                            ApiHistoryTimelineItem historyTimelineItem = new ApiHistoryTimelineItem();

                            if (processing.getProcessingOrder() != null) {

                                ApiFacility apiFacility = processing.getProcessingOrder().getTargetStockOrders()
                                        .stream().findAny().map(ApiStockOrder::getFacility).orElse(null);

                                // Add the facility company ID in the participating companies IDs for this Sto order chain
                                if (apiFacility != null) {
                                    participatingCompaniesIds.add(apiFacility.getCompany().getId());
                                }

                                // If processing item has no public timeline label defined, skip that processing
                                if (StringUtils.isNotBlank(processing.getProcessingOrder().getProcessingAction().getPublicTimelineLabel())) {

                                    historyTimelineItem.setType(processing.getProcessingOrder().getProcessingAction().getType().toString());
                                    historyTimelineItem.setName(processing.getProcessingOrder().getProcessingAction().getName());
                                    historyTimelineItem.setDate(processing.getProcessingOrder().getProcessingDate());

                                    // Set the location name (facility name)
                                    if (apiFacility != null) {
                                        historyTimelineItem.setLocation(apiFacility.getName());
                                    }

                                    // Set the location (facility) coordinates
                                    if (apiFacility != null && apiFacility.getFacilityLocation() != null) {
                                        historyTimelineItem.setLatitude(apiFacility.getFacilityLocation().getLatitude());
                                        historyTimelineItem.setLongitude(apiFacility.getFacilityLocation().getLongitude());
                                    }
                                }

                                // If current processing contains data for cupping score, flavour and roasting profile, get this data
                                processing.getProcessingOrder().getTargetStockOrders().stream().findFirst().ifPresent(tStockOrder ->
                                        tStockOrder.getRequiredEvidenceFieldValues().forEach(evidenceField -> {

                                    // Find and set cupping score field
                                    if (StockOrderService.CUPPING_SCORE_FIELD_NAME.equals(evidenceField.getEvidenceFieldName()) &&
                                            StringUtils.isNotBlank(evidenceField.getStringValue()) &&
                                            apiQRTagPublic.getCuppingScore() == null) {

                                        apiQRTagPublic.setCuppingScore(new BigDecimal(evidenceField.getStringValue()));
                                    }

                                    // Find and set cupping flavour field
                                    if (StockOrderService.CUPPING_FLAVOUR_FIELD_NAME.equals(evidenceField.getEvidenceFieldName()) &&
                                            StringUtils.isNotBlank(evidenceField.getStringValue()) &&
                                            apiQRTagPublic.getCuppingFlavour() == null) {

                                        apiQRTagPublic.setCuppingFlavour(evidenceField.getStringValue());
                                    }

                                    // Find and set roasting profile field
                                    if (StockOrderService.ROASTING_PROFILE_FIELD_NAME.equals(evidenceField.getEvidenceFieldName()) &&
                                            StringUtils.isNotBlank(evidenceField.getStringValue()) &&
                                            apiQRTagPublic.getRoastingProfile() == null) {

                                        apiQRTagPublic.setRoastingProfile(evidenceField.getStringValue());
                                    }
                                }));

                            } else {

                                processing.getPurchaseOrders().stream().findFirst().ifPresent(po -> {
                                    historyTimelineItem.setDate(po.getProductionDate());
                                    historyTimelineItem.setLocation(po.getFacility().getName());

                                    apiQRTagPublic.setProducerName(po.getFacility().getCompany().getName());
                                });
                            }

                            return historyTimelineItem;
                        })
                        .filter(historyTimelineItem -> historyTimelineItem.getDate() != null)
                        .collect(Collectors.toList()));

                enumerateRepeatedEventNames(apiQRTagPublic.getHistoryTimeline().getItems());

                // Get list of producers for this product
                List<Company> producers = getProducers(topLevelStockOrder);

                // Get list of payments to producers
                List<ApiPayment> producerPayments = getProducerPayments(stockOrderHistory, producers);

                Map<Long, BigDecimal> stockOrderWeights = new HashMap<>();
                BigDecimal producersPaidUsd = BigDecimal.ZERO;

                for (ApiPayment apiPayment : producerPayments) {

                    // Add stock order weights only once
                    if (!stockOrderWeights.containsKey(apiPayment.getStockOrder().getId())) {
                        stockOrderWeights.put(apiPayment.getStockOrder().getId(), apiPayment.getStockOrder().getFulfilledQuantity().multiply(apiPayment.getStockOrder().getMeasureUnitType().getWeight()));
                    }

                    // Calculate price in USD at date
                    BigDecimal producerPriceUsd = currencyService.convertAtDate(
                            apiPayment.getCurrency(),
                            "USD",
                            apiPayment.getAmount(),
                            Date.from(apiPayment.getFormalCreationTime().atStartOfDay().toInstant(ZoneOffset.UTC))
                    );

                    // Accumulate payments
                    producersPaidUsd = producersPaidUsd.add(producerPriceUsd);
                }

                // Sum up order weights
                BigDecimal producersCoffeeKg = stockOrderWeights.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

                apiQRTagPublic.setPriceToProducer(calculateProducerPayments(producersPaidUsd, producersCoffeeKg));
                apiQRTagPublic.setPriceToFarmer(calculateFarmerPayments(stockOrderHistory));

                // Get all the certificates from the participating companies
                if (!participatingCompaniesIds.isEmpty()) {
                    List<ApiCertification> apiCertificates = em.createNamedQuery("CompanyCertification.getCertificatesForCompanyIDs", CompanyCertification.class)
                            .setParameter("companyIDs", participatingCompaniesIds)
                            .getResultList()
                            .stream()
                            .map(cc -> CompanyApiTools.toApiCertification(null, cc))
                            .collect(Collectors.toList());
                    apiQRTagPublic.setCertificates(apiCertificates);
                }
            }
        }

        return apiQRTagPublic;
    }

    /**
     * Consulta pública de un comprobante de entrega (Stock order) vía código QR.
     * Solo se permite el acceso si la empresa emisora tiene activada la opción
     * {@code enablePublicDeliveryReceipt} en su configuración. Si está desactivada
     * o la orden no existe, se arroja la excepción correspondiente.
     */
    public ApiStockOrder getPublicDeliveryReceipt(Long id, Language language) throws ApiException {
        if (id == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "ID de orden de entrega requerido");
        }

        StockOrder stockOrder = Queries.get(em, StockOrder.class, id);
        if (stockOrder == null) {
            throw new ApiException(ApiStatus.NOT_FOUND, "Comprobante de entrega no encontrado");
        }

        Company company = stockOrder.getCompany();
        if (company == null && stockOrder.getFacility() != null) {
            company = stockOrder.getFacility().getCompany();
        }
        if (company == null && stockOrder.getQuoteCompany() != null) {
            company = stockOrder.getQuoteCompany();
        }

        if (company == null || !DeliveryReceiptTools.isPublicDeliveryReceiptEnabled(company.getConfiguration())) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "La consulta pública de comprobantes de entrega no está habilitada para esta organización");
        }

        ApiStockOrder apiStockOrder = StockOrderMapper.toApiStockOrder(stockOrder, null, language, false);
        restrictToPublicReceiptFields(apiStockOrder);

        if (DeliveryReceiptTools.simplifySemiProductEnabled(company.getConfiguration()) && apiStockOrder.getSemiProduct() != null) {
            apiStockOrder.getSemiProduct().setName("Cacao");
        }

        return apiStockOrder;
    }

    /**
     * El comprobante publico se consulta sin sesion y solo con el ID de la orden. Por eso se
     * devuelve unicamente lo que muestra la vista publica (public-delivery-receipt): se quitan
     * usuarios internos, pagos, evidencias, ubicaciones y la configuracion completa de la empresa
     * (solo se conserva la marca de colores por semana). Del agricultor solo viaja su nombre.
     *
     * REGLA DE AGENTE: este metodo es la unica barrera de privacidad del endpoint publico.
     * Cualquier campo que no se anule aqui queda expuesto a quien escanee el QR o itere
     * identificadores numericos. Los importes de la compra al socio (pricePerUnit, cost) son
     * secreto comercial de la organizacion y NO deben viajar: anularlos no es opcional.
     * Al anadir un campo nuevo a ApiStockOrder, decida explicitamente si es publico.
     */
    private void restrictToPublicReceiptFields(ApiStockOrder api) {
        api.setCreatedBy(null);
        api.setUpdatedBy(null);
        api.setCreatorId(null);
        api.setRepresentativeOfProducerUserCustomer(null);
        api.setProductionLocation(null);
        api.setActivityProofs(null);
        api.setRequiredEvidenceFieldValues(null);
        api.setRequiredEvidenceTypeValues(null);
        api.setOtherEvidenceDocuments(null);
        api.setFinalProduct(null);
        api.setProductOrder(null);
        api.setProcessingOrder(null);
        api.setPayments(null);
        api.setComments(null);
        api.setPreferredWayOfPayment(null);
        api.setQuoteFacility(null);
        api.setQuoteCompany(null);
        api.setConsumerCompanyCustomer(null);
        api.setQrCodeTag(null);
        api.setQrCodeTagFinalProduct(null);
        api.setWomenShare(null);
        api.setSacNumber(null);

        // Importes de la compra al socio: secreto comercial de la organizacion.
        api.setPricePerUnit(null);
        api.setCost(null);
        api.setPricePerUnitForEndCustomer(null);

        com.abelium.inatrace.components.company.api.ApiUserCustomer farmer = api.getProducerUserCustomer();
        if (farmer != null) {
            com.abelium.inatrace.components.company.api.ApiUserCustomer reducedFarmer =
                    new com.abelium.inatrace.components.company.api.ApiUserCustomer();
            reducedFarmer.setName(farmer.getName());
            reducedFarmer.setSurname(farmer.getSurname());
            api.setProducerUserCustomer(reducedFarmer);
        }

        com.abelium.inatrace.components.company.api.ApiCompany company = api.getCompany();
        if (company != null) {
            com.abelium.inatrace.components.company.api.ApiCompany reducedCompany =
                    new com.abelium.inatrace.components.company.api.ApiCompany();
            reducedCompany.setName(company.getName());
            Map<String, Object> publicConfiguration = new HashMap<>();
            if (company.getConfiguration() != null
                    && company.getConfiguration().containsKey(WeekNumberTools.COLOR_CONFIG_KEY)) {
                publicConfiguration.put(WeekNumberTools.COLOR_CONFIG_KEY,
                        company.getConfiguration().get(WeekNumberTools.COLOR_CONFIG_KEY));
            }
            reducedCompany.setConfiguration(publicConfiguration);
            api.setCompany(reducedCompany);
        }

        ApiFacility facility = api.getFacility();
        if (facility != null) {
            ApiFacility reducedFacility = new ApiFacility();
            reducedFacility.setName(facility.getName());
            if (facility.getCompany() != null) {
                com.abelium.inatrace.components.company.api.ApiCompany facilityCompany =
                        new com.abelium.inatrace.components.company.api.ApiCompany();
                facilityCompany.setName(facility.getCompany().getName());
                reducedFacility.setCompany(facilityCompany);
            }
            api.setFacility(reducedFacility);
        }
    }

    private List<ApiPayment> getProducerPayments(ApiStockOrderHistory stockOrderHistory, List<Company> producers) {
        return stockOrderHistory.getTimelineItems().stream().flatMap(apiStockOrderHistoryTimelineItem -> {
            if (apiStockOrderHistoryTimelineItem.getProcessingOrder() != null && apiStockOrderHistoryTimelineItem.getProcessingOrder().getTargetStockOrders() != null) {
                return apiStockOrderHistoryTimelineItem.getProcessingOrder().getTargetStockOrders().stream().flatMap(apiStockOrder -> {
                    if (apiStockOrder.getPayments() != null) {
                        return apiStockOrder.getPayments().stream().filter(apiPayment -> {
                            if (apiPayment.getRecipientCompany() != null) {
                                return producers.stream().anyMatch(company -> company.getId().equals(apiPayment.getRecipientCompany().getId()));
                            }
                            return false;
                        });
                    }
                    return null;
                });
            }
            return null;
        }).collect(Collectors.toList());
    }

    private List<Company> getProducers(StockOrder topLevelStockOrder) {

        // If the stock order doesn't have final product, it means there is no final processing done, and we cannot connect
        // the stock order with the companies from the product stakeholders
        if (topLevelStockOrder.getFinalProduct() == null) {
            return Collections.emptyList();
        }

        return topLevelStockOrder.getFinalProduct().getProduct().getAssociatedCompanies().stream()
                .filter(productCompany -> ProductCompanyType.PRODUCER.equals(productCompany.getType()))
                .map(ProductCompany::getCompany)
                .collect(Collectors.toList());
    }

    private BigDecimal calculateProducerPayments(BigDecimal paidEur, BigDecimal coffeeKg) {
        if (paidEur.equals(BigDecimal.ZERO) || coffeeKg.equals(BigDecimal.ZERO)) {
            return null;
        } else {
            return paidEur.divide(coffeeKg, 3, RoundingMode.HALF_UP);
        }
    }

    private BigDecimal calculateFarmerPayments(ApiStockOrderHistory stockOrderHistory) {
        List<ApiStockOrder> farmerStockOrders = stockOrderHistory.getTimelineItems().stream().flatMap(apiStockOrderHistoryTimelineItem -> {
            if (apiStockOrderHistoryTimelineItem.getPurchaseOrders() != null) {
                return apiStockOrderHistoryTimelineItem.getPurchaseOrders().stream();
            }
            return null;
        }).collect(Collectors.toList());

        // Calculating farmer payments
        if (farmersFullyPaid(farmerStockOrders)) {
            BigDecimal paidUsd = BigDecimal.ZERO;
            BigDecimal coffeeKg = BigDecimal.ZERO;

            for (ApiStockOrder apiStockOrder : farmerStockOrders) {
                for (ApiPayment apiPayment : apiStockOrder.getPayments()) {
                    paidUsd = paidUsd.add(
                            currencyService.convertAtDate(
                                    apiPayment.getCurrency(),
                                    "USD",
                                    apiPayment.getAmount(),
                                    Date.from(apiPayment.getFormalCreationTime().atStartOfDay().toInstant(ZoneOffset.UTC))
                            )
                    );
                }
                coffeeKg = coffeeKg.add(apiStockOrder.getFulfilledQuantity().multiply(apiStockOrder.getMeasureUnitType().getWeight()));
            }

            if (BigDecimal.ZERO.equals(coffeeKg)) {
                return null;
            }

            return paidUsd.divide(coffeeKg, 3, RoundingMode.HALF_UP);
        } else {
            return null;
        }
    }

    private boolean farmersFullyPaid(List<ApiStockOrder> apiStockOrderList) {
        for (ApiStockOrder apiStockOrder : apiStockOrderList) {
            if (apiStockOrder.getBalance().compareTo(BigDecimal.ZERO) > 0) {
                return false;
            }
        }
        return true;
    }

    private void enumerateRepeatedEventNames(List<ApiHistoryTimelineItem> events) {
        if (!events.isEmpty()) {
            List<Integer> repeated = calculateRepetitions(events);

            addStepCounters(events, repeated);
        }
    }

    private void addStepCounters(List<ApiHistoryTimelineItem> events, List<Integer> repeated) {
        int enumerateFrom = -1;
        // now iterate through events from back to front
        for (int i = events.size() - 1; i >= 0; i--) {
            int repetition = repeated.get(i);
            // if the current event is a repetition, select it as a counter reference
            if (enumerateFrom == -1 && repetition > 0) {
                enumerateFrom = repetition;
            }
            // if enumeration is in progress
            if (enumerateFrom != -1) {
                // add step enumeration
                events.get(i).setStep(enumerateFrom - repetition + 1);
                events.get(i).setSteps(enumerateFrom + 1);
                // if we reached the first element, stop the enumeration
                if (repetition == 0) {
                    enumerateFrom = -1;
                }
            }
        }
    }

    private List<Integer> calculateRepetitions(List<ApiHistoryTimelineItem> events) {
        // create array with counter for consecutive repeated event names
        List<Integer> repeated = new ArrayList<>(events.size());
        // first element cannot be repeated since it is first
        repeated.add(0);
        // iterate through events from front to back
        for (int i = 1; i < events.size(); i++) {
            if (events.get(i).getName() != null && events.get(i).getName().equals(events.get(i - 1).getName())) {
                // if current event is the same as previous, increase the repetition counter
                repeated.add(repeated.get(i - 1) + 1);
            } else {
                // else start from beginning
                repeated.add(0);
            }
        }
        return repeated;
    }

    /**
     * Returns the history (the chain of stock orders from top to bottom) for the provided Stock order ID.
     *
     * @param id The Stock order ID.
     * @param language User selected language.
     * @param withDetails Should the response contain Stock and Processing order details.
     */
    public ApiStockOrderHistory getStockOrderAggregatedHistoryList(Long id,
                                                                   Language language,
                                                                   CustomUserDetails user,
                                                                   boolean withDetails) throws ApiException {

        StockOrder stockOrder = fetchEntity(id, StockOrder.class);

        // If requested details, we have to check if request user is enrolled in one of the connected companies
        if (withDetails) {

            if (user == null) {
                throw new ApiException(ApiStatus.UNAUTHORIZED, "Request user is required!");
            }

            PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(stockOrder.getCompany().getId()), user);
        }

        ApiStockOrderHistory stockOrderHistory = new ApiStockOrderHistory();

        // Recursively add history, starting from depth 0
        List<ApiStockOrderHistoryTimelineItem> historyTimeline;
        if (user != null) {
            historyTimeline = addNextAggregationLevels(0, stockOrder, language, user.getUserId());
        } else {
            historyTimeline = addNextAggregationLevels(0, stockOrder, language, null);
        }
        historyTimeline.sort(Comparator.comparingInt(ApiStockOrderHistoryTimelineItem::getDepth));

        // Prepare aggregated Purchase orders (group all into single history timeline item)
        ApiStockOrderHistoryTimelineItem aggregatedPurchaseOrders = new ApiStockOrderHistoryTimelineItem();

        stockOrderHistory.setTimelineItems(historyTimeline.stream().filter(timelineItem -> {
            if (timelineItem.getStockOrder() != null) {
                aggregatedPurchaseOrders.getPurchaseOrders().add(timelineItem.getStockOrder());
                return false;
            }
            return true;
        }).collect(Collectors.toList()));
        stockOrderHistory.getTimelineItems().add(aggregatedPurchaseOrders);

        // If details are not request end the processing (we don't need the Stock and Processing order data including input and output transactions)
        if (!withDetails) {
            return stockOrderHistory;
        }

        // Set the Stock order and Processing order for which the history is calculated (including the input transaction for the Processing order)
        ensureDeliveryReceipt(stockOrder);
        stockOrderHistory.setStockOrder(StockOrderMapper.toApiStockOrderHistory(stockOrder, language));
        stockOrderHistory.setProcessingOrder(ProcessingOrderMapper.toApiProcessingOrderHistory(stockOrder.getProcessingOrder(), language));

        if (stockOrder.getProcessingOrder() != null) {

            // Set the input transactions for the Processing order
            stockOrderHistory.getProcessingOrder().setInputTransactions(
                    stockOrder.getProcessingOrder().getInputTransactions().stream()
                            .map(TransactionMapper::toApiTransactionHistory).collect(Collectors.toList()));

            // Set the sibling Stock orders
            stockOrderHistory.getProcessingOrder().setTargetStockOrders(
                    stockOrder.getProcessingOrder().getTargetStockOrders().stream().map(tSO -> {
                        ApiStockOrder apiStockOrder = new ApiStockOrder();
                        apiStockOrder.setId(tSO.getId());
                        apiStockOrder.setTotalQuantity(tSO.getTotalQuantity());
                        apiStockOrder.setMeasureUnitType(
                                MeasureUnitTypeMapper.toApiMeasureUnitTypeBase(tSO.getMeasurementUnitType()));
                        return apiStockOrder;
                    }).collect(Collectors.toList()));
        }

        // Set the output transaction for the chosen Stock order (the transactions where this Stock order was used as an input)
        List<Transaction> outputTransactions = findOutputTransactions(stockOrder);
        stockOrderHistory.setOutputTransactions(outputTransactions.stream().map(transaction -> {
            ApiTransaction apiTransaction = TransactionMapper.toApiTransactionHistory(transaction);
            transaction.getTargetProcessingOrder().getTargetStockOrders().stream().findAny().ifPresent(tSO -> {
                ApiStockOrder apiTSO = new ApiStockOrder();
                apiTSO.setId(tSO.getId());
                apiTransaction.setTargetStockOrder(apiTSO);
            });
            return apiTransaction;
        }).collect(Collectors.toList()));

        return stockOrderHistory;
    }

    private List<Transaction> findOutputTransactions(StockOrder stockOrder) {

        // Fetch the transactions where the provided Stock order was used as an input Stock order
        TypedQuery<Transaction> getTransactionsBySourceStockOrderQuery = em
                .createNamedQuery("Transaction.getOutputTransactionsByStockOrderId", Transaction.class)
                .setParameter("stockOrderId", stockOrder.getId());

        return getTransactionsBySourceStockOrderQuery.getResultList();
    }

    /***
     * Recursively adds next stock aggregation history list.
     *
     * @param currentDepth - aggregated history depth level
     * @param stockOrder - current stockOrder entity for searching next child nodes
     * @param language - language
     *
     * @return returns aggregated history list for next levels
     *
     */
    private List<ApiStockOrderHistoryTimelineItem> addNextAggregationLevels(int currentDepth,
                                                                StockOrder stockOrder, Language language, Long userId) {

        if (stockOrder != null) {

            List<ApiStockOrderHistoryTimelineItem> historyTimeline = new ArrayList<>();

            ApiStockOrderHistoryTimelineItem nextHistory = new ApiStockOrderHistoryTimelineItem();

            // If we have Processing order defined, we are dealing with orders that involve
            // processing (in the other case we have Purchase order - special case)
            if (stockOrder.getProcessingOrder() != null && !stockOrder.getProcessingOrder().getInputTransactions().isEmpty()) {

                // Get the Stock order that were used as input when executing the Processing order
                List<StockOrder> inputStockOrders = stockOrder.getProcessingOrder().getInputTransactions()
                        .stream()
                        .filter(transaction -> !transaction.getStatus().equals(TransactionStatus.CANCELED))
                        .map(Transaction::getSourceStockOrder)
                        .collect(Collectors.toList());

                // Get the Stock orders that were created when executing the Processing order
                List<ApiStockOrder> targetStockOrders = stockOrder.getProcessingOrder().getTargetStockOrders()
                        .stream()
                        .map(siblingOrder -> StockOrderMapper.toApiStockOrderHistoryItem(siblingOrder, language))
                        .collect(Collectors.toList());

                nextHistory.setProcessingOrder(
                        ProcessingOrderMapper.toApiProcessingOrderHistory(stockOrder.getProcessingOrder(), language));
                nextHistory.getProcessingOrder().setTargetStockOrders(targetStockOrders);
                nextHistory.setDepth(currentDepth);

                // Set the required and other evidence documents (applicable only if requesting by logged-in user)
                if (userId != null) {
                    stockOrder.getProcessingOrder().getTargetStockOrders().stream().findAny().ifPresent(so -> {
                        so.getDocumentRequirements().forEach(docRequirement -> {
                            if (BooleanUtils.isTrue(docRequirement.getOtherEvidence())) {
                                nextHistory.getOtherEvidenceDocuments().add(
                                        StockOrderEvidenceTypeValueMapper.toApiStockOrderEvidenceTypeValue(docRequirement, userId, language));
                            } else {
                                nextHistory.getRequiredEvidenceDocuments().add(
                                        StockOrderEvidenceTypeValueMapper.toApiStockOrderEvidenceTypeValue(docRequirement, userId, language));
                            }
                        });
                    });
                }

                if (!inputStockOrders.isEmpty()) {
                    // next recursion for every child element
                    if (inputStockOrders.get(0).getSacNumber() != null) {

                        // if sac number present, proceed with only first item leaves
                        historyTimeline.addAll(addNextAggregationLevels(currentDepth + 1, inputStockOrders.get(0), language, userId));
                    } else if (OrderType.TRANSFER_ORDER.equals(inputStockOrders.get(0).getOrderType())) {

                        // if transfer order, go through with first item leaves
                        historyTimeline.addAll(addNextAggregationLevels(currentDepth + 1, inputStockOrders.get(0), language, userId));
                    } else {

                        // proceed recursion with all leaves
                        inputStockOrders.forEach(sourceOrder -> historyTimeline.addAll(addNextAggregationLevels(currentDepth + 1, sourceOrder, language, userId)));
                    }
                }

            } else {

                ensureDeliveryReceipt(stockOrder);
                nextHistory.setStockOrder(StockOrderMapper.toApiStockOrderHistory(stockOrder, language));
                nextHistory.setDepth(currentDepth);
            }

            historyTimeline.add(nextHistory);

            return historyTimeline;

        } else {
            return new ArrayList<>();
        }
    }

    @Transactional
    public ApiPurchaseOrder createPurchaseBulkOrder(ApiPurchaseOrder apiPurchaseOrder, CustomUserDetails user) throws ApiException {

        // Validation
        if (apiPurchaseOrder == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "ApiPurchaseOrder needs to be provided!");
        }
        if (apiPurchaseOrder.getFarmers() == null || apiPurchaseOrder.getFarmers().isEmpty()){
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Farmers needs to be provided!");
        }
        if (apiPurchaseOrder.getFacility() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Facility needs to be provided!");
        }

        Facility facility = facilityService.fetchFacility(apiPurchaseOrder.getFacility().id);
        PermissionsUtil.checkUserIfCompanyEnrolled(facility.getCompany().getUsers().stream().toList(), user);

        // Update stocks of type Purchase, one by one
        for (ApiPurchaseOrderFarmer farmer : apiPurchaseOrder.getFarmers()) {

            // convert to ApiStockOrder of type PURCHASE_ORDER
            ApiStockOrder apiStockOrder = convertPurchaseOrderFarmerToStockOrder(apiPurchaseOrder, farmer);

            // write to db
            ApiBaseEntity apiBaseEntity = createOrUpdateStockOrder(apiStockOrder, user, null);

            // set Id in response
            farmer.setId(apiBaseEntity.getId());
            farmer.setDeliveryReceipt(apiStockOrder.getDeliveryReceipt());
        }

        return apiPurchaseOrder;
    }

    private ApiStockOrder convertPurchaseOrderFarmerToStockOrder(ApiPurchaseOrder apiPurchaseOrder, ApiPurchaseOrderFarmer farmer){

        ApiStockOrder apiStockOrder = new ApiStockOrder();

        if (apiPurchaseOrder != null) {

            apiStockOrder.setOrderType(OrderType.PURCHASE_ORDER);

            // copy common attributes
            apiStockOrder.setCreatorId(apiPurchaseOrder.getCreatorId());
            apiStockOrder.setDeliveryTime(apiPurchaseOrder.getDeliveryTime());
            apiStockOrder.setFacility(apiPurchaseOrder.getFacility());
            apiStockOrder.setPreferredWayOfPayment(apiPurchaseOrder.getPreferredWayOfPayment());
            apiStockOrder.setRepresentativeOfProducerUserCustomer(apiPurchaseOrder.getRepresentativeOfProducerUserCustomer());
            apiStockOrder.setProductionDate(apiPurchaseOrder.getProductionDate());
            apiStockOrder.setCurrency(apiPurchaseOrder.getCurrency());
            apiStockOrder.setActivityProofs(apiPurchaseOrder.getActivityProofs());

            // copy farmer attributes
            apiStockOrder.setIdentifier(farmer.getIdentifier());
            apiStockOrder.setDeliveryReceipt(farmer.getDeliveryReceipt());
            apiStockOrder.setOrganic(farmer.getOrganic());
            apiStockOrder.setDamagedPriceDeduction(farmer.getDamagedPriceDeduction());
            apiStockOrder.setDamagedWeightDeduction(farmer.getDamagedWeightDeduction());
            apiStockOrder.setSemiProduct(farmer.getSemiProduct());
            apiStockOrder.setTare(farmer.getTare());
            apiStockOrder.setPricePerUnit(farmer.getPricePerUnit());
            apiStockOrder.setCost(farmer.getCost());
            apiStockOrder.setBalance(farmer.getBalance());
            apiStockOrder.setProducerUserCustomer(farmer.getProducerUserCustomer());
            apiStockOrder.setWomenShare(farmer.getWomenShare());
            apiStockOrder.setAvailableQuantity(farmer.getAvailableQuantity());
            apiStockOrder.setFulfilledQuantity(farmer.getFulfilledQuantity());
            apiStockOrder.setTotalQuantity(farmer.getTotalQuantity());
            apiStockOrder.setTotalGrossQuantity(farmer.getTotalGrossQuantity());
        }

        return apiStockOrder;
    }

    @Transactional
    public ApiBaseEntity createOrUpdateQuoteStockOrder(ApiStockOrder apiStockOrder,
                                                       CustomUserDetails user,
                                                       ProcessingOrder processingOrder) throws ApiException {

        // Check that the request user is form a company which is connected to the company that owns the quote order (or is a user of that company)
        if (apiStockOrder.getCompany() != null && apiStockOrder.getCompany().getId() != null) {
            PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(apiStockOrder.getCompany().getId()), user);
        } else {
            // When creating a new Quote order, the underlying stock order has not yet set company
            PermissionsUtil.checkUserIfConnectedWithProducts(companyQueries.fetchCompanyProducts(processingOrder.getProcessingAction().getCompany().getId()), user);
        }

        return createOrUpdateStockOrder(apiStockOrder, user, processingOrder, false);
    }

    @Transactional
    public ApiBaseEntity createOrUpdateStockOrder(ApiStockOrder apiStockOrder,
                                                  CustomUserDetails user,
                                                  ProcessingOrder processingOrder) throws ApiException {
        return createOrUpdateStockOrder(apiStockOrder, user, processingOrder, true);
    }

    @Transactional
    public ApiBaseEntity createOrUpdateStockOrder(ApiStockOrder apiStockOrder,
                                                  CustomUserDetails user,
                                                  ProcessingOrder processingOrder,
                                                  boolean checkCompanyEnrolment) throws ApiException {

        StockOrder entity;
        boolean isNewOrder = apiStockOrder.getId() == null;
        LocalDate previousProductionDate = null;

        if (!isNewOrder) {
            entity = fetchEntity(apiStockOrder.getId(), StockOrder.class);
            previousProductionDate = entity.getProductionDate();
            entity.setUpdatedBy(fetchEntity(user.getUserId(), User.class));

        } else {
            entity = new StockOrder();
            entity.setCreatedBy(fetchEntity(user.getUserId(), User.class));
            entity.setCreatorId(apiStockOrder.getCreatorId());
        }

        // Facility needs to be provided
        if (apiStockOrder.getFacility() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Facility needs to be provided!");
        }

        // Semi-product or Final product needs to be provided
        if (apiStockOrder.getSemiProduct() == null && apiStockOrder.getFinalProduct() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Semi-product or Final product needs to be provided!");
        }

        // Fetch the facility and check that the request user is enrolled in the facility's company
        Facility facility = facilityService.fetchFacility(apiStockOrder.getFacility().getId());

        // In some cases we don't need to check if request user is enrolled in company due to already
        // executed checks (approve/reject quote order transaction, etc.)
        if (checkCompanyEnrolment) {
            PermissionsUtil.checkUserIfCompanyEnrolled(facility.getCompany().getUsers().stream().toList(), user);
        }

        entity.setOrderType(apiStockOrder.getOrderType());
        entity.setFacility(facility);
        entity.setCompany(entity.getFacility().getCompany());
        entity.setIdentifier(apiStockOrder.getIdentifier());
        entity.setPreferredWayOfPayment(apiStockOrder.getPreferredWayOfPayment());
        entity.setSacNumber(apiStockOrder.getSacNumber());
        entity.setRepackedOriginStockOrderId(apiStockOrder.getRepackedOriginStockOrderId());
        entity.setProductionDate(apiStockOrder.getProductionDate());
        entity.setDeliveryTime(apiStockOrder.getDeliveryTime());
        entity.setComments(apiStockOrder.getComments());

        // Set the internal LOT name and the LOT prefix if we have Processing order provided
        entity.setInternalLotNumber(apiStockOrder.getInternalLotNumber());
        if (processingOrder != null) {
            entity.setLotPrefix(processingOrder.getProcessingAction().getPrefix());
        }

        // If provided set the Product order - this is provided when this Stock order was created as part of a Product order (batch Quote orders for final products)
        if (apiStockOrder.getProductOrder() != null && apiStockOrder.getProductOrder().getId() != null) {
            entity.setProductOrder(fetchEntity(apiStockOrder.getProductOrder().getId(), ProductOrder.class));
        }

        // Set price per unit for end customer (and currency) - this is used when placing Quote order for final products for an end customer
        entity.setPricePerUnitForEndCustomer(apiStockOrder.getPricePerUnitForEndCustomer());
        entity.setCurrencyForEndCustomer(apiStockOrder.getCurrencyForEndCustomer());

        // Set the consumer company customer (used in Quote orders for final products)
        if (apiStockOrder.getConsumerCompanyCustomer() != null && apiStockOrder.getConsumerCompanyCustomer().getId() != null) {
            entity.setConsumerCompanyCustomer(fetchEntity(apiStockOrder.getConsumerCompanyCustomer().getId(), CompanyCustomer.class));
        }

        // Set semi-product (used in processing)
        if (apiStockOrder.getSemiProduct() != null) {
            entity.setSemiProduct(semiProductService.fetchSemiProduct(apiStockOrder.getSemiProduct().getId()));
        }

        // Set final product (used in final product processing)
        if (apiStockOrder.getFinalProduct() != null) {
            entity.setFinalProduct(finalProductService.fetchFinalProduct(apiStockOrder.getFinalProduct().getId()));
        }

        entity.setPriceDeterminedLater(apiStockOrder.getPriceDeterminedLater() == null ? Boolean.FALSE : apiStockOrder.getPriceDeterminedLater());
        entity.setOrganic(apiStockOrder.getOrganic());
        entity.setTare(apiStockOrder.getTare());
        entity.setWomenShare(apiStockOrder.getWomenShare());
        entity.setDamagedPriceDeduction(apiStockOrder.getDamagedPriceDeduction());
        entity.setDamagedWeightDeduction(apiStockOrder.getDamagedWeightDeduction());
        entity.setCurrency(apiStockOrder.getCurrency());
        if (entity.getProductionDate() != null) {
            String weekScheme = WeekNumberTools.schemeOf(
                    entity.getCompany() != null ? entity.getCompany().getConfiguration() : null);
            Integer computedWeek = WeekNumberTools.weekNumber(entity.getProductionDate(), weekScheme);
            // Con el calendario de Fortaleza el fin de semana no tiene numero de semana:
            // se respeta el que haya escrito el usuario en vez de imponer un calculo.
            entity.setWeekNumber(computedWeek != null ? computedWeek : apiStockOrder.getWeekNumber());
        } else {
            entity.setWeekNumber(apiStockOrder.getWeekNumber());
        }
        entity.setParcelLot(apiStockOrder.getParcelLot());
        entity.setVariety(apiStockOrder.getVariety());
        // CCN51 es la variedad no orgánica (UNOCACE: 1 = Orgánico, 2 = CCN51). Solo se
        // completa lo que falta: el orgánico y la certificación enviados se respetan.
        if (isCcn51Variety(apiStockOrder.getVariety()) && apiStockOrder.getOrganic() == null) {
            entity.setOrganic(false);
        }
        String organicCertification = apiStockOrder.getOrganicCertification();
        boolean nonOrganic = Boolean.FALSE.equals(entity.getOrganic()) || isCcn51Variety(apiStockOrder.getVariety());
        if (nonOrganic && (organicCertification == null || organicCertification.isBlank())) {
            organicCertification = defaultNonOrganicCertificationName();
        }
        entity.setOrganicCertification(organicCertification);
        entity.setMoisturePercentage(apiStockOrder.getMoisturePercentage());
        entity.setMoistureWeightDeduction(apiStockOrder.getMoistureWeightDeduction());
        entity.setNetQuantity(apiStockOrder.getNetQuantity());
        entity.setFinalPriceDiscount(apiStockOrder.getFinalPriceDiscount());

        if (apiStockOrder.getOrderType() == OrderType.PURCHASE_ORDER) {
            calculateNetQuantity(apiStockOrder, entity);
            assignDeliveryReceipt(entity, apiStockOrder);
        }

        // Calculate the quantities for this stock order accommodating all different cases of stock orders
        calculateQuantities(apiStockOrder, entity, processingOrder, null);

        // Set the measure unit from the contained semi-product
        if (entity.getSemiProduct() != null) {
            entity.setMeasurementUnitType(entity.getSemiProduct().getMeasurementUnitType());
        }

        // Set the measure unit from the contained final product
        if (entity.getFinalProduct() != null) {
            entity.setMeasurementUnitType(entity.getFinalProduct().getMeasurementUnitType());
        }

        // If entity is new and processing order is provided with processing action type 'GENERATE_QR_CODE', generate a new QR code tag for this stock order
        generateStockOrderQRCodeTag(entity, processingOrder);

        // Production location
        ApiStockOrderLocation apiProdLocation = apiStockOrder.getProductionLocation();
        if (apiProdLocation != null) {

            StockOrderLocation stockOrderLocation = fetchEntityOrElse(apiProdLocation.getId(), StockOrderLocation.class, null);

            if(stockOrderLocation == null) {
                stockOrderLocation = new StockOrderLocation();
            }

            stockOrderLocation.setLatitude(apiProdLocation.getLatitude());
            stockOrderLocation.setLongitude(apiProdLocation.getLongitude());
            stockOrderLocation.setNumberOfFarmers(apiProdLocation.getNumberOfFarmers());
            stockOrderLocation.setPinName(apiProdLocation.getPinName());
            entity.setProductionLocation(stockOrderLocation);
        }

        switch (apiStockOrder.getOrderType()) {
            case PURCHASE_ORDER:

                // On purchase order, Total quantity is calculated by total gross quantity and tare
                if (apiStockOrder.getTare() != null) {
                    apiStockOrder.setTotalQuantity(apiStockOrder.getTotalGrossQuantity().subtract(apiStockOrder.getTare()));
                } else {
                    apiStockOrder.setTotalQuantity(apiStockOrder.getTotalGrossQuantity());
                }
                if (apiStockOrder.getDamagedWeightDeduction() != null) {
                    apiStockOrder.setTotalQuantity(apiStockOrder.getTotalQuantity().subtract(apiStockOrder.getDamagedWeightDeduction()));
                }
                entity.setTotalQuantity(apiStockOrder.getTotalQuantity());
                entity.setTotalGrossQuantity(apiStockOrder.getTotalGrossQuantity());

                // Required
                if (apiStockOrder.getProducerUserCustomer() == null) {
                    throw new ApiException(ApiStatus.INVALID_REQUEST, "Producer user customer is required for purchase orders!");
                }

                if (apiStockOrder.getTotalQuantity() == null) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "Total quantity needs to be provided!");
                }

                if (apiStockOrder.getPricePerUnit() == null && !Boolean.TRUE.equals(apiStockOrder.getPriceDeterminedLater())) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "Price per unit needs to be provided!");
                }

                entity.setPricePerUnit(apiStockOrder.getPricePerUnit());
                BigDecimal pricePerUnitReduced = entity.getPricePerUnit();
                // if pay later remove payable but keep balance
                if (entity.getDamagedPriceDeduction() != null){
                    pricePerUnitReduced = entity.getPricePerUnit().subtract(entity.getDamagedPriceDeduction());
                }
                if (!Boolean.TRUE.equals(apiStockOrder.getPriceDeterminedLater())) {
                    BigDecimal quantityForCost = entity.getNetQuantity() != null ? entity.getNetQuantity() : entity.getTotalQuantity();
                    BigDecimal calculatedCost = pricePerUnitReduced.multiply(quantityForCost);
                    
                    if (entity.getFinalPriceDiscount() != null) {
                        calculatedCost = calculatedCost.subtract(entity.getFinalPriceDiscount());
                    }
                    entity.setCost(calculatedCost);

                    if (processingOrder == null) {
                        entity.setBalance(calculateBalanceForPurchaseOrder(entity));
                    } else if (entity.getId() == null){
                        entity.setBalance(entity.getCost());
                    }
                    entity.setPaid(entity.getCost().subtract(entity.getBalance()));
                } else {
                    entity.setCost(null);
                    entity.setBalance(null);
                    entity.setPaid(null);
                }

                entity.setProducerUserCustomer(fetchEntity(apiStockOrder.getProducerUserCustomer().getId(), UserCustomer.class));
                entity.setPurchaseOrder(true);

                // Validate delivery date restriction if configured on the company
                validateDeliveryDateForPurchaseOrder(entity, isNewOrder, previousProductionDate);

                // Validate quota balance limit if enabled for the company
                validateQuotaBalanceForPurchaseOrder(entity, apiStockOrder, user);

                // Optional
                if(apiStockOrder.getRepresentativeOfProducerUserCustomer() != null)
                    entity.setRepresentativeOfProducerUserCustomer(fetchEntity(apiStockOrder.getRepresentativeOfProducerUserCustomer().getId(), UserCustomer.class));

                // Create or update activity proofs
                entity.getActivityProofs().clear();

                for (ApiActivityProof apiAP : apiStockOrder.getActivityProofs()) {

                    Document activityProofDoc = fetchEntity(apiAP.getDocument().getId(), Document.class);

                    StockOrderActivityProof stockOrderActivityProof = new StockOrderActivityProof();
                    stockOrderActivityProof.setStockOrder(entity);
                    stockOrderActivityProof.setActivityProof(new ActivityProof());
                    stockOrderActivityProof.getActivityProof().setDocument(activityProofDoc);
                    stockOrderActivityProof.getActivityProof().setFormalCreationDate(apiAP.getFormalCreationDate());
                    stockOrderActivityProof.getActivityProof().setType(apiAP.getType());
                    stockOrderActivityProof.getActivityProof().setValidUntil(apiAP.getValidUntil());

                    entity.getActivityProofs().add(stockOrderActivityProof);
                }

                break;
            case GENERAL_ORDER:

                // Set the quote facility and quote company
                entity.setQuoteFacility(facilityService.fetchFacility(apiStockOrder.getQuoteFacility().getId()));
                entity.setQuoteCompany(entity.getQuoteFacility().getCompany());

            case TRANSFER_ORDER:
            case PROCESSING_ORDER:

                // Create/update processing evidence fields instances (values)
                createOrUpdateEvidenceFieldValues(apiStockOrder.getRequiredEvidenceFieldValues(), entity);

                // Create/update processing evidence types instances (values) - both required and other evidences
                entity.getDocumentRequirements().clear();
                createOrUpdateEvidenceTypeValues(apiStockOrder.getRequiredEvidenceTypeValues(), entity, false);
                createOrUpdateEvidenceTypeValues(apiStockOrder.getOtherEvidenceDocuments(), entity, true);
        }

        if (entity.getId() == null) {
            em.persist(entity);
        }

        return new ApiBaseEntity(entity);
    }

    /** Con numericVarietyOptions la entrega guarda "2" en lugar de "CCN51". */
    static boolean isCcn51Variety(String variety) {
        return variety != null && ("CCN51".equalsIgnoreCase(variety.trim()) || "2".equals(variety.trim()));
    }

    /**
     * Misma regla que el formulario de entrega: una certificación es no orgánica si su
     * nombre dice convencional o transición. Va por nombre porque es lo que guarda la
     * entrega y lo que el admin puede crear desde Ajustes.
     */
    static boolean isNonOrganicCertificationName(String name) {
        if (name == null) {
            return false;
        }
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return normalized.contains("convencional") || normalized.contains("conventional")
                || normalized.contains("transicion") || normalized.contains("transition");
    }

    /**
     * Primera certificación activa no orgánica, con el nombre en español: es el que usa
     * el formulario de entrega. Null si el catálogo no tiene ninguna.
     */
    private String defaultNonOrganicCertificationName() {
        return em.createNamedQuery("CertificationType.findAllActive", CertificationType.class)
                .getResultStream()
                .map(ct -> ct.getTranslations().stream()
                        .filter(t -> Language.ES.equals(t.getLanguage()))
                        .map(CertificationTypeTranslation::getName)
                        .findFirst()
                        .orElse(ct.getName()))
                .filter(StockOrderService::isNonOrganicCertificationName)
                .findFirst()
                .orElse(null);
    }

    private void calculateNetQuantity(ApiStockOrder api, StockOrder entity) {
        BigDecimal gross = api.getTotalGrossQuantity() != null ? api.getTotalGrossQuantity() : BigDecimal.ZERO;
        BigDecimal tare = api.getTare() != null ? api.getTare() : BigDecimal.ZERO;
        BigDecimal damaged = api.getDamagedWeightDeduction() != null ? api.getDamagedWeightDeduction() : BigDecimal.ZERO;
        
        BigDecimal deliveredQuantity = gross.subtract(tare);
        if (deliveredQuantity.compareTo(BigDecimal.ZERO) < 0) {
            deliveredQuantity = BigDecimal.ZERO;
        }

        if (api.getMoisturePercentage() != null && api.getMoisturePercentage().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal moistureDeduction = deliveredQuantity.multiply(api.getMoisturePercentage()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            entity.setMoistureWeightDeduction(moistureDeduction);
            BigDecimal net = deliveredQuantity.subtract(moistureDeduction).subtract(damaged);
            entity.setNetQuantity(net.compareTo(BigDecimal.ZERO) > 0 ? net : BigDecimal.ZERO);
        } else {
            entity.setMoistureWeightDeduction(BigDecimal.ZERO);
            BigDecimal net = deliveredQuantity.subtract(damaged);
            entity.setNetQuantity(net.compareTo(BigDecimal.ZERO) > 0 ? net : BigDecimal.ZERO);
        }
    }

    public void assignDeliveryReceipt(StockOrder entity, ApiStockOrder apiStockOrder) {
        if (apiStockOrder.getDeliveryReceipt() != null && !apiStockOrder.getDeliveryReceipt().isBlank()) {
            entity.setDeliveryReceipt(apiStockOrder.getDeliveryReceipt().trim());
            return;
        }
        if (entity.getDeliveryReceipt() != null && !entity.getDeliveryReceipt().isBlank()) {
            apiStockOrder.setDeliveryReceipt(entity.getDeliveryReceipt());
            return;
        }
        Company company = entity.getCompany();
        if (company == null && entity.getFacility() != null) {
            company = entity.getFacility().getCompany();
        }
        if (company != null && DeliveryReceiptTools.deliveryReceiptEnabled(company.getConfiguration())) {
            String nextSeq = generateNextDeliveryReceipt(company.getId());
            entity.setDeliveryReceipt(nextSeq);
            if (apiStockOrder != null) {
                apiStockOrder.setDeliveryReceipt(nextSeq);
            }
        }
    }

    public synchronized String generateNextDeliveryReceipt(Long companyId) {
        if (companyId == null || em == null) {
            return null;
        }
        try {
            em.flush();
            Query query = em.createNativeQuery(
                "SELECT COALESCE(MAX(CASE WHEN deliveryreceipt ~ '^[0-9]+$' THEN CAST(deliveryreceipt AS integer) ELSE 0 END), 0) " +
                "FROM stockorder WHERE company_id = :companyId AND ordertype = 'PURCHASE_ORDER'"
            );
            if (query == null) {
                return null;
            }
            query.setParameter("companyId", companyId);
            Number maxSeq = (Number) query.getSingleResult();
            int nextVal = (maxSeq != null ? maxSeq.intValue() : 0);
            if (nextVal <= 0) {
                Query countQuery = em.createNativeQuery(
                    "SELECT count(*) FROM stockorder WHERE company_id = :companyId AND ordertype = 'PURCHASE_ORDER'"
                );
                if (countQuery != null) {
                    countQuery.setParameter("companyId", companyId);
                    Number count = (Number) countQuery.getSingleResult();
                    nextVal = count != null ? count.intValue() : 0;
                }
            }
            nextVal += 1;
            return DeliveryReceiptTools.formatSequence(nextVal);
        } catch (Exception e) {
            return null;
        }
    }

    public void ensureDeliveryReceipt(StockOrder stockOrder) {
        if (stockOrder == null || stockOrder.getOrderType() != OrderType.PURCHASE_ORDER) {
            return;
        }
        if (stockOrder.getDeliveryReceipt() != null && !stockOrder.getDeliveryReceipt().isBlank()) {
            return;
        }
        Company company = stockOrder.getCompany();
        if (company == null && stockOrder.getFacility() != null) {
            company = stockOrder.getFacility().getCompany();
        }
        if (company != null && DeliveryReceiptTools.deliveryReceiptEnabled(company.getConfiguration())) {
            String computed = computeDeliveryReceiptForExistingOrder(stockOrder);
            if (computed != null) {
                stockOrder.setDeliveryReceipt(computed);
            }
        }
    }

    public String computeDeliveryReceiptForExistingOrder(StockOrder stockOrder) {
        if (stockOrder == null || stockOrder.getId() == null || em == null) {
            return null;
        }
        Company company = stockOrder.getCompany();
        if (company == null && stockOrder.getFacility() != null) {
            company = stockOrder.getFacility().getCompany();
        }
        if (company == null || company.getId() == null) {
            return null;
        }
        try {
            Query countQuery = em.createNativeQuery(
                "SELECT count(*) FROM stockorder WHERE company_id = :companyId AND ordertype = 'PURCHASE_ORDER' AND id <= :currentId"
            );
            if (countQuery == null) {
                return null;
            }
            countQuery.setParameter("companyId", company.getId());
            countQuery.setParameter("currentId", stockOrder.getId());
            Number count = (Number) countQuery.getSingleResult();
            long seq = count != null ? count.longValue() : 1;
            return DeliveryReceiptTools.formatSequence(seq);
        } catch (Exception e) {
            return null;
        }
    }

    public void calculateQuantities(ApiStockOrder apiStockOrder, StockOrder stockOrder, ProcessingOrder processingOrder, Long newInputTransactionId) throws ApiException{

        if (apiStockOrder.getOrderType() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "OrderType needs to be provided!");
        }
        if (apiStockOrder.getTotalQuantity() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Total quantity cannot be null!");
        }
        if (apiStockOrder.getFulfilledQuantity() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Fulfilled quantity cannot be null!");
        }

        BigDecimal lastUsedQuantity = (stockOrder.getFulfilledQuantity() != null && stockOrder.getAvailableQuantity() != null)
                ? stockOrder.getFulfilledQuantity().subtract(stockOrder.getAvailableQuantity())
                : null;

        stockOrder.setTotalQuantity(apiStockOrder.getTotalQuantity());

        switch (apiStockOrder.getOrderType()) {
            case PURCHASE_ORDER:
            case PROCESSING_ORDER:
            case TRANSFER_ORDER:

                stockOrder.setFulfilledQuantity(stockOrder.getTotalQuantity());

                // For new StockOrders set available quantity to total quantity
                if (stockOrder.getId() == null) {
                    stockOrder.setAvailableQuantity(stockOrder.getFulfilledQuantity());
                }

                break;

            case GENERAL_ORDER:

                // Applies only for new Quote StockOrders
                if (stockOrder.getId() == null) {
                    stockOrder.setFulfilledQuantity(apiStockOrder.getFulfilledQuantity());
                    stockOrder.setAvailableQuantity(apiStockOrder.getAvailableQuantity());
                }
        }

        // If existing entity and processing order is provided edit the quantities
        if (stockOrder.getId() != null) {
            if (processingOrder != null) {

                // Calculate quantities based on input transactions
                List<Transaction> inputTxs = processingOrder.getInputTransactions().stream().toList();
                Transaction newInputTransaction = newInputTransactionId != null ? inputTxs
                        .stream()
                        .filter(t -> t.getId().equals(newInputTransactionId)).findAny()
                        .orElse(null) : null;

                if (apiStockOrder.getOrderType() == OrderType.GENERAL_ORDER) {

                    if (!processingOrder.getTargetStockOrders().contains(stockOrder)) {

                        // Quote order is part of another StockOrder (as source)
                        stockOrder.setAvailableQuantity(stockOrder.getAvailableQuantity()
                                .subtract(calculateUsedQuantity(inputTxs, stockOrder.getId())));
                        stockOrder.setFulfilledQuantity(calculateFulfilledQuantity(inputTxs, stockOrder.getId()));

                    } else {
                        // When updating quote order itself
                        stockOrder.setFulfilledQuantity(calculateFulfilledQuantity(inputTxs, null));
                    }

                } else {

                    if (newInputTransaction != null) {

                        stockOrder.setAvailableQuantity(stockOrder.getAvailableQuantity().subtract(newInputTransaction.getOutputQuantity()));

                    } else {

                        stockOrder.setAvailableQuantity(stockOrder.getFulfilledQuantity()
                                .subtract(lastUsedQuantity != null ? lastUsedQuantity : BigDecimal.ZERO)
                                .subtract(calculateUsedQuantity(inputTxs, stockOrder.getId())));
                    }
                }

            } else if (lastUsedQuantity != null) {
                stockOrder.setAvailableQuantity(apiStockOrder.getFulfilledQuantity().subtract(lastUsedQuantity));
            }
        }

        // Calculate if the total quantity of this stock order is within the expected range
        if (processingOrder != null) {

            ProcessingAction procAction = processingOrder.getProcessingAction();
            BigDecimal expectedTotalQuantityPerUnit = procAction.getEstimatedOutputQuantityPerUnit();

            if (procAction.getType().equals(ProcessingActionType.PROCESSING) &&
                    BooleanUtils.isFalse(procAction.getRepackedOutputFinalProducts()) && expectedTotalQuantityPerUnit != null) {

                // Calculate the total input quantity (summed up input transactions from the processing order)
                List<Transaction> inputTxs = processingOrder.getInputTransactions().stream().toList();
                BigDecimal totalInputQuantity = inputTxs.stream()
                        .filter(t -> !t.getStatus().equals(TransactionStatus.CANCELED))
                        .map(Transaction::getOutputQuantity)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                BigDecimal inputUnitWeight = procAction.getInputSemiProduct().getMeasurementUnitType().getWeight();
                BigDecimal outputUnitWeight = stockOrder.getSemiProduct().getMeasurementUnitType().getWeight();

                // Calculate the input quantity normalized in the output measuring unit (important when we have different input and output measure units)
                BigDecimal totalInputQuantityNormalized = totalInputQuantity.divide(inputUnitWeight,
                        RoundingMode.HALF_UP).divide(outputUnitWeight, RoundingMode.HALF_UP);

                // Calculate the expected total output quantity
                BigDecimal totalExpectedOutQuantity = totalInputQuantityNormalized.multiply(expectedTotalQuantityPerUnit);

                // Calculate the expected total output quantity allowed range (+/- 20% of the total expected output quantity)
                BigDecimal outQuantityRangeLow = totalExpectedOutQuantity
                        .multiply(new BigDecimal("0.8"))
                        .setScale(2, RoundingMode.HALF_UP);
                BigDecimal outQuantityRangeHigh = totalExpectedOutQuantity
                        .multiply(new BigDecimal("1.2"))
                        .min(totalInputQuantityNormalized)
                        .setScale(2, RoundingMode.HALF_UP);

                // Check if the total output quantity set in the stock order is within the allowed range
                BigDecimal totalQuantity = stockOrder.getTotalQuantity();
                stockOrder.setOutQuantityNotInRange(!(totalQuantity.compareTo(outQuantityRangeLow) >= 0 &&
                        totalQuantity.compareTo(outQuantityRangeHigh) <= 0));
            } else {

                stockOrder.setOutQuantityNotInRange(null);
            }
        }

        // Validate quantities
        if (stockOrder.getAvailableQuantity() != null) {

            if (stockOrder.getAvailableQuantity().compareTo(BigDecimal.ZERO) < 0) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR, "Available quantity resulted in negative number.");
            }

            if (stockOrder.getFulfilledQuantity() != null) {
                if (stockOrder.getFulfilledQuantity().compareTo(stockOrder.getAvailableQuantity()) < 0) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "Available quantity (" + stockOrder.getAvailableQuantity()
                            + ") cannot be bigger then fulfilled quantity (" + stockOrder.getFulfilledQuantity() + ").");
                }
                if (stockOrder.getFulfilledQuantity().compareTo(stockOrder.getTotalQuantity()) > 0) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "Fulfilled quantity (" + stockOrder.getFulfilledQuantity()
                            + ") cannot be bigger then total quantity (" + stockOrder.getTotalQuantity() + ").");
                }
            }
        }

        stockOrder.setAvailable(stockOrder.getAvailableQuantity() != null && stockOrder.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0);
        stockOrder.setIsOpenOrder(stockOrder.getOrderType() == OrderType.GENERAL_ORDER && stockOrder.getTotalQuantity().compareTo(stockOrder.getFulfilledQuantity()) > 0);
    }

    @Transactional
    public void deleteStockOrder(Long id, CustomUserDetails user) throws ApiException {

        StockOrder stockOrder = fetchEntity(id, StockOrder.class);

        PermissionsUtil.checkUserIfCompanyEnrolledAndAdminOrSystemAdmin(stockOrder.getCompany().getUsers().stream().toList(), user);

        em.remove(stockOrder);
    }

    @Transactional
    public ApiStockOrder cancelStockOrder(Long id, String reason, CustomUserDetails user) throws ApiException {

        StockOrder stockOrder = fetchEntity(id, StockOrder.class);

        PermissionsUtil.checkUserIfCompanyEnrolled(stockOrder.getCompany().getUsers().stream().toList(), user);

        if (stockOrder.isCanceled()) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "Stock order is already canceled.");
        }

        // Validate consumption: if availableQuantity != fulfilledQuantity, it has been consumed in processing
        if (stockOrder.getFulfilledQuantity() != null && stockOrder.getAvailableQuantity() != null) {
            if (stockOrder.getAvailableQuantity().compareTo(stockOrder.getFulfilledQuantity()) != 0) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "Cannot cancel stock order: cacao has already been processed or consumed.");
            }
        }

        stockOrder.setStatus(StockOrderStatus.CANCELED);
        stockOrder.setAvailable(false);
        stockOrder.setAvailableQuantity(BigDecimal.ZERO);
        stockOrder.setCancellationReason(reason);
        stockOrder.setCancellationTimestamp(java.time.Instant.now());
        if (user != null && user.getUserId() != null) {
            stockOrder.setCanceledBy(em.find(User.class, user.getUserId()));
        }

        return StockOrderMapper.toApiStockOrderBase(stockOrder);
    }

    public <E> E fetchEntity(Long id, Class<E> entityClass) throws ApiException {

        E entity = Queries.get(em, entityClass, id);
        if (entity == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Invalid " + entityClass.getSimpleName() + " ID");
        }
        return entity;
    }

    private <E> E fetchEntityOrElse(Long id, Class<E> entityClass, E defaultValue) {
        E entity = Queries.get(em, entityClass, id);
        return entity == null ? defaultValue : entity;
    }

    private BigDecimal calculateBalanceForPurchaseOrder(StockOrder stockOrder) {

        if (stockOrder.getOrderType() != OrderType.PURCHASE_ORDER || stockOrder.getCost() == null)
            return null;

        List<Payment> paymentList = em.createNamedQuery("Payment.listPaymentsByPurchaseId", Payment.class)
                .setParameter("purchaseId", stockOrder.getId())
                .getResultList();

        BigDecimal balance = stockOrder.getCost();
        for (Payment payment : paymentList) {

            if (payment.getPaymentPurposeType() == PaymentPurposeType.FIRST_INSTALLMENT) {
                balance = balance.subtract(payment.getAmount());

                if (payment.getPreferredWayOfPayment() != PreferredWayOfPayment.CASH_VIA_COLLECTOR) {
                    balance = balance.subtract(payment.getAmountPaidToTheCollector());
                }
            }
        }
        return balance;
    }

    private BigDecimal calculateFulfilledQuantity(List<Transaction> inputTransactions, Long stockOrderId){
        if (inputTransactions.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return inputTransactions.stream()
                .filter(t -> !t.getStatus().equals(TransactionStatus.CANCELED))
                .filter(t -> stockOrderId == null || stockOrderId.equals(t.getSourceStockOrder().getId()))
                .map(Transaction::getInputQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal calculateUsedQuantity(List<Transaction> inputTransactions, Long stockOrderId) {

        if (stockOrderId == null || inputTransactions.isEmpty()) {
            return BigDecimal.ZERO;
        }

        return inputTransactions.stream()
                .filter(t -> t.getSourceStockOrder() != null
                        && stockOrderId.equals(t.getSourceStockOrder().getId())
                        && !t.getStatus().equals(TransactionStatus.CANCELED))
                .map(Transaction::getOutputQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void createOrUpdateEvidenceFieldValues(List<ApiStockOrderEvidenceFieldValue> apiEvidenceFieldValues, StockOrder entity) throws ApiException {

        entity.getProcessingEFValues().clear();

        for (ApiStockOrderEvidenceFieldValue apiEFV : apiEvidenceFieldValues) {

            StockOrderPEFieldValue stockOrderPEFieldValue = new StockOrderPEFieldValue();
            stockOrderPEFieldValue.setStockOrder(entity);
            stockOrderPEFieldValue.setProcessingEvidenceField(
                    procEvidenceFieldService.fetchProcessingEvidenceField(apiEFV.getEvidenceFieldId()));
            stockOrderPEFieldValue.setBooleanValue(apiEFV.getBooleanValue());
            stockOrderPEFieldValue.setStringValue(apiEFV.getStringValue());
            stockOrderPEFieldValue.setInstantValue(apiEFV.getDateValue());
            stockOrderPEFieldValue.setNumericValue(apiEFV.getNumericValue());
            stockOrderPEFieldValue.setStringValue(apiEFV.getStringValue());

            entity.getProcessingEFValues().add(stockOrderPEFieldValue);
        }
    }

    private void createOrUpdateEvidenceTypeValues(List<ApiStockOrderEvidenceTypeValue> apiEvidenceTypeValues, StockOrder entity, boolean otherEvidence) throws ApiException {

        for (ApiStockOrderEvidenceTypeValue apiETV : apiEvidenceTypeValues) {

            StockOrderPETypeValue stockOrderPETypeValue = new StockOrderPETypeValue();
            stockOrderPETypeValue.setStockOrder(entity);
            stockOrderPETypeValue.setProcessingEvidenceType(
                    procEvidenceTypeService.fetchProcessingEvidenceType(apiETV.getEvidenceTypeId()));
            stockOrderPETypeValue.setDate(apiETV.getDate());
            stockOrderPETypeValue.setDocument(fetchEntity(apiETV.getDocument().getId(), Document.class));
            stockOrderPETypeValue.setOtherEvidence(otherEvidence);

            entity.getDocumentRequirements().add(stockOrderPETypeValue);
        }
    }

    private void generateStockOrderQRCodeTag(StockOrder entity, ProcessingOrder processingOrder) {

        if (entity.getId() == null && processingOrder != null && processingOrder.getProcessingAction() != null) {
            ProcessingActionType actionType = processingOrder.getProcessingAction().getType();
            if (actionType == ProcessingActionType.GENERATE_QR_CODE) {
                entity.setQrCodeTag(UUID.randomUUID().toString());
                entity.setQrCodeTagFinalProduct(processingOrder.getProcessingAction().getQrCodeForFinalProduct());
            } else if (actionType == ProcessingActionType.FINAL_PROCESSING && StringUtils.isBlank(entity.getQrCodeTag())) {
                com.abelium.inatrace.db.entities.product.FinalProduct finalProduct = entity.getFinalProduct() != null
                        ? entity.getFinalProduct()
                        : processingOrder.getProcessingAction().getOutputFinalProduct();
                if (finalProduct != null) {
                    entity.setQrCodeTag(UUID.randomUUID().toString());
                    entity.setQrCodeTagFinalProduct(finalProduct);
                }
            }
        }
    }

    public byte[] createGeoJsonFromDeliveries(List<ApiStockOrderHistoryTimelineItem> timelineItems) throws ApiException {

        if (timelineItems == null || timelineItems.isEmpty()) {
            return new byte[0];
        }

        // Read all userCustomers from timeline items, and track requested parcelLot names per farmer
        Set<Long> customerIds = new LinkedHashSet<>();
        Map<Long, Set<String>> requestedPlotsByFarmer = new HashMap<>();
        for (ApiStockOrderHistoryTimelineItem timelineItem : timelineItems) {
            if (timelineItem == null || timelineItem.getPurchaseOrders() == null) {
                continue;
            }
            timelineItem.getPurchaseOrders().forEach(po -> {
                if (po != null && po.getProducerUserCustomer() != null && po.getProducerUserCustomer().getId() != null) {
                    Long farmerId = po.getProducerUserCustomer().getId();
                    customerIds.add(farmerId);
                    if (StringUtils.isNotBlank(po.getParcelLot())) {
                        requestedPlotsByFarmer
                                .computeIfAbsent(farmerId, k -> new LinkedHashSet<>())
                                .add(po.getParcelLot().trim().toLowerCase(Locale.ROOT));
                    }
                }
            });
        }

        if (customerIds.isEmpty()) {
            return new byte[0];
        }

        // Fetch plots and their coordinates for participating farmers
        List<Plot> plotList = em.createQuery(
                "SELECT DISTINCT p FROM Plot p LEFT JOIN FETCH p.coordinates WHERE p.farmer.id IN :customerIds",
                Plot.class)
                .setParameter("customerIds", customerIds)
                .getResultList();

        // Filter plots by parcelLot per farmer when matching plot names exist (fallback to farmer's plots for legacy records)
        Map<Long, List<Plot>> plotsByFarmer = new LinkedHashMap<>();
        for (Plot plot : plotList) {
            if (plot == null || plot.getFarmer() == null || plot.getFarmer().getId() == null) {
                continue;
            }
            plotsByFarmer.computeIfAbsent(plot.getFarmer().getId(), k -> new ArrayList<>()).add(plot);
        }

        List<Plot> selectedPlots = new ArrayList<>();
        for (Map.Entry<Long, List<Plot>> entry : plotsByFarmer.entrySet()) {
            Long farmerId = entry.getKey();
            List<Plot> farmerPlots = entry.getValue();
            Set<String> requestedNames = requestedPlotsByFarmer.get(farmerId);
            if (requestedNames != null && !requestedNames.isEmpty()) {
                List<Plot> matchingPlots = farmerPlots.stream()
                        .filter(p -> StringUtils.isNotBlank(p.getPlotName())
                                && requestedNames.contains(p.getPlotName().trim().toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
                if (!matchingPlots.isEmpty()) {
                    selectedPlots.addAll(matchingPlots);
                } else {
                    selectedPlots.addAll(farmerPlots);
                }
            } else {
                selectedPlots.addAll(farmerPlots);
            }
        }

        // Convert each selected plot into an individual EUDR TRACES-NT compliant GeoJSON Feature
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode rootFeatureCollection = mapper.createObjectNode();
        rootFeatureCollection.put("type", "FeatureCollection");

        List<ObjectNode> featureList = new ArrayList<>();
        for (Plot plot : selectedPlots) {
            if (plot.getCoordinates() == null || plot.getCoordinates().isEmpty()) {
                continue;
            }
            List<PlotCoordinate> validCoords = plot.getCoordinates().stream()
                    .filter(c -> c != null && c.getLongitude() != null && c.getLatitude() != null)
                    .collect(Collectors.toList());
            if (validCoords.isEmpty()) {
                continue;
            }

            ObjectNode feature = mapper.createObjectNode();
            feature.put("type", "Feature");

            ObjectNode geometry = mapper.createObjectNode();
            if (validCoords.size() < 3) {
                geometry.put("type", "Point");
                PlotCoordinate first = validCoords.get(0);
                List<Double> pointCoords = List.of(first.getLongitude(), first.getLatitude());
                geometry.set("coordinates", mapper.convertValue(pointCoords, JsonNode.class));
            } else {
                List<PlotCoordinate> closedRing = PlotGeometryTools.closedCounterClockwiseRing(validCoords);
                if (closedRing == null) {
                    geometry.put("type", "Point");
                    PlotCoordinate first = validCoords.get(0);
                    List<Double> pointCoords = List.of(first.getLongitude(), first.getLatitude());
                    geometry.set("coordinates", mapper.convertValue(pointCoords, JsonNode.class));
                } else {
                    geometry.put("type", "Polygon");
                    List<List<Double>> coordinatesList = new ArrayList<>();
                    for (PlotCoordinate plotCoordinate : closedRing) {
                        List<Double> cList = new ArrayList<>(2);
                        cList.add(plotCoordinate.getLongitude());
                        cList.add(plotCoordinate.getLatitude());
                        coordinatesList.add(cList);
                    }
                    geometry.set("coordinates", mapper.convertValue(List.of(coordinatesList), JsonNode.class));
                }
            }
            feature.set("geometry", geometry);

            ObjectNode properties = mapper.createObjectNode();
            String countryCode = "EC";
            if (plot.getFarmer() != null
                    && plot.getFarmer().getUserCustomerLocation() != null
                    && plot.getFarmer().getUserCustomerLocation().getAddress() != null
                    && plot.getFarmer().getUserCustomerLocation().getAddress().getCountry() != null
                    && StringUtils.isNotBlank(plot.getFarmer().getUserCustomerLocation().getAddress().getCountry().getCode())) {
                countryCode = plot.getFarmer().getUserCustomerLocation().getAddress().getCountry().getCode().trim().toUpperCase(Locale.ROOT);
            }
            String productionPlace = StringUtils.isNotBlank(plot.getPlotName())
                    ? plot.getPlotName().trim()
                    : (plot.getId() != null ? "Plot-" + plot.getId() : "Plot");
            double areaHa = plot.getSize() != null ? plot.getSize() : 0.0;

            properties.put("ProducerCountry", countryCode);
            properties.put("ProductionPlace", productionPlace);
            properties.put("Area", areaHa);
            properties.put("geoID", Optional.ofNullable(plot.getGeoId()).orElse(""));
            properties.put("plotName", Optional.ofNullable(plot.getPlotName()).orElse(""));
            feature.set("properties", properties);

            featureList.add(feature);
        }

        rootFeatureCollection.set("features", mapper.convertValue(featureList, JsonNode.class));

        try {
            return mapper.writer().writeValueAsBytes(rootFeatureCollection);
        } catch (JsonProcessingException e) {
            logger.error("Error while generating geoJson file", e);
            throw new ApiException(ApiStatus.ERROR, "Error while generating geojson file");
        }
    }

    public byte[] exportDeliveriesByCompany(CustomUserDetails authUser, Long companyId, Language language) throws IOException, ApiException {

        // Get the deliveries list (PURCHASE_ORDER stock orders)
        ApiPaginatedRequest request = new ApiPaginatedRequest();
        request.setLimit(10000);

        // Prepare the query request for deliveries
        StockOrderQueryRequest queryRequest = new StockOrderQueryRequest(
                companyId,
                null,
                null,
                null,
                null,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        List<ApiStockOrder> apiDeliveries = getStockOrderListForCompany(request, queryRequest, authUser, language).items;

        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        try (workbook) {

            // Create date cell style
            CellStyle dateCellStyle = workbook.createCellStyle();
            dateCellStyle.setDataFormat((short) 14);

            // Create Excel sheet
            Sheet sheet = workbook.createSheet(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.sheet.name", language
            ));

            // Prepare the header
            Row headerRow = sheet.createRow(0);
            headerRow.createCell(0, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.deliveryDate.label", language
            ));
            headerRow.createCell(1, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.identifier.label", language
            ));
            headerRow.createCell(2, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.farmer.label", language
            ));
            headerRow.createCell(3, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.semiProduct.label", language
            ));
            headerRow.createCell(4, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.quantity.label", language
            ));
            headerRow.createCell(5, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.totalGrossQuantity.label", language
            ));
            headerRow.createCell(6, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.tare.label", language
            ));
            headerRow.createCell(7, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.damagedWeightDeduction.label", language
            ));
            headerRow.createCell(8, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.unit.label", language
            ));
            headerRow.createCell(9, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.pricePerUnit.label", language
            ));
            headerRow.createCell(10, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.damagedPriceDeduction.label", language
            ));
            headerRow.createCell(11, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.payable.label", language
            ));
            headerRow.createCell(12, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.balance.label", language
            ));
            headerRow.createCell(13, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.currency.label", language
            ));
            headerRow.createCell(14, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                    messageSource, "export.deliveries.column.preferredWayOfPayment.label", language
            ));

            int rowNum = 1;
            for (ApiStockOrder apiDelivery : apiDeliveries) {

                Row row = sheet.createRow(rowNum++);

                // Create delivery date column
                row.createCell(0, CellType.NUMERIC).setCellValue(apiDelivery.getProductionDate());
                row.getCell(0).setCellStyle(dateCellStyle);
                // sheet.autoSizeColumn(0);

                // Create column identifier
                row.createCell(1, CellType.STRING).setCellValue(apiDelivery.getIdentifier());
                // sheet.autoSizeColumn(1);

                // Create farmer column
                row.createCell(2, CellType.STRING).setCellValue(apiDelivery.getProducerUserCustomer().getName() + " " + apiDelivery.getProducerUserCustomer().getSurname());
                // sheet.autoSizeColumn(2);

                // Create semi-product column
                row.createCell(3, CellType.STRING).setCellValue(apiDelivery.getSemiProduct().getName());
                // sheet.autoSizeColumn(3);

                // Create quantity column
                row.createCell(4, CellType.NUMERIC).setCellValue(apiDelivery.getTotalQuantity().doubleValue());
                // sheet.autoSizeColumn(4);

                // Create gross quantity column
                row.createCell(5, CellType.NUMERIC);
                if (apiDelivery.getTotalGrossQuantity() != null) {
                    row.getCell(5).setCellValue(apiDelivery.getTotalGrossQuantity().doubleValue());
                }
                // sheet.autoSizeColumn(5);

                // Create tare column
                row.createCell(6, CellType.NUMERIC);
                if (apiDelivery.getTare() != null) {
                    row.getCell(6).setCellValue(apiDelivery.getTare().doubleValue());
                }
                // sheet.autoSizeColumn(6);

                // Create damaged weight deduction column
                row.createCell(7, CellType.NUMERIC);
                if (apiDelivery.getDamagedWeightDeduction() != null) {
                    row.getCell(7).setCellValue(apiDelivery.getDamagedWeightDeduction().doubleValue());
                }
                // sheet.autoSizeColumn(7);

                // Create unit column
                row.createCell(8, CellType.STRING).setCellValue(apiDelivery.getMeasureUnitType().getLabel());
                // sheet.autoSizeColumn(8);

                // Create price per unit column
                row.createCell(9, CellType.NUMERIC);
                if (apiDelivery.getPricePerUnit() != null) {
                    row.getCell(9).setCellValue(apiDelivery.getPricePerUnit().doubleValue());
                }
                // sheet.autoSizeColumn(9);

                // Create damaged price deduction column
                row.createCell(10, CellType.NUMERIC);
                if (apiDelivery.getDamagedPriceDeduction() != null) {
                    row.getCell(10).setCellValue(apiDelivery.getDamagedPriceDeduction().doubleValue());
                }
                // sheet.autoSizeColumn(10);

                // Create payable column
                row.createCell(11, CellType.NUMERIC);
                if (apiDelivery.getCost() != null) {
                    row.getCell(11).setCellValue(apiDelivery.getCost().doubleValue());
                }
                // sheet.autoSizeColumn(11);

                // Create balance column
                row.createCell(12, CellType.NUMERIC);
                if (apiDelivery.getBalance() != null) {
                    row.getCell(12).setCellValue(apiDelivery.getBalance().doubleValue());
                }
                // sheet.autoSizeColumn(12);

                // Create currency column
                row.createCell(13, CellType.STRING).setCellValue(apiDelivery.getCurrency());
                // sheet.autoSizeColumn(13);

                // Create preferred way of payment column
                row.createCell(14, CellType.STRING).setCellValue(TranslateTools.getTranslatedValue(
                        messageSource, "export.payments.column.preferredWayOfPayment.value." + apiDelivery.getPreferredWayOfPayment().toString(), language
                ));
                // sheet.autoSizeColumn(14);
            }

            workbook.write(byteArrayOutputStream);
        } finally {
            workbook.dispose();
        }

        return byteArrayOutputStream.toByteArray();
    }

    private boolean isPolygonCounterClockwise(List<List<Double>> coordinatesList) {
        // calculate area
        double areaSum = 0.0;
        for (int i = 0; i < coordinatesList.size(); i++){
            if (i == coordinatesList.size() -1) {
                // last coordinate calc
                areaSum += (coordinatesList.get(0).get(0) - coordinatesList.get(i).get(0)) *
                        (coordinatesList.get(0).get(1) + coordinatesList.get(i).get(1));
            } else {
                areaSum += (coordinatesList.get(i + 1).get(0) - coordinatesList.get(i).get(0)) *
                        (coordinatesList.get(i + 1).get(1) + coordinatesList.get(i).get(1));
            }
        }
        // if areaSum is < 0, polygon order is counter-clockwise
        return areaSum < 0;
    }

    public ApiQuotaBalance getQuotaBalance(
            Long companyId,
            Long farmerId,
            String parcelLot,
            Long semiProductId,
            LocalDate deliveryDate,
            Long excludeStockOrderId,
            CustomUserDetails authUser,
            Language language) throws ApiException {

        Company company = Queries.get(em, Company.class, companyId);
        if (company == null) {
            throw new ApiException(ApiStatus.NOT_FOUND, "Company not found");
        }

        if (!com.abelium.inatrace.tools.DeliveryReceiptTools.quotaBalanceEnabled(company.getConfiguration())) {
            ApiQuotaBalance disabled = new ApiQuotaBalance();
            disabled.setUnit("Libra");
            disabled.setInitialQuota(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            disabled.setInitialQuotaInUnit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            disabled.setRemainingBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            disabled.setRemainingBalanceInQq(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            disabled.setTotalDelivered(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            disabled.setIsExceeded(false);
            disabled.setIsNearLimit(false);
            disabled.setAlertThresholdPercent(com.abelium.inatrace.tools.DeliveryReceiptTools.DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT);
            return disabled;
        }

        UserCustomer farmer = Queries.get(em, UserCustomer.class, farmerId);
        if (farmer == null) {
            throw new ApiException(ApiStatus.NOT_FOUND, "Farmer not found");
        }

        // 1. Determine unit & conversion factor from quintales (qq) to delivery unit.
        // Standard in Ecuador cacao: 1 quintal (qq) = 100 libras (lb) = ~45.36 kg
        BigDecimal conversionFactor = new BigDecimal("100");
        String unitLabel = "Libra";

        if (semiProductId != null) {
            try {
                com.abelium.inatrace.db.entities.codebook.SemiProduct sp = semiProductService.fetchSemiProduct(semiProductId);
                if (sp != null && sp.getMeasurementUnitType() != null) {
                    if (sp.getMeasurementUnitType().getLabel() != null) {
                        unitLabel = sp.getMeasurementUnitType().getLabel();
                    }
                    String code = sp.getMeasurementUnitType().getCode();
                    if (code != null) {
                        if (code.equalsIgnoreCase("PESOKG") || code.equalsIgnoreCase("KG")) {
                            conversionFactor = new BigDecimal("45.3592");
                        } else if (code.equalsIgnoreCase("QUINTALES") || code.equalsIgnoreCase("QQ")) {
                            conversionFactor = BigDecimal.ONE;
                        } else {
                            conversionFactor = new BigDecimal("100");
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Resolve initial quota for the parcel and/or farmer
        BigDecimal plotInitialQuotaQq = null;
        String resolvedPlotName = null;

        if (StringUtils.isNotBlank(parcelLot) && farmer.getPlots() != null) {
            String target = parcelLot.trim();
            Plot matchedPlot = null;
            for (Plot p : farmer.getPlots()) {
                if (p.getPlotName() != null && p.getPlotName().trim().equalsIgnoreCase(target)) {
                    matchedPlot = p;
                    break;
                }
            }
            if (matchedPlot == null && target.matches("\\d+")) {
                int pos = Integer.parseInt(target);
                List<Plot> sortedPlots = farmer.getPlots().stream()
                        .sorted(Comparator.comparing(Plot::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                        .collect(Collectors.toList());
                if (pos >= 1 && pos <= sortedPlots.size()) {
                    matchedPlot = sortedPlots.get(pos - 1);
                }
            }
            if (matchedPlot != null) {
                resolvedPlotName = matchedPlot.getPlotName();
                if (matchedPlot.getProductionEstimate() != null) {
                    plotInitialQuotaQq = matchedPlot.getProductionEstimate();
                }
            }
        }

        // Farmer total quota in qq
        BigDecimal farmerTotalQuotaQq = null;
        if (farmer.getFarm() != null && farmer.getFarm().getMaxProductionQuantity() != null) {
            farmerTotalQuotaQq = farmer.getFarm().getMaxProductionQuantity();
        } else if (farmer.getPlots() != null) {
            BigDecimal sumPlots = BigDecimal.ZERO;
            boolean hasAny = false;
            for (Plot p : farmer.getPlots()) {
                if (p.getProductionEstimate() != null) {
                    sumPlots = sumPlots.add(p.getProductionEstimate());
                    hasAny = true;
                }
            }
            if (hasAny) {
                farmerTotalQuotaQq = sumPlots;
            }
        }

        BigDecimal effectiveInitialQuotaQq = plotInitialQuotaQq != null ? plotInitialQuotaQq : farmerTotalQuotaQq;

        // 3. Query delivered quantities in the current cycle / year
        int cycleYear = deliveryDate != null ? deliveryDate.getYear() : LocalDate.now().getYear();
        LocalDate startDate = LocalDate.of(cycleYear, 1, 1);
        LocalDate endDate = LocalDate.of(cycleYear, 12, 31);

        // Farmer total delivered across all plots
        StringBuilder farmerHql = new StringBuilder(
                "SELECT COALESCE(SUM(COALESCE(so.netQuantity, so.totalQuantity, so.totalGrossQuantity)), 0) " +
                "FROM StockOrder so " +
                "WHERE so.producerUserCustomer.id = :farmerId " +
                "AND so.orderType = :orderType " +
                "AND so.productionDate >= :startDate AND so.productionDate <= :endDate " +
                "AND (so.status = 'ACTIVE' OR so.status IS NULL) ");
        if (excludeStockOrderId != null) {
            farmerHql.append("AND so.id != :excludeId ");
        }

        TypedQuery<BigDecimal> farmerQuery = em.createQuery(farmerHql.toString(), BigDecimal.class)
                .setParameter("farmerId", farmerId)
                .setParameter("orderType", OrderType.PURCHASE_ORDER)
                .setParameter("startDate", startDate)
                .setParameter("endDate", endDate);
        if (excludeStockOrderId != null) {
            farmerQuery.setParameter("excludeId", excludeStockOrderId);
        }
        BigDecimal farmerTotalDelivered = farmerQuery.getSingleResult();
        if (farmerTotalDelivered == null) {
            farmerTotalDelivered = BigDecimal.ZERO;
        }

        // Delivered for specific parcel
        BigDecimal parcelDelivered = BigDecimal.ZERO;
        if (StringUtils.isNotBlank(parcelLot)) {
            StringBuilder parcelHql = new StringBuilder(
                    "SELECT COALESCE(SUM(COALESCE(so.netQuantity, so.totalQuantity, so.totalGrossQuantity)), 0) " +
                    "FROM StockOrder so " +
                    "WHERE so.producerUserCustomer.id = :farmerId " +
                    "AND so.orderType = :orderType " +
                    "AND so.productionDate >= :startDate AND so.productionDate <= :endDate " +
                    "AND (so.status = 'ACTIVE' OR so.status IS NULL) " +
                    "AND LOWER(TRIM(so.parcelLot)) = :parcelLot ");
            if (excludeStockOrderId != null) {
                parcelHql.append("AND so.id != :excludeId ");
            }
            TypedQuery<BigDecimal> parcelQuery = em.createQuery(parcelHql.toString(), BigDecimal.class)
                    .setParameter("farmerId", farmerId)
                    .setParameter("orderType", OrderType.PURCHASE_ORDER)
                    .setParameter("startDate", startDate)
                    .setParameter("endDate", endDate)
                    .setParameter("parcelLot", parcelLot.trim().toLowerCase());
            if (excludeStockOrderId != null) {
                parcelQuery.setParameter("excludeId", excludeStockOrderId);
            }
            parcelDelivered = parcelQuery.getSingleResult();
            if (parcelDelivered == null) {
                parcelDelivered = BigDecimal.ZERO;
            }
        }

        BigDecimal effectiveDelivered = plotInitialQuotaQq != null ? parcelDelivered : farmerTotalDelivered;

        ApiQuotaBalance response = new ApiQuotaBalance();
        response.setUnit(unitLabel);
        response.setPlotName(resolvedPlotName);
        response.setTotalDelivered(effectiveDelivered.setScale(2, RoundingMode.HALF_UP));
        response.setFarmerTotalDelivered(farmerTotalDelivered.setScale(2, RoundingMode.HALF_UP));

        if (effectiveInitialQuotaQq != null) {
            BigDecimal initialInUnit = effectiveInitialQuotaQq.multiply(conversionFactor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal remainingInUnit = initialInUnit.subtract(effectiveDelivered).setScale(2, RoundingMode.HALF_UP);
            BigDecimal remainingInQq = remainingInUnit.divide(conversionFactor, 2, RoundingMode.HALF_UP);

            response.setInitialQuota(effectiveInitialQuotaQq.setScale(2, RoundingMode.HALF_UP));
            response.setInitialQuotaInUnit(initialInUnit);
            response.setRemainingBalance(remainingInUnit);
            response.setRemainingBalanceInQq(remainingInQq);

            boolean isExceeded = remainingInUnit.compareTo(BigDecimal.ZERO) <= 0;
            BigDecimal alertThreshold = com.abelium.inatrace.tools.DeliveryReceiptTools.getQuotaAlertThresholdPercent(company.getConfiguration());
            response.setAlertThresholdPercent(alertThreshold);
            BigDecimal remainingRatio = BigDecimal.valueOf(100).subtract(alertThreshold)
                    .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            boolean isNearLimit = !isExceeded && remainingInUnit.compareTo(initialInUnit.multiply(remainingRatio)) <= 0;

            response.setIsExceeded(isExceeded);
            response.setIsNearLimit(isNearLimit);
        } else {
            BigDecimal alertThreshold = com.abelium.inatrace.tools.DeliveryReceiptTools.getQuotaAlertThresholdPercent(company.getConfiguration());
            response.setAlertThresholdPercent(alertThreshold);
            response.setInitialQuota(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            response.setInitialQuotaInUnit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            response.setRemainingBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            response.setRemainingBalanceInQq(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            response.setIsExceeded(true);
            response.setIsNearLimit(false);
        }

        if (farmerTotalQuotaQq != null) {
            BigDecimal farmerInitialInUnit = farmerTotalQuotaQq.multiply(conversionFactor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal farmerRemainingInUnit = farmerInitialInUnit.subtract(farmerTotalDelivered).setScale(2, RoundingMode.HALF_UP);
            response.setFarmerTotalQuotaInUnit(farmerInitialInUnit);
            response.setFarmerTotalRemainingBalance(farmerRemainingInUnit);
        }

        return response;
    }

    private void validateDeliveryDateForPurchaseOrder(StockOrder entity, boolean isNewOrder, LocalDate previousProductionDate) throws ApiException {
        if (entity.getCompany() == null || DeliveryReceiptTools.allowPastDeliveryDates(entity.getCompany().getConfiguration())) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate productionDate = entity.getProductionDate();
        if (isNewOrder) {
            if (productionDate == null || !today.equals(productionDate)) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "Solo se permite registrar entregas con la fecha actual.");
            }
        } else if (!Objects.equals(productionDate, previousProductionDate) && !today.equals(productionDate)) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "Solo se permite registrar entregas con la fecha actual.");
        }
    }

    private void validateQuotaBalanceForPurchaseOrder(StockOrder entity, ApiStockOrder apiStockOrder, CustomUserDetails user) throws ApiException {
        if (entity.getCompany() == null || !com.abelium.inatrace.tools.DeliveryReceiptTools.quotaBalanceEnabled(entity.getCompany().getConfiguration())) {
            return;
        }
        if (entity.getProducerUserCustomer() == null) {
            return;
        }

        Long companyId = entity.getCompany().getId();
        Long farmerId = entity.getProducerUserCustomer().getId();
        String parcelLot = apiStockOrder != null ? apiStockOrder.getParcelLot() : entity.getParcelLot();
        Long semiProductId = entity.getSemiProduct() != null ? entity.getSemiProduct().getId() : null;
        LocalDate deliveryDate = entity.getProductionDate();
        Long excludeStockOrderId = entity.getId();

        ApiQuotaBalance balance = getQuotaBalance(companyId, farmerId, parcelLot, semiProductId, deliveryDate, excludeStockOrderId, user, null);
        if (balance == null) {
            return;
        }

        BigDecimal remaining = balance.getRemainingBalance() != null ? balance.getRemainingBalance() : BigDecimal.ZERO;
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "El agricultor no tiene saldo de cupo disponible para este año calendario.");
        }

        boolean useNetWeight = DeliveryReceiptTools.quotaBalanceUsesNetWeight(entity.getCompany().getConfiguration());
        BigDecimal currentQuantity;
        if (useNetWeight) {
            currentQuantity = entity.getNetQuantity() != null ? entity.getNetQuantity() :
                    (entity.getTotalQuantity() != null ? entity.getTotalQuantity() : entity.getTotalGrossQuantity());
        } else {
            currentQuantity = entity.getTotalGrossQuantity() != null ? entity.getTotalGrossQuantity() :
                    (entity.getNetQuantity() != null ? entity.getNetQuantity() : entity.getTotalQuantity());
        }

        if (currentQuantity != null && currentQuantity.compareTo(remaining) > 0) {
            String messagePrefix = useNetWeight
                    ? "El peso neto a entregar ("
                    : "La cantidad a entregar (";
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    messagePrefix + currentQuantity.setScale(2, RoundingMode.HALF_UP) + " " + balance.getUnit() +
                    ") supera el saldo de cupo disponible (" + remaining.setScale(2, RoundingMode.HALF_UP) + " " + balance.getUnit() + ").");
        }
    }
}
