package com.abelium.inatrace.ext.cancellation;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.intake.ApiExtStockOrderResponse;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping({ "/ext/stock-order", "/chain/stock-order" })
public class ExtStockOrderCancellationController {

    private final ExtStockOrderCancellationService cancellationService;

    public ExtStockOrderCancellationController(ExtStockOrderCancellationService cancellationService) {
        this.cancellationService = cancellationService;
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an unprocessed stock order and restore its annual plot quota balance.")
    public ApiResponse<ApiExtStockOrderResponse> cancelStockOrder(
            @PathVariable("id") Long id,
            @Valid @RequestBody ApiExtCancellationRequest request,
            @AuthenticationPrincipal CustomUserDetails authUser,
            @RequestHeader(value = "language", defaultValue = "EN", required = false) Language language)
            throws ApiException {
        return new ApiResponse<>(cancellationService.cancelStockOrder(id, request, authUser, language));
    }
}
