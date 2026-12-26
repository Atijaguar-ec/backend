package com.abelium.inatrace.ext.settings;

import com.abelium.inatrace.api.ApiResponse;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.security.service.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("ext")
@RequestMapping("/ext/company")
public class ExtCompanySettingsController {

    private final ExtCompanySettingsService settingsService;

    public ExtCompanySettingsController(ExtCompanySettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping("/{id}/settings")
    @Operation(summary = "Get portable JSON extension settings for a company.")
    public ApiResponse<ApiExtCompanySettings> getCompanySettings(
            @PathVariable("id") Long companyId,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(settingsService.getSettingsForCompany(companyId, authUser));
    }

    @PutMapping("/{id}/settings")
    @Operation(summary = "Update portable JSON extension settings for a company.")
    public ApiResponse<ApiExtCompanySettings> updateCompanySettings(
            @PathVariable("id") Long companyId,
            @Valid @RequestBody ApiExtCompanySettings settings,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(settingsService.updateSettingsForCompany(companyId, settings, authUser));
    }

    @GetMapping("/{id}/plots/{plotId}/metadata")
    @Operation(summary = "Get extension metadata (production estimate, unit, administrative code) for a plot.")
    public ApiResponse<ApiExtPlotMetadata> getPlotMetadata(
            @PathVariable("id") Long companyId,
            @PathVariable("plotId") Long plotId,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(settingsService.getPlotMetadata(companyId, plotId, authUser));
    }

    @PutMapping("/{id}/plots/{plotId}/metadata")
    @Operation(summary = "Create or update extension metadata (production estimate, unit, administrative code) for a plot.")
    public ApiResponse<ApiExtPlotMetadata> upsertPlotMetadata(
            @PathVariable("id") Long companyId,
            @PathVariable("plotId") Long plotId,
            @Valid @RequestBody ApiExtPlotMetadata request,
            @AuthenticationPrincipal CustomUserDetails authUser) throws ApiException {
        return new ApiResponse<>(settingsService.upsertPlotMetadata(companyId, plotId, request, authUser));
    }
}
