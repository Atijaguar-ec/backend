package com.abelium.inatrace.ext.receipt;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping({ "/public/ext/delivery-receipt", "/public/delivery-receipt" })
public class ExtPublicDeliveryReceiptController {

    private final ExtDeliveryReceiptService receiptService;

    public ExtPublicDeliveryReceiptController(ExtDeliveryReceiptService receiptService) {
        this.receiptService = receiptService;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get sanitized public delivery receipt by QR code ID without login.")
    public ApiResponse<ApiPublicDeliveryReceipt> getPublicDeliveryReceipt(@PathVariable("id") Long id)
            throws ApiException {
        return new ApiResponse<>(receiptService.getPublicReceipt(id));
    }
}
