package com.abelium.inatrace.ext.traceability;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.processingorder.api.ApiProcessingOrder;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping("/ext/traceability")
public class ExtProcessingSyncController {

    private final ExtProcessingSyncService syncService;

    public ExtProcessingSyncController(ExtProcessingSyncService syncService) {
        this.syncService = syncService;
    }

    @PostMapping("/processing-sync")
    @Operation(summary = "Idempotently synchronize an external plant processing order into core traceability.")
    public ApiResponse<ApiExtProcessingSyncResponse> syncProcessingOrder(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody ApiProcessingOrder request,
            @AuthenticationPrincipal CustomUserDetails authUser,
            @RequestHeader(value = "language", defaultValue = "EN", required = false) Language language)
            throws ApiException {
        return new ApiResponse<>(syncService.syncProcessingOrder(idempotencyKey, request, authUser, language));
    }

    @PostMapping("/semi-product-sync")
    @Operation(summary = "Idempotently register a catalog semi-product and link it to company value chains and action.")
    public ApiResponse<ApiExtSemiProductSyncResponse> syncSemiProduct(
            @Valid @RequestBody ApiExtSemiProductSyncRequest request,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(syncService.syncSemiProduct(request, authUser));
    }

    @PostMapping("/stock-order-adjust")
    @Operation(summary = "Adjust quantity of a processing StockOrder sub-lot via audited Hibernate persistence.")
    public ApiResponse<ApiExtStockOrderAdjustResponse> adjustProcessingStockOrder(
            @Valid @RequestBody ApiExtStockOrderAdjustRequest request,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(syncService.adjustProcessingStockOrder(request, authUser));
    }

    @PostMapping("/stock-order-void")
    @Operation(summary = "Void all processing StockOrder sub-lots derived from a base lot and record cancellation.")
    public ApiResponse<ApiExtStockOrderVoidResponse> voidProcessingStockOrders(
            @Valid @RequestBody ApiExtStockOrderVoidRequest request,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(syncService.voidProcessingStockOrders(request, authUser));
    }
}
