package com.abelium.inatrace.ext.intake;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/**
 * Captures legacy top-level ERP/scale fields ({@code parcelLot}, {@code plotId}, {@code variety},
 * {@code moisturePercentage}) sent to {@code PUT /api/chain/stock-order} without modifying core
 * {@code ApiStockOrder} or {@code StockOrderController}.
 */
@Component
@Profile("ext")
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class ExtLegacyErpStockOrderFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"PUT".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        return uri == null || !uri.endsWith("/api/chain/stock-order");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        byte[] bodyBytes = request.getInputStream().readAllBytes();
        try {
            if (bodyBytes.length > 0) {
                try {
                    JsonNode root = objectMapper.readTree(bodyBytes);
                    if (root != null && root.isObject()) {
                        Long plotId = longOrNull(root, "plotId");
                        String parcelLot = textOrNull(root, "parcelLot");
                        String variety = firstNonBlank(textOrNull(root, "varietyCode"), textOrNull(root, "variety"));
                        BigDecimal moisture = decimalOrNull(root, "moisturePercentage");
                        if (plotId != null || parcelLot != null || variety != null || moisture != null) {
                            ExtLegacyIntakeContext.set(new ExtLegacyIntakeContext.LegacyIntakeMetadata(
                                    plotId, parcelLot, variety, moisture));
                        }
                    }
                } catch (Exception ignored) {
                    // Malformed JSON will be reported normally by Spring MVC Jackson message converter
                }
            }
            filterChain.doFilter(new CachedBodyHttpServletRequest(request, bodyBytes), response);
        } finally {
            ExtLegacyIntakeContext.clear();
        }
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String val = node.asString();
        return val != null && !val.isBlank() ? val.trim() : null;
    }

    private static Long longOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.longValue();
    }

    private static BigDecimal decimalOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String raw = node.asString();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a : b;
    }

    private static final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        CachedBodyHttpServletRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return bais.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    // Synchronous buffered stream
                }

                @Override
                public int read() {
                    return bais.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
