package com.abelium.inatrace.ext.whisp;

import com.abelium.ext.entities.ExtPlotDeforestationAnalysis;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Profile("ext")
public class ExtWhispService extends ExtBaseService {

    private static final LocalDate EUDR_CUTOFF = LocalDate.of(2020, 12, 31);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtWhispAnalysis recordOrEvaluatePlot(Long plotId,
                                                    ApiExtWhispAnalysis incoming,
                                                    CustomUserDetails user) throws ApiException {
        Plot plot = fetchAuthorizedPlot(plotId, user);
        List<List<Double>> coords = ExtPlotGeometryTools.closedRing(plot);
        String geomType = coords.size() == 1 ? "Point" : "Polygon";

        String riskLevel = incoming != null && incoming.getRiskLevel() != null && !incoming.getRiskLevel().isBlank()
                ? incoming.getRiskLevel().toUpperCase()
                : "LOW";
        String status = incoming != null && incoming.getStatus() != null && !incoming.getStatus().isBlank()
                ? incoming.getStatus().toUpperCase()
                : "COMPLIANT";

        String rawPayload;
        if (incoming != null && incoming.getRawPayload() != null && !incoming.getRawPayload().isBlank()) {
            rawPayload = incoming.getRawPayload();
        } else {
            Map<String, Object> generated = new LinkedHashMap<>();
            generated.put("plotId", plot.getId());
            generated.put("cutoffDate", EUDR_CUTOFF.toString());
            generated.put("geometryType", geomType);
            generated.put("coordinates", coords);
            generated.put("riskLevel", riskLevel);
            rawPayload = objectMapper.writeValueAsString(generated);
        }

        ExtPlotDeforestationAnalysis entity = new ExtPlotDeforestationAnalysis();
        entity.setPlotId(plot.getId());
        entity.setStatus(status);
        entity.setRiskLevel(riskLevel);
        entity.setCutoffDate(EUDR_CUTOFF);
        entity.setRawPayload(rawPayload);
        entity.setAnalyzedAt(Instant.now());
        em.persist(entity);
        em.flush();

        return toDto(entity, plot, geomType, coords);
    }

    public ApiExtWhispAnalysis getLatestAnalysis(Long plotId, CustomUserDetails user) throws ApiException {
        Plot plot = fetchAuthorizedPlot(plotId, user);
        List<ExtPlotDeforestationAnalysis> rows = em.createQuery(
                        "SELECT a FROM ExtPlotDeforestationAnalysis a WHERE a.plotId = :plotId ORDER BY a.analyzedAt DESC, a.id DESC",
                        ExtPlotDeforestationAnalysis.class)
                .setParameter("plotId", plotId)
                .setMaxResults(1)
                .getResultList();
        if (rows.isEmpty()) {
            throw new ApiException(ApiStatus.NOT_FOUND, "No deforestation analysis recorded for plot " + plotId);
        }
        List<List<Double>> coords = plot.getCoordinates() != null && !plot.getCoordinates().isEmpty()
                ? ExtPlotGeometryTools.closedRing(plot)
                : List.of();
        String geomType = coords.size() == 1 ? "Point" : (coords.isEmpty() ? "None" : "Polygon");
        return toDto(rows.get(0), plot, geomType, coords);
    }

    private Plot fetchAuthorizedPlot(Long plotId, CustomUserDetails user) throws ApiException {
        Plot plot = fetchEntity(plotId, Plot.class);
        if (plot.getFarmer() == null || plot.getFarmer().getCompany() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Plot is not linked to a company farmer");
        }
        PermissionsUtil.checkUserIfCompanyEnrolled(plot.getFarmer().getCompany().getUsers().stream().toList(), user);
        return plot;
    }

    private ApiExtWhispAnalysis toDto(ExtPlotDeforestationAnalysis entity,
                                      Plot plot,
                                      String geomType,
                                      List<List<Double>> coords) {
        ApiExtWhispAnalysis dto = new ApiExtWhispAnalysis();
        dto.setId(entity.getId());
        dto.setPlotId(plot.getId());
        dto.setPlotName(plot.getPlotName());
        dto.setAreaHectares(plot.getSize());
        dto.setGeometryType(geomType);
        dto.setRingCoordinates(coords);
        dto.setStatus(entity.getStatus());
        dto.setRiskLevel(entity.getRiskLevel());
        dto.setCutoffDate(entity.getCutoffDate());
        dto.setRawPayload(entity.getRawPayload());
        dto.setAnalyzedAt(entity.getAnalyzedAt());
        return dto;
    }
}
