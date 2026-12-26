package com.abelium.inatrace.ext;

import com.abelium.inatrace.ext.qr.ExtFinalProductQrListener;
import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PreInsertEventListener;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * BDD Scenario 2: When {@code ext} is absent from {@code spring.profiles.active},
 * the installation is 100% vanilla: zero {@code ext} beans, zero {@code com.abelium.ext.entities}
 * JPA entities in Hibernate's metamodel, and zero {@code ext} Hibernate event listeners.
 */
@SpringBootTest
@ActiveProfiles("test")
class ExtVanillaProfileIsolationTest extends AbstractDatabaseIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void vanillaProfileRegistersZeroExtBeansEntitiesOrHibernateListeners() {
        List<String> leakedBeans = Arrays.stream(applicationContext.getBeanDefinitionNames())
                .filter(name -> {
                    Class<?> type = applicationContext.getType(name);
                    return type != null && (type.getPackageName().startsWith("com.abelium.inatrace.ext")
                            || type.getPackageName().startsWith("com.abelium.ext"));
                })
                .toList();
        assertEquals(List.of(), leakedBeans, "No ext beans may be active when profile 'ext' is disabled");

        List<String> leakedEntities = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(e -> e.getJavaType().getName())
                .filter(name -> name.startsWith("com.abelium.ext.") || name.startsWith("com.abelium.inatrace.ext."))
                .toList();
        assertEquals(List.of(), leakedEntities, "No ext JPA entities may be scanned when profile 'ext' is disabled");

        SessionFactoryImplementor sfi = entityManagerFactory.unwrap(SessionFactoryImplementor.class);
        EventListenerRegistry registry = sfi.getServiceRegistry().getService(EventListenerRegistry.class);
        boolean hasExtListener = false;
        for (PreInsertEventListener listener : registry.getEventListenerGroup(EventType.PRE_INSERT).listeners()) {
            if (listener instanceof ExtFinalProductQrListener) {
                hasExtListener = true;
                break;
            }
        }
        assertFalse(hasExtListener, "ExtFinalProductQrListener must not be registered when profile 'ext' is disabled");
    }
}
