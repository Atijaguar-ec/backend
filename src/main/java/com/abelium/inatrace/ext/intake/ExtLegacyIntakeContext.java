package com.abelium.inatrace.ext.intake;

import java.math.BigDecimal;

/**
 * Request-scoped ThreadLocal holder populated by {@link ExtLegacyErpStockOrderFilter} when external
 * ERP/scale integrations send legacy top-level fields ({@code parcelLot}, {@code plotId},
 * {@code variety}, {@code moisturePercentage}) to {@code PUT /api/chain/stock-order}.
 */
public final class ExtLegacyIntakeContext {

    public record LegacyIntakeMetadata(
            Long plotId,
            String parcelLot,
            String varietyCode,
            BigDecimal moisturePercentage
    ) {}

    private static final ThreadLocal<LegacyIntakeMetadata> CURRENT = new ThreadLocal<>();

    private ExtLegacyIntakeContext() {}

    public static void set(LegacyIntakeMetadata metadata) {
        CURRENT.set(metadata);
    }

    public static LegacyIntakeMetadata current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
