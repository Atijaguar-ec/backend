package com.abelium.inatrace.ext.intake;

import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.components.facility.FacilityService;
import com.abelium.inatrace.components.stockorder.StockOrderService;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrderLocation;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.ext.quota.ApiExtQuotaBalance;
import com.abelium.inatrace.ext.quota.ExtQuotaBalanceService;
import com.abelium.inatrace.ext.receipt.ExtDeliveryReceiptService;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Profile("ext")
public class ExtStockOrderFacadeService extends ExtBaseService {

    private final StockOrderService stockOrderService;
    private final FacilityService facilityService;
    private final ExtCompanySettingsService settingsService;
    private final ExtQuotaBalanceService quotaBalanceService;
    private final ExtDeliveryReceiptService receiptService;
    private final Map<String, QualityDeductionStrategy> strategies;

    public ExtStockOrderFacadeService(StockOrderService stockOrderService,
                                      FacilityService facilityService,
                                      ExtCompanySettingsService settingsService,
                                      ExtQuotaBalanceService quotaBalanceService,
                                      ExtDeliveryReceiptService receiptService,
                                      List<QualityDeductionStrategy> strategyList) {
        this.stockOrderService = stockOrderService;
        this.facilityService = facilityService;
        this.settingsService = settingsService;
        this.quotaBalanceService = quotaBalanceService;
        this.receiptService = receiptService;
        this.strategies = strategyList.stream()
                .collect(Collectors.toMap(s -> s.strategyCode().toUpperCase(), Function.identity()));
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtStockOrderResponse createOrUpdateIntake(ApiExtStockOrderRequest request,
                                                         CustomUserDetails user,
                                                         Language language) throws ApiException {
        if (request == null || request.getStockOrder() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "stockOrder payload is required");
        }
        ApiStockOrder apiOrder = request.getStockOrder();
        if (apiOrder.getOrderType() == null) {
            apiOrder.setOrderType(OrderType.PURCHASE_ORDER);
        }
        if (apiOrder.getFacility() == null || apiOrder.getFacility().getId() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Facility ID is required");
        }

        Facility facility = facilityService.fetchFacility(apiOrder.getFacility().getId());
        Long companyId = facility.getCompany().getId();
        ApiExtCompanySettings settings = settingsService.loadSettingsInternal(companyId);

        LocalDate today = LocalDate.now();
        if (Boolean.TRUE.equals(settings.getLockDeliveryDateToToday())) {
            if (apiOrder.getDeliveryTime() != null && !today.equals(apiOrder.getDeliveryTime())) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "Delivery date is locked to today (" + today + ") by company policy");
            }
            apiOrder.setDeliveryTime(today);
            if (apiOrder.getProductionDate() == null) {
                apiOrder.setProductionDate(today);
            }
        } else {
            if (apiOrder.getDeliveryTime() == null) {
                apiOrder.setDeliveryTime(today);
            }
            if (apiOrder.getProductionDate() == null) {
                apiOrder.setProductionDate(apiOrder.getDeliveryTime());
            }
        }

        boolean requireRegisteredPlot = Boolean.FALSE.equals(settings.getParcelLotFreeText());
        UserCustomer farmer = apiOrder.getProducerUserCustomer() != null
                && apiOrder.getProducerUserCustomer().getId() != null
                ? fetchEntity(apiOrder.getProducerUserCustomer().getId(), UserCustomer.class)
                : null;
        Plot resolvedPlot = quotaBalanceService.resolveFarmerPlot(
                farmer, request.getParcelLot(), request.getPlotId(), requireRegisteredPlot);

        String effectiveParcelLot = resolvedPlot != null ? resolvedPlot.getPlotName() : request.getParcelLot();
        if (effectiveParcelLot != null && !effectiveParcelLot.isBlank()) {
            ApiStockOrderLocation loc = apiOrder.getProductionLocation() != null
                    ? apiOrder.getProductionLocation()
                    : new ApiStockOrderLocation();
            loc.setPinName(effectiveParcelLot);
            apiOrder.setProductionLocation(loc);
        }

        // Compute net quantity via selected QualityDeductionStrategy when gross quantity is supplied
        if (apiOrder.getTotalGrossQuantity() != null) {
            String code = settings.getQualityDeductionStrategy() != null
                    ? settings.getQualityDeductionStrategy().toUpperCase()
                    : "WET_BEAN";
            if (!"NONE".equals(code)) {
                QualityDeductionStrategy strategy = strategies.get(code);
                if (strategy == null) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "Unsupported qualityDeductionStrategy: " + code);
                }
                BigDecimal netQty = strategy.computeNetQuantity(
                        apiOrder.getTotalGrossQuantity(),
                        apiOrder.getTare(),
                        request.getMoisturePercentage(),
                        apiOrder.getDamagedWeightDeduction());
                BigDecimal safeTare = apiOrder.getTare() != null ? apiOrder.getTare() : BigDecimal.ZERO;
                BigDecimal combinedDeduction = apiOrder.getTotalGrossQuantity()
                        .subtract(safeTare)
                        .subtract(netQty)
                        .setScale(2, RoundingMode.HALF_UP);
                apiOrder.setDamagedWeightDeduction(combinedDeduction);
                apiOrder.setTotalQuantity(netQty);
                apiOrder.setFulfilledQuantity(netQty);
                if (apiOrder.getId() == null || apiOrder.getAvailableQuantity() == null) {
                    apiOrder.setAvailableQuantity(netQty);
                }
            }
        }

        if (apiOrder.getPricePerUnit() != null && apiOrder.getTotalQuantity() != null) {
            BigDecimal cost = apiOrder.getTotalQuantity()
                    .multiply(apiOrder.getPricePerUnit())
                    .setScale(2, RoundingMode.HALF_UP);
            apiOrder.setCost(cost);
            BigDecimal paid = apiOrder.getPaid() != null ? apiOrder.getPaid() : BigDecimal.ZERO;
            apiOrder.setBalance(cost.subtract(paid).setScale(2, RoundingMode.HALF_UP));
        }

        int quotaYear = apiOrder.getProductionDate().getYear();
        ApiExtQuotaBalance quotaStatus = quotaBalanceService.enforceQuotaIfEnabled(
                companyId,
                resolvedPlot,
                quotaYear,
                apiOrder.getTotalQuantity() != null ? apiOrder.getTotalQuantity() : BigDecimal.ZERO,
                apiOrder.getId(),
                settings);

        final Long[] savedIdHolder = new Long[1];
        quotaBalanceService.runWithPrevalidatedQuota(() -> {
            ApiBaseEntity saved = stockOrderService.createOrUpdateStockOrder(apiOrder, user, null);
            savedIdHolder[0] = saved.getId();
        });
        Long savedId = savedIdHolder[0];

        ExtStockOrder extOrder = em.find(ExtStockOrder.class, savedId);
        boolean isNewLateral = (extOrder == null);
        if (isNewLateral) {
            extOrder = new ExtStockOrder();
            extOrder.setStockOrderId(savedId);
        }
        extOrder.setPlotId(resolvedPlot != null ? resolvedPlot.getId() : request.getPlotId());
        extOrder.setParcelLot(effectiveParcelLot);
        extOrder.setMoisturePercentage(request.getMoisturePercentage());
        extOrder.setVarietyCode(request.getVarietyCode());
        extOrder.setQuotaYear(quotaYear);

        if (Boolean.TRUE.equals(settings.getEnableDeliveryReceipt())
                && (extOrder.getReceiptNumber() == null || extOrder.getReceiptNumber().isBlank())) {
            String prefix = settings.getReceiptPrefix() != null && !settings.getReceiptPrefix().isBlank()
                    ? settings.getReceiptPrefix()
                    : "REC";
            extOrder.setReceiptNumber(receiptService.allocateNextReceiptNumber(companyId, quotaYear, prefix));
        }
        if (isNewLateral) {
            em.persist(extOrder);
        }
        em.flush();

        ApiExtStockOrderResponse response = buildResponse(savedId, user, language);
        response.setQuotaStatus(quotaStatus);
        return response;
    }

    public ApiExtStockOrderResponse getExtStockOrder(Long id, CustomUserDetails user, Language language)
            throws ApiException {
        return buildResponse(id, user, language);
    }

    private ApiExtStockOrderResponse buildResponse(Long stockOrderId, CustomUserDetails user, Language language)
            throws ApiException {
        ApiStockOrder coreDto = stockOrderService.getStockOrder(stockOrderId, user, language, false);
        ExtStockOrder lateral = em.find(ExtStockOrder.class, stockOrderId);

        ApiExtStockOrderResponse out = new ApiExtStockOrderResponse();
        out.setId(stockOrderId);
        out.setStockOrder(coreDto);
        if (lateral != null) {
            out.setPlotId(lateral.getPlotId());
            out.setParcelLot(lateral.getParcelLot());
            out.setMoisturePercentage(lateral.getMoisturePercentage());
            out.setVarietyCode(lateral.getVarietyCode());
            out.setReceiptNumber(lateral.getReceiptNumber());
            out.setQuotaYear(lateral.getQuotaYear());
            out.setCanceled(lateral.getCanceledAt() != null);
            out.setCanceledAt(lateral.getCanceledAt());
            out.setCancellationReason(lateral.getCancellationReason());
        }
        return out;
    }
}
