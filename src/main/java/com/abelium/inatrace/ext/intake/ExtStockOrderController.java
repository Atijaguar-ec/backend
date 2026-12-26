package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping("/ext/stock-order")
public class ExtStockOrderController {

    private final ExtStockOrderFacadeService facadeService;

    public ExtStockOrderController(ExtStockOrderFacadeService facadeService) {
        this.facadeService = facadeService;
    }

    @PutMapping
    @Operation(summary = "Create or update a stock order through the transactional ext intake facade.")
    public ApiResponse<ApiExtStockOrderResponse> createOrUpdateExtStockOrder(
            @Valid @RequestBody ApiExtStockOrderRequest request,
            @AuthenticationPrincipal CustomUserDetails authUser,
            @RequestHeader(value = "language", defaultValue = "EN", required = false) Language language)
            throws ApiException {
        return new ApiResponse<>(facadeService.createOrUpdateIntake(request, authUser, language));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a stock order enriched with lateral ext metadata.")
    public ApiResponse<ApiExtStockOrderResponse> getExtStockOrder(
            @PathVariable("id") Long id,
            @AuthenticationPrincipal CustomUserDetails authUser,
            @RequestHeader(value = "language", defaultValue = "EN", required = false) Language language)
            throws ApiException {
        return new ApiResponse<>(facadeService.getExtStockOrder(id, authUser, language));
    }
}
