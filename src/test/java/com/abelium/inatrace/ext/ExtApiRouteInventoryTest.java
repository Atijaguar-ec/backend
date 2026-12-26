package com.abelium.inatrace.ext;

import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Verifies that when {@code ext} profile is active, Spring MVC + OpenAPI 3.0 operations match
 * {@code docs/api-auth-coverage/routes.tsv ∪ docs/ext/routes-ext.tsv} with zero overlap,
 * allowing {@code docs/api-auth-coverage/routes.tsv} to stay 100% untouched for upstream merges.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "ext" })
@Transactional
class ExtApiRouteInventoryTest extends AbstractDatabaseIntegrationTest {

    private static final Path CORE_INVENTORY = Path.of("docs", "api-auth-coverage", "routes.tsv");
    private static final Path EXT_INVENTORY = Path.of("docs", "ext", "routes-ext.tsv");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unionOfCoreAndExtRouteInventoriesMatchesSpringMvcAndOpenApi() throws Exception {
        SortedSet<String> registered = new TreeSet<>();
        for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo mapping = entry.getKey();
            HandlerMethod handler = entry.getValue();
            Class<?> controller = handler.getBeanType();

            if (!controller.getPackageName().startsWith("com.abelium.inatrace.")
                    || !controller.getSimpleName().endsWith("Controller")
                    || mapping.getPathPatternsCondition() == null) {
                continue;
            }
            for (RequestMethod method : mapping.getMethodsCondition().getMethods()) {
                for (String path : mapping.getPathPatternsCondition().getPatternValues()) {
                    registered.add(method.name() + "\t" + path + "\t"
                            + controller.getSimpleName() + "#" + handler.getMethod().getName());
                }
            }
        }

        SortedSet<String> coreRoutes = readTsv(CORE_INVENTORY);
        SortedSet<String> extRoutes = readTsv(EXT_INVENTORY);

        SortedSet<String> overlap = new TreeSet<>(coreRoutes);
        overlap.retainAll(extRoutes);
        assertEquals(Set.of(), overlap, "ext routes must not duplicate core routes");

        SortedSet<String> combined = new TreeSet<>(coreRoutes);
        combined.addAll(extRoutes);

        SortedSet<String> missing = new TreeSet<>(registered);
        missing.removeAll(combined);
        SortedSet<String> stale = new TreeSet<>(combined);
        stale.removeAll(registered);

        assertEquals(Set.of(), missing, "Registered routes missing from docs/ext/routes-ext.tsv");
        assertEquals(Set.of(), stale, "Stale routes in docs/ext/routes-ext.tsv");

        JsonNode paths = new ObjectMapper().readTree(
                mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString()).path("paths");
        assertTrue(paths.isObject());

        SortedSet<String> openApiOps = new TreeSet<>();
        paths.properties().forEach(p -> p.getValue().properties().forEach(m -> {
            if (Set.of("get", "post", "put", "patch", "delete").contains(m.getKey())) {
                openApiOps.add(m.getKey().toUpperCase(Locale.ROOT) + "\t" + p.getKey());
            }
        }));

        SortedSet<String> expectedOps = new TreeSet<>();
        for (String line : combined) {
            String[] parts = line.split("\t", 3);
            expectedOps.add(parts[0] + "\t" + parts[1]);
        }

        assertEquals(expectedOps, openApiOps, "OpenAPI 3.0 operations must match registered core + ext routes");
    }

    private static SortedSet<String> readTsv(Path path) throws Exception {
        SortedSet<String> out = new TreeSet<>();
        for (String line : Files.readAllLines(path)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                out.add(line);
            }
        }
        return out;
    }
}
