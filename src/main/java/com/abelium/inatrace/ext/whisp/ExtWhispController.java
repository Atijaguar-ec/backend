package com.abelium.inatrace.ext.whisp;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.security.service.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping("/ext/whisp/plots")
public class ExtWhispController {

    private final ExtWhispService whispService;

    public ExtWhispController(ExtWhispService whispService) {
        this.whispService = whispService;
    }

    @GetMapping("/{plotId}/analysis")
    @Operation(summary = "Get latest EUDR Whisp deforestation analysis for a plot.")
    public ApiResponse<ApiExtWhispAnalysis> getLatestPlotAnalysis(
            @PathVariable("plotId") Long plotId,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(whispService.getLatestAnalysis(plotId, authUser));
    }

    @PostMapping("/{plotId}/analysis")
    @Operation(summary = "Validate closed WGS84 geometry and persist EUDR Whisp analysis for a plot.")
    public ApiResponse<ApiExtWhispAnalysis> analyzePlot(
            @PathVariable("plotId") Long plotId,
            @RequestBody(required = false) ApiExtWhispAnalysis request,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(whispService.recordOrEvaluatePlot(plotId, request, authUser));
    }
}
