package com.abelium.inatrace.ext.quota;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.security.service.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@Profile("ext")
@RequestMapping({ "/ext/stock-order/quota-balance", "/chain/stock-order/quota-balance" })
public class ExtQuotaController {

    private final ExtQuotaBalanceService quotaBalanceService;

    public ExtQuotaController(ExtQuotaBalanceService quotaBalanceService) {
        this.quotaBalanceService = quotaBalanceService;
    }

    @GetMapping
    @Operation(summary = "Compute annual plot quota balance and alert threshold status.")
    public ApiResponse<ApiExtQuotaBalance> getQuotaBalance(
            @RequestParam("companyId") Long companyId,
            @RequestParam(value = "plotId", required = false) Long plotId,
            @RequestParam(value = "farmerId", required = false) Long farmerId,
            @RequestParam(value = "parcelLot", required = false) String parcelLot,
            @RequestParam(value = "semiProductId", required = false) Long semiProductId,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "requestedQuantity", required = false) BigDecimal requestedQuantity,
            @RequestParam(value = "excludeStockOrderId", required = false) Long excludeStockOrderId,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(quotaBalanceService.queryQuotaBalance(
                companyId, plotId, farmerId, parcelLot, year, requestedQuantity, excludeStockOrderId, authUser));
    }
}
