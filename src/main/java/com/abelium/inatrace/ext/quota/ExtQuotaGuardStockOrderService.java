package com.abelium.inatrace.ext.quota;

import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.codebook.processing_evidence_type.ProcessingEvidenceTypeService;
import com.abelium.inatrace.components.codebook.processingevidencefield.ProcessingEvidenceFieldService;
import com.abelium.inatrace.components.codebook.semiproduct.SemiProductService;
import com.abelium.inatrace.components.company.CompanyQueries;
import com.abelium.inatrace.components.currencies.CurrencyService;
import com.abelium.inatrace.components.facility.FacilityService;
import com.abelium.inatrace.components.product.FinalProductService;
import com.abelium.inatrace.components.stockorder.StockOrderService;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrderLocation;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.processingorder.ProcessingOrder;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.ext.intake.ExtLegacyIntakeContext;
import com.abelium.inatrace.ext.receipt.ExtDeliveryReceiptService;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import jakarta.transaction.Transactional;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Pattern P1 — Restricted 1-method {@code @Primary} guard over {@link StockOrderService}.
 * Ensures direct calls to {@code PUT /api/chain/stock-order} (including Fortaleza del Valle ERP/scale
 * integration payloads with root {@code parcelLot}, {@code variety} and {@code comments} fiscal key)
 * enforce mandatory registered plots, annual plot quota, ERP fiscal idempotency and sequential receipts.
 */
@Lazy
@Primary
@Service
@Profile("ext")
public class ExtQuotaGuardStockOrderService extends StockOrderService {

    private final FacilityService guardFacilityService;
    private final ExtCompanySettingsService extSettingsService;
    private final ExtQuotaBalanceService extQuotaBalanceService;
    private final ExtDeliveryReceiptService extReceiptService;

    public ExtQuotaGuardStockOrderService(FacilityService facilityService,
                                          ProcessingEvidenceFieldService procEvidenceFieldService,
                                          ProcessingEvidenceTypeService procEvidenceTypeService,
                                          SemiProductService semiProductService,
                                          FinalProductService finalProductService,
                                          CurrencyService currencyService,
                                          CompanyQueries companyQueries,
                                          MessageSource messageSource,
                                          ExtCompanySettingsService extSettingsService,
                                          ExtQuotaBalanceService extQuotaBalanceService,
                                          ExtDeliveryReceiptService extReceiptService) {
        super(facilityService, procEvidenceFieldService, procEvidenceTypeService,
                semiProductService, finalProductService, currencyService, companyQueries, messageSource);
        this.guardFacilityService = facilityService;
        this.extSettingsService = extSettingsService;
        this.extQuotaBalanceService = extQuotaBalanceService;
        this.extReceiptService = extReceiptService;
    }

    @Override
    @Transactional
    public ApiBaseEntity createOrUpdateStockOrder(ApiStockOrder apiStockOrder,
                                                  CustomUserDetails user,
                                                  ProcessingOrder processingOrder,
                                                  boolean checkCompanyEnrolment) throws ApiException {
        if (!extQuotaBalanceService.isFacadePrevalidated()
                && apiStockOrder != null
                && apiStockOrder.getOrderType() == OrderType.PURCHASE_ORDER
                && apiStockOrder.getFacility() != null
                && apiStockOrder.getFacility().getId() != null) {

            Facility facility = guardFacilityService.fetchFacility(apiStockOrder.getFacility().getId());
            Long companyId = facility.getCompany().getId();

            // 1) ERP Fiscal Key Idempotency (LC:...|CA:...|ERP:...): avoid duplicate weighing on retries
            if (apiStockOrder.getId() == null
                    && apiStockOrder.getComments() != null
                    && apiStockOrder.getComments().contains("ERP:")) {
                String canonicalComments = apiStockOrder.getComments().trim();
                List<StockOrder> existing = em.createQuery(
                                "SELECT so FROM StockOrder so LEFT JOIN ExtStockOrder eso ON eso.stockOrderId = so.id "
                                        + "WHERE so.company.id = :companyId "
                                        + "AND so.orderType = :orderType "
                                        + "AND so.comments = :comments "
                                        + "AND eso.canceledAt IS NULL "
                                        + "AND (so.isAvailable IS NULL OR so.isAvailable = true)",
                                StockOrder.class)
                        .setParameter("companyId", companyId)
                        .setParameter("orderType", OrderType.PURCHASE_ORDER)
                        .setParameter("comments", canonicalComments)
                        .setMaxResults(1)
                        .getResultList();
                if (!existing.isEmpty()) {
                    ApiBaseEntity replay = new ApiBaseEntity();
                    replay.setId(existing.get(0).getId());
                    return replay;
                }
            }

            ApiExtCompanySettings settings = extSettingsService.loadSettingsInternal(companyId);
            ExtLegacyIntakeContext.LegacyIntakeMetadata legacyMeta = ExtLegacyIntakeContext.current();

            LocalDate today = LocalDate.now();
            if (Boolean.TRUE.equals(settings.getLockDeliveryDateToToday())) {
                if (apiStockOrder.getDeliveryTime() != null && !today.equals(apiStockOrder.getDeliveryTime())) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR,
                            "Delivery date is locked to today (" + today + ") by company policy");
                }
                apiStockOrder.setDeliveryTime(today);
                if (apiStockOrder.getProductionDate() == null) {
                    apiStockOrder.setProductionDate(today);
                }
            }

            boolean requirePlot = Boolean.FALSE.equals(settings.getParcelLotFreeText());
            boolean quotaEnabled = Boolean.TRUE.equals(settings.getEnableQuotaBalance());
            boolean hasLegacyMeta = legacyMeta != null;
            boolean receiptEnabled = Boolean.TRUE.equals(settings.getEnableDeliveryReceipt());

            if (requirePlot || quotaEnabled || hasLegacyMeta || receiptEnabled) {
                String pinOrParcel = legacyMeta != null && legacyMeta.parcelLot() != null
                        ? legacyMeta.parcelLot()
                        : (apiStockOrder.getProductionLocation() != null
                                ? apiStockOrder.getProductionLocation().getPinName()
                                : null);
                Long explicitPlotId = legacyMeta != null ? legacyMeta.plotId() : null;

                UserCustomer farmer = apiStockOrder.getProducerUserCustomer() != null
                        && apiStockOrder.getProducerUserCustomer().getId() != null
                        ? em.find(UserCustomer.class, apiStockOrder.getProducerUserCustomer().getId())
                        : null;

                Plot resolvedPlot = extQuotaBalanceService.resolveFarmerPlot(
                        farmer, pinOrParcel, explicitPlotId, requirePlot);
                String effectiveParcelLot = resolvedPlot != null ? resolvedPlot.getPlotName() : pinOrParcel;
                if (effectiveParcelLot != null && !effectiveParcelLot.isBlank()) {
                    ApiStockOrderLocation loc = apiStockOrder.getProductionLocation() != null
                            ? apiStockOrder.getProductionLocation()
                            : new ApiStockOrderLocation();
                    loc.setPinName(effectiveParcelLot);
                    apiStockOrder.setProductionLocation(loc);
                }

                LocalDate refDate = apiStockOrder.getProductionDate() != null
                        ? apiStockOrder.getProductionDate()
                        : (apiStockOrder.getDeliveryTime() != null ? apiStockOrder.getDeliveryTime() : LocalDate.now());
                BigDecimal requestedQty = apiStockOrder.getTotalQuantity() != null
                        ? apiStockOrder.getTotalQuantity()
                        : (apiStockOrder.getFulfilledQuantity() != null ? apiStockOrder.getFulfilledQuantity() : BigDecimal.ZERO);

                if (quotaEnabled && requestedQty.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ApiException(ApiStatus.VALIDATION_ERROR, "totalQuantity must be positive when quota control is enabled");
                }

                extQuotaBalanceService.enforceQuotaIfEnabled(
                        companyId, resolvedPlot, refDate.getYear(), requestedQty, apiStockOrder.getId(), settings);

                ApiBaseEntity saved = super.createOrUpdateStockOrder(apiStockOrder, user, processingOrder, checkCompanyEnrolment);

                ExtStockOrder lateral = em.find(ExtStockOrder.class, saved.getId());
                boolean isNewLateral = (lateral == null);
                if (isNewLateral) {
                    lateral = new ExtStockOrder();
                    lateral.setStockOrderId(saved.getId());
                }
                if (resolvedPlot != null || explicitPlotId != null) {
                    lateral.setPlotId(resolvedPlot != null ? resolvedPlot.getId() : explicitPlotId);
                }
                if (effectiveParcelLot != null && !effectiveParcelLot.isBlank()) {
                    lateral.setParcelLot(effectiveParcelLot);
                }
                if (legacyMeta != null && legacyMeta.varietyCode() != null) {
                    lateral.setVarietyCode(legacyMeta.varietyCode());
                }
                if (legacyMeta != null && legacyMeta.moisturePercentage() != null) {
                    lateral.setMoisturePercentage(legacyMeta.moisturePercentage());
                }
                lateral.setQuotaYear(refDate.getYear());

                if (receiptEnabled && (lateral.getReceiptNumber() == null || lateral.getReceiptNumber().isBlank())) {
                    String prefix = settings.getReceiptPrefix() != null && !settings.getReceiptPrefix().isBlank()
                            ? settings.getReceiptPrefix()
                            : "REC";
                    lateral.setReceiptNumber(extReceiptService.allocateNextReceiptNumber(companyId, refDate.getYear(), prefix));
                }

                if (isNewLateral) {
                    em.persist(lateral);
                }
                return saved;
            }
        }

        return super.createOrUpdateStockOrder(apiStockOrder, user, processingOrder, checkCompanyEnrolment);
    }
}
