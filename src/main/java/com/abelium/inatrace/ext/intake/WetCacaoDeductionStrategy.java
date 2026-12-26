package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Wet bean / fresh cherry deduction formula:
 * {@code delivered = gross - tare}
 * {@code moistureDeduction = round(delivered * moisturePercentage / 100, 2)}
 * {@code net = delivered - moistureDeduction - damagedWeightDeduction}
 */
@Component
@Profile("ext")
public class WetCacaoDeductionStrategy implements QualityDeductionStrategy {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public String strategyCode() {
        return "WET_BEAN";
    }

    @Override
    public BigDecimal computeNetQuantity(BigDecimal grossQuantity,
                                         BigDecimal tare,
                                         BigDecimal moisturePercentage,
                                         BigDecimal damagedWeightDeduction) throws ApiException {
        if (grossQuantity == null || grossQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "totalGrossQuantity must be greater than zero");
        }
        BigDecimal safeTare = tare != null ? tare : BigDecimal.ZERO;
        BigDecimal safeMoisture = moisturePercentage != null ? moisturePercentage : BigDecimal.ZERO;
        BigDecimal safeDamaged = damagedWeightDeduction != null ? damagedWeightDeduction : BigDecimal.ZERO;

        if (safeTare.compareTo(BigDecimal.ZERO) < 0 || safeDamaged.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "tare and damagedWeightDeduction cannot be negative");
        }
        if (safeMoisture.compareTo(BigDecimal.ZERO) < 0 || safeMoisture.compareTo(HUNDRED) >= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "moisturePercentage must be in [0, 100)");
        }

        BigDecimal delivered = grossQuantity.subtract(safeTare);
        if (delivered.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "Delivered weight (gross - tare) must be positive");
        }

        BigDecimal moistureDeduction = delivered
                .multiply(safeMoisture)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal net = delivered.subtract(moistureDeduction).subtract(safeDamaged).setScale(2, RoundingMode.HALF_UP);
        if (net.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "Net quantity after quality deductions must be positive");
        }
        return net;
    }
}
