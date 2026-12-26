package com.abelium.inatrace.ext.settings;

import com.abelium.ext.entities.ExtCompanySettings;
import com.abelium.ext.entities.ExtPlot;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import com.abelium.inatrace.types.CompanyUserRole;
import com.abelium.inatrace.types.UserRole;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Profile("ext")
public class ExtCompanySettingsService extends ExtBaseService {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public ApiExtCompanySettings getSettingsForCompany(Long companyId, CustomUserDetails user) throws ApiException {
        Company company = fetchEntity(companyId, Company.class);
        checkReadAccess(company, user);
        return loadSettingsInternal(companyId);
    }

    public ApiExtCompanySettings loadSettingsInternal(Long companyId) {
        ExtCompanySettings row = em.find(ExtCompanySettings.class, companyId);
        if (row == null || row.getSettings() == null || row.getSettings().isBlank()) {
            return new ApiExtCompanySettings();
        }
        try {
            return objectMapper.readValue(row.getSettings(), ApiExtCompanySettings.class);
        } catch (Exception e) {
            return new ApiExtCompanySettings();
        }
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtCompanySettings updateSettingsForCompany(Long companyId,
                                                          ApiExtCompanySettings incoming,
                                                          CustomUserDetails user) throws ApiException {
        Company company = fetchEntity(companyId, Company.class);
        checkAdminWriteAccess(company, user);

        if (incoming.getQuotaAlertThresholdPercent() != null
                && (incoming.getQuotaAlertThresholdPercent() < 1 || incoming.getQuotaAlertThresholdPercent() > 100)) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "quotaAlertThresholdPercent must be between 1 and 100");
        }
        if (incoming.getEstimateToOrderUnitFactor() != null
                && incoming.getEstimateToOrderUnitFactor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "estimateToOrderUnitFactor must be positive");
        }

        ExtCompanySettings entity = em.find(ExtCompanySettings.class, companyId);
        ObjectNode mergedNode = objectMapper.createObjectNode();
        if (entity != null && entity.getSettings() != null && !entity.getSettings().isBlank()) {
            JsonNode existing = objectMapper.readTree(entity.getSettings());
            if (existing != null && existing.isObject()) {
                mergedNode.setAll((ObjectNode) existing);
            }
        }
        JsonNode incomingNode = objectMapper.valueToTree(incoming);
        if (incomingNode != null && incomingNode.isObject()) {
            mergedNode.setAll((ObjectNode) incomingNode);
        }
        if (incoming.getAdditionalProperties() != null && !incoming.getAdditionalProperties().isEmpty()) {
            Map<String, Object> extras = new LinkedHashMap<>(incoming.getAdditionalProperties());
            extras.forEach((k, v) -> mergedNode.set(k, objectMapper.valueToTree(v)));
        }

        if (entity == null) {
            entity = new ExtCompanySettings();
            entity.setCompanyId(companyId);
            entity.setSettings(objectMapper.writeValueAsString(mergedNode));
            entity.setUpdatedAt(Instant.now());
            em.persist(entity);
        } else {
            entity.setSettings(objectMapper.writeValueAsString(mergedNode));
            entity.setUpdatedAt(Instant.now());
        }

        ApiExtCompanySettings result = objectMapper.treeToValue(mergedNode, ApiExtCompanySettings.class);
        Map<String, Object> rawMap = objectMapper.convertValue(mergedNode, new TypeReference<>() {});
        result.setAdditionalProperties(rawMap);
        return result;
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtPlotMetadata upsertPlotMetadata(Long companyId,
                                                 Long plotId,
                                                 ApiExtPlotMetadata request,
                                                 CustomUserDetails user) throws ApiException {
        Company company = fetchEntity(companyId, Company.class);
        PermissionsUtil.checkUserIfCompanyEnrolled(company.getUsers().stream().toList(), user);

        Plot plot = fetchEntity(plotId, Plot.class);
        if (plot.getFarmer() == null || plot.getFarmer().getCompany() == null
                || !companyId.equals(plot.getFarmer().getCompany().getId())) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Plot does not belong to the specified company");
        }
        if (request.getProductionEstimate() != null && request.getProductionEstimate().compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR, "productionEstimate cannot be negative");
        }

        ExtPlot extPlot = em.find(ExtPlot.class, plotId);
        if (extPlot == null) {
            extPlot = new ExtPlot();
            extPlot.setPlotId(plotId);
            applyPlotMetadata(extPlot, request);
            em.persist(extPlot);
        } else {
            applyPlotMetadata(extPlot, request);
        }

        ApiExtPlotMetadata out = new ApiExtPlotMetadata();
        out.setPlotId(plotId);
        out.setProductionEstimate(extPlot.getProductionEstimate());
        out.setEstimateUnit(extPlot.getEstimateUnit());
        out.setDpaCode(extPlot.getDpaCode());
        return out;
    }

    public ApiExtPlotMetadata getPlotMetadata(Long companyId, Long plotId, CustomUserDetails user) throws ApiException {
        Company company = fetchEntity(companyId, Company.class);
        checkReadAccess(company, user);
        Plot plot = fetchEntity(plotId, Plot.class);
        if (plot.getFarmer() == null || plot.getFarmer().getCompany() == null
                || !companyId.equals(plot.getFarmer().getCompany().getId())) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Plot does not belong to the specified company");
        }
        ExtPlot extPlot = em.find(ExtPlot.class, plotId);
        ApiExtPlotMetadata out = new ApiExtPlotMetadata();
        out.setPlotId(plotId);
        if (extPlot != null) {
            out.setProductionEstimate(extPlot.getProductionEstimate());
            out.setEstimateUnit(extPlot.getEstimateUnit());
            out.setDpaCode(extPlot.getDpaCode());
        }
        return out;
    }

    private void applyPlotMetadata(ExtPlot extPlot, ApiExtPlotMetadata request) {
        extPlot.setProductionEstimate(request.getProductionEstimate());
        extPlot.setEstimateUnit(request.getEstimateUnit());
        extPlot.setDpaCode(request.getDpaCode());
        extPlot.setUpdatedAt(Instant.now());
    }

    private void checkReadAccess(Company company, CustomUserDetails user) throws ApiException {
        if (user == null) {
            throw new ApiException(ApiStatus.AUTH_ERROR, "Authentication required");
        }
        if (user.getUserRole() == UserRole.SYSTEM_ADMIN || user.getUserRole() == UserRole.REGIONAL_ADMIN) {
            return;
        }
        PermissionsUtil.checkUserIfCompanyEnrolled(company.getUsers().stream().toList(), user);
    }

    private void checkAdminWriteAccess(Company company, CustomUserDetails user) throws ApiException {
        if (user == null) {
            throw new ApiException(ApiStatus.AUTH_ERROR, "Authentication required");
        }
        if (user.getUserRole() == UserRole.SYSTEM_ADMIN || user.getUserRole() == UserRole.REGIONAL_ADMIN) {
            return;
        }
        boolean isCompanyAdmin = company.getUsers().stream()
                .anyMatch(cu -> cu.getUser().getId().equals(user.getUserId())
                        && cu.getRole() == CompanyUserRole.COMPANY_ADMIN);
        if (!isCompanyAdmin) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Company admin permission required");
        }
    }
}
