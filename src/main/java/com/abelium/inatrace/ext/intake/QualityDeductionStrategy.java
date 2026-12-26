package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.api.errors.ApiException;

import java.math.BigDecimal;

public interface QualityDeductionStrategy {

    String strategyCode();

    BigDecimal computeNetQuantity(BigDecimal grossQuantity,
                                  BigDecimal tare,
                                  BigDecimal moisturePercentage,
                                  BigDecimal damagedWeightDeduction) throws ApiException;
}
