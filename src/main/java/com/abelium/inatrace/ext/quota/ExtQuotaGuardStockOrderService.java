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
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.facility.Facility;
import com.abelium.inatrace.db.entities.processingorder.ProcessingOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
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

/**
 * Pattern P1 — Restricted 1-method {@code @Primary} guard over {@link StockOrderService}.
 * Ensures direct calls to {@code PUT /api/chain/stock-order} or {@code bulk-purchase} cannot
 * bypass annual plot quota or mandatory registered plot rules.
 */
@Lazy
@Primary
@Service
@Profile("ext")
public class ExtQuotaGuardStockOrderService extends StockOrderService {

    private final FacilityService guardFacilityService;
    private final ExtCompanySettingsService extSettingsService;
    private final ExtQuotaBalanceService extQuotaBalanceService;

    public ExtQuotaGuardStockOrderService(FacilityService facilityService,
                                          ProcessingEvidenceFieldService procEvidenceFieldService,
                                          ProcessingEvidenceTypeService procEvidenceTypeService,
                                          SemiProductService semiProductService,
                                          FinalProductService finalProductService,
                                          CurrencyService currencyService,
                                          CompanyQueries companyQueries,
                                          MessageSource messageSource,
                                          ExtCompanySettingsService extSettingsService,
                                          ExtQuotaBalanceService extQuotaBalanceService) {
        super(facilityService, procEvidenceFieldService, procEvidenceTypeService,
                semiProductService, finalProductService, currencyService, companyQueries, messageSource);
        this.guardFacilityService = facilityService;
        this.extSettingsService = extSettingsService;
        this.extQuotaBalanceService = extQuotaBalanceService;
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
            ApiExtCompanySettings settings = extSettingsService.loadSettingsInternal(companyId);

            boolean requirePlot = Boolean.FALSE.equals(settings.getParcelLotFreeText());
            boolean quotaEnabled = Boolean.TRUE.equals(settings.getEnableQuotaBalance());

            if (requirePlot || quotaEnabled) {
                String pinOrParcel = apiStockOrder.getProductionLocation() != null
                        ? apiStockOrder.getProductionLocation().getPinName()
                        : null;
                UserCustomer farmer = apiStockOrder.getProducerUserCustomer() != null
                        && apiStockOrder.getProducerUserCustomer().getId() != null
                        ? em.find(UserCustomer.class, apiStockOrder.getProducerUserCustomer().getId())
                        : null;

                Plot resolvedPlot = extQuotaBalanceService.resolveFarmerPlot(farmer, pinOrParcel, null, requirePlot);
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
                if (resolvedPlot != null) {
                    ExtStockOrder lateral = em.find(ExtStockOrder.class, saved.getId());
                    if (lateral == null) {
                        lateral = new ExtStockOrder();
                        lateral.setStockOrderId(saved.getId());
                        lateral.setPlotId(resolvedPlot.getId());
                        lateral.setParcelLot(resolvedPlot.getPlotName());
                        lateral.setQuotaYear(refDate.getYear());
                        em.persist(lateral);
                    } else {
                        lateral.setPlotId(resolvedPlot.getId());
                        lateral.setParcelLot(resolvedPlot.getPlotName());
                        lateral.setQuotaYear(refDate.getYear());
                    }
                }
                return saved;
            }
        }

        return super.createOrUpdateStockOrder(apiStockOrder, user, processingOrder, checkCompanyEnrolment);
    }
}
