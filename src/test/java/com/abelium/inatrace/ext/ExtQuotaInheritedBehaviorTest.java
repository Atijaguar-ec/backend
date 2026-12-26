package com.abelium.inatrace.ext;

import com.abelium.inatrace.components.stockorder.StockOrderService;
import com.abelium.inatrace.ext.quota.ExtQuotaGuardStockOrderService;
import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * Pattern P1 contract guard: verifies {@link ExtQuotaGuardStockOrderService} is injected as the
 * {@code @Primary} {@link StockOrderService} when {@code ext} is active and overrides ONLY the
 * single authorized method {@code createOrUpdateStockOrder}.
 */
@SpringBootTest
@ActiveProfiles({ "test", "ext" })
class ExtQuotaInheritedBehaviorTest extends AbstractDatabaseIntegrationTest {

    @Autowired
    private StockOrderService stockOrderService;

    @Test
    void primaryStockOrderServiceOverridesOnlySingleAuthorizedMethod() {
        assertInstanceOf(ExtQuotaGuardStockOrderService.class, stockOrderService);

        List<String> declaredOverrides = Arrays.stream(ExtQuotaGuardStockOrderService.class.getDeclaredMethods())
                .filter(m -> !m.isSynthetic() && !m.isBridge())
                .map(Method::getName)
                .toList();
        assertEquals(List.of("createOrUpdateStockOrder"), declaredOverrides,
                "ExtQuotaGuardStockOrderService must override strictly 1 method to minimize upstream upgrade risk");
    }
}
