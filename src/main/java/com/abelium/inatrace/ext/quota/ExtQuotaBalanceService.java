package com.abelium.inatrace.ext.quota;

import com.abelium.ext.entities.ExtPlot;
import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;

@Service
@Profile("ext")
public class ExtQuotaBalanceService extends ExtBaseService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final ThreadLocal<Boolean> FACADE_PREVALIDATED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private final ExtCompanySettingsService settingsService;

    public ExtQuotaBalanceService(ExtCompanySettingsService settingsService) {
        this.settingsService = settingsService;
    }

    public void runWithPrevalidatedQuota(QuotaCheckedSupplier action) throws ApiException {
        FACADE_PREVALIDATED.set(Boolean.TRUE);
        try {
            action.execute();
        } finally {
            FACADE_PREVALIDATED.set(Boolean.FALSE);
        }
    }

    public boolean isFacadePrevalidated() {
        return Boolean.TRUE.equals(FACADE_PREVALIDATED.get());
    }

    @FunctionalInterface
    public interface QuotaCheckedSupplier {
        void execute() throws ApiException;
    }

    public Plot resolveFarmerPlot(UserCustomer farmer, String parcelLot, Long explicitPlotId, boolean requireRegisteredPlot)
            throws ApiException {
        if (farmer == null) {
            if (requireRegisteredPlot) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR, "Farmer is required when registered plot enforcement is active");
            }
            return null;
        }
        if (requireRegisteredPlot) {
            if (parcelLot == null || parcelLot.isBlank() || parcelLot.trim().matches("^\\d+$")) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "parcelLot must contain the exact registered plot name (generic numbers or empty strings are prohibited)");
            }
        }
        if (farmer.getPlots() == null || farmer.getPlots().isEmpty()) {
            if (requireRegisteredPlot) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "Farmer has no registered plots; transaction blocked");
            }
            return null;
        }

        if (explicitPlotId != null) {
            return farmer.getPlots().stream()
                    .filter(p -> explicitPlotId.equals(p.getId()))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(ApiStatus.VALIDATION_ERROR,
                            "Specified plotId does not belong to the selected farmer"));
        }

        if (parcelLot != null && !parcelLot.isBlank()) {
            Optional<Plot> byName = farmer.getPlots().stream()
                    .filter(p -> p.getPlotName() != null && p.getPlotName().trim().equalsIgnoreCase(parcelLot.trim()))
                    .findFirst();
            if (byName.isPresent()) {
                return byName.get();
            }
            if (requireRegisteredPlot) {
                throw new ApiException(ApiStatus.VALIDATION_ERROR,
                        "Registered plot '" + parcelLot + "' not found for selected farmer");
            }
        }

        if (farmer.getPlots().size() == 1) {
            return farmer.getPlots().iterator().next();
        }
        return farmer.getPlots().stream().min(Comparator.comparing(Plot::getId)).orElse(null);
    }

    public ApiExtQuotaBalance queryQuotaBalance(Long companyId,
                                                Long plotId,
                                                Integer year,
                                                BigDecimal requestedQuantity,
                                                Long excludeStockOrderId,
                                                CustomUserDetails user) throws ApiException {
        return queryQuotaBalance(companyId, plotId, null, null, year, requestedQuantity, excludeStockOrderId, user);
    }

    public ApiExtQuotaBalance queryQuotaBalance(Long companyId,
                                                Long plotId,
                                                Long farmerId,
                                                String parcelLot,
                                                Integer year,
                                                BigDecimal requestedQuantity,
                                                Long excludeStockOrderId,
                                                CustomUserDetails user) throws ApiException {
        Company company = fetchEntity(companyId, Company.class);
        PermissionsUtil.checkUserIfCompanyEnrolled(company.getUsers().stream().toList(), user);

        Plot plot;
        if (plotId != null) {
            plot = fetchEntity(plotId, Plot.class);
        } else if (farmerId != null) {
            UserCustomer farmer = fetchEntity(farmerId, UserCustomer.class);
            if (farmer.getCompany() == null || !companyId.equals(farmer.getCompany().getId())) {
                throw new ApiException(ApiStatus.UNAUTHORIZED, "Farmer does not belong to company");
            }
            plot = resolveFarmerPlot(farmer, parcelLot, null, true);
        } else {
            throw new ApiException(ApiStatus.INVALID_REQUEST,
                    "Either plotId or (farmerId and parcelLot) must be provided");
        }

        if (plot == null || plot.getFarmer() == null || plot.getFarmer().getCompany() == null
                || !companyId.equals(plot.getFarmer().getCompany().getId())) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Plot does not belong to company");
        }
        int targetYear = year != null ? year : LocalDate.now().getYear();
        BigDecimal req = requestedQuantity != null ? requestedQuantity : BigDecimal.ZERO;
        ApiExtCompanySettings settings = settingsService.loadSettingsInternal(companyId);
        return computeQuotaInternal(companyId, plot, targetYear, req, excludeStockOrderId, settings);
    }

    public ApiExtQuotaBalance enforceQuotaIfEnabled(Long companyId,
                                                    Plot plot,
                                                    int quotaYear,
                                                    BigDecimal requestedNetQuantity,
                                                    Long excludeStockOrderId,
                                                    ApiExtCompanySettings settings) throws ApiException {
        if (!Boolean.TRUE.equals(settings.getEnableQuotaBalance())) {
            ApiExtQuotaBalance disabled = new ApiExtQuotaBalance();
            disabled.setQuotaEnabled(false);
            disabled.setYear(quotaYear);
            if (plot != null) {
                disabled.setPlotId(plot.getId());
                disabled.setParcelLot(plot.getPlotName());
            }
            return disabled;
        }
        if (plot == null) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "A registered farmer plot is required when annual quota balance control is enabled");
        }
        ApiExtQuotaBalance status = computeQuotaInternal(
                companyId, plot, quotaYear, requestedNetQuantity, excludeStockOrderId, settings);
        if (status.isExceeded()) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    String.format("Annual quota exceeded for plot '%s' in %d: remaining=%s, requested=%s",
                            plot.getPlotName(), quotaYear, status.getRemainingBalance(), requestedNetQuantity));
        }
        return status;
    }

    private ApiExtQuotaBalance computeQuotaInternal(Long companyId,
                                                    Plot plot,
                                                    int quotaYear,
                                                    BigDecimal requestedQuantity,
                                                    Long excludeStockOrderId,
                                                    ApiExtCompanySettings settings) {
        BigDecimal factor = settings.getEstimateToOrderUnitFactor() != null
                ? settings.getEstimateToOrderUnitFactor()
                : HUNDRED;
        int threshold = settings.getQuotaAlertThresholdPercent() != null
                ? settings.getQuotaAlertThresholdPercent()
                : 80;

        ExtPlot extPlot = em.find(ExtPlot.class, plot.getId());
        BigDecimal estimate = extPlot != null && extPlot.getProductionEstimate() != null
                ? extPlot.getProductionEstimate()
                : BigDecimal.ZERO;
        BigDecimal maxAllowed = estimate.multiply(factor).setScale(2, RoundingMode.HALF_UP);

        String jpql = "SELECT COALESCE(SUM(so.totalQuantity), 0) "
                + "FROM StockOrder so, ExtStockOrder eso "
                + "WHERE eso.stockOrderId = so.id "
                + "AND so.company.id = :companyId "
                + "AND so.orderType = :orderType "
                + "AND eso.plotId = :plotId "
                + "AND eso.quotaYear = :quotaYear "
                + "AND eso.canceledAt IS NULL "
                + "AND (so.isAvailable IS NULL OR so.isAvailable = true)";
        if (excludeStockOrderId != null) {
            jpql += " AND so.id <> :excludeId";
        }

        TypedQuery<BigDecimal> query = em.createQuery(jpql, BigDecimal.class)
                .setParameter("companyId", companyId)
                .setParameter("orderType", OrderType.PURCHASE_ORDER)
                .setParameter("plotId", plot.getId())
                .setParameter("quotaYear", quotaYear);
        if (excludeStockOrderId != null) {
            query.setParameter("excludeId", excludeStockOrderId);
        }

        BigDecimal delivered = Optional.ofNullable(query.getSingleResult()).orElse(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal remaining = maxAllowed.subtract(delivered).setScale(2, RoundingMode.HALF_UP);
        BigDecimal req = requestedQuantity != null ? requestedQuantity : BigDecimal.ZERO;
        BigDecimal projected = delivered.add(req);

        BigDecimal usedPercent = maxAllowed.compareTo(BigDecimal.ZERO) > 0
                ? projected.multiply(HUNDRED).divide(maxAllowed, 2, RoundingMode.HALF_UP)
                : (req.compareTo(BigDecimal.ZERO) > 0 ? HUNDRED : BigDecimal.ZERO);

        boolean exceeded = remaining.compareTo(BigDecimal.ZERO) <= 0 || req.compareTo(remaining) > 0;
        boolean nearLimit = !exceeded && usedPercent.compareTo(BigDecimal.valueOf(threshold)) >= 0;

        ApiExtQuotaBalance out = new ApiExtQuotaBalance();
        out.setPlotId(plot.getId());
        out.setParcelLot(plot.getPlotName());
        out.setYear(quotaYear);
        out.setQuotaEnabled(Boolean.TRUE.equals(settings.getEnableQuotaBalance()));
        out.setMaxAllowedQuantity(maxAllowed);
        out.setDeliveredQuantity(delivered);
        out.setRequestedQuantity(req);
        out.setRemainingBalance(remaining);
        out.setProjectedUsedPercent(usedPercent);
        out.setAlertThresholdPercent(threshold);
        out.setNearLimit(nearLimit);
        out.setExceeded(exceeded);
        return out;
    }
}
