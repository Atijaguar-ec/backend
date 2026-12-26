package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Dry grain deduction strategy: applies moisture shrinkage only above standard 7.00% equilibrium moisture.
 */
@Component
@Profile("ext")
public class DryGrainDeductionStrategy implements QualityDeductionStrategy {

    private static final BigDecimal REFERENCE_MOISTURE = new BigDecimal("7.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public String strategyCode() {
        return "DRY_GRAIN";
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

        BigDecimal delivered = grossQuantity.subtract(safeTare);
        if (delivered.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "Delivered weight (gross - tare) must be positive");
        }

        BigDecimal excessMoisture = safeMoisture.compareTo(REFERENCE_MOISTURE) > 0
                ? safeMoisture.subtract(REFERENCE_MOISTURE)
                : BigDecimal.ZERO;
        BigDecimal moistureLoss = delivered.multiply(excessMoisture).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal net = delivered.subtract(moistureLoss).subtract(safeDamaged).setScale(2, RoundingMode.HALF_UP);
        if (net.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "Net quantity after quality deductions must be positive");
        }
        return net;
    }
}
