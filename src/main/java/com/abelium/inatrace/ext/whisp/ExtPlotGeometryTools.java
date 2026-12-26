package com.abelium.inatrace.ext.whisp;

import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.db.entities.common.Plot;
import com.abelium.inatrace.db.entities.common.PlotCoordinate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * EUDR (Regulation EU 2023/1115) & RFC 7946 WGS84 geometry utilities:
 * - Plots {@code <= 4.0} ha allow centroid ({@code Point}) or closed polygon.
 * - Plots {@code > 4.0} ha strictly require a closed polygon ({@code >= 4} vertices with first == last).
 */
public final class ExtPlotGeometryTools {

    public static final double POLYGON_MANDATORY_THRESHOLD_HA = 4.0;

    private ExtPlotGeometryTools() {
    }

    public static List<List<Double>> closedRing(Plot plot) throws ApiException {
        List<PlotCoordinate> coords = plot.getCoordinates();
        double sizeHa = plot.getSize() != null ? plot.getSize() : 0.0;

        if (coords == null || coords.isEmpty()) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "Plot has no WGS84 coordinates registered");
        }

        for (PlotCoordinate c : coords) {
            validateWgs84(c.getLongitude(), c.getLatitude());
        }

        if (sizeHa > POLYGON_MANDATORY_THRESHOLD_HA && coords.size() < 3) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "EUDR requires a polygon (>= 3 distinct vertices) for plots larger than 4.0 ha");
        }

        if (coords.size() < 3) {
            PlotCoordinate pt = coords.get(0);
            return List.of(List.of(pt.getLongitude(), pt.getLatitude()));
        }

        List<List<Double>> ring = new ArrayList<>(coords.size() + 1);
        for (PlotCoordinate c : coords) {
            ring.add(List.of(c.getLongitude(), c.getLatitude()));
        }
        List<Double> first = ring.get(0);
        List<Double> last = ring.get(ring.size() - 1);
        if (!Objects.equals(first.get(0), last.get(0)) || !Objects.equals(first.get(1), last.get(1))) {
            ring.add(List.of(first.get(0), first.get(1)));
        }
        return ring;
    }

    private static void validateWgs84(Double lon, Double lat) throws ApiException {
        if (lon == null || lat == null || Double.isNaN(lon) || Double.isNaN(lat)
                || lon < -180.0 || lon > 180.0 || lat < -90.0 || lat > 90.0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "Invalid WGS84 coordinate range: lon=" + lon + ", lat=" + lat);
        }
    }
}
