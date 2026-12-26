package com.abelium.inatrace.ext.qr;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.jpa.boot.spi.IntegratorProvider;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Pattern P6 (D-3b resolution): registers {@link ExtFinalProductQrListener} strictly via
 * {@link HibernatePropertiesCustomizer} under {@code @Profile("ext")}.
 * {@code META-INF/services/org.hibernate.integrator.spi.Integrator} is prohibited so vanilla
 * deployments without {@code ext} have zero Hibernate listeners registered.
 */
@Component
@Profile("ext")
public class ExtHibernateCustomizer implements HibernatePropertiesCustomizer {

    private final ExtFinalProductQrListener qrListener = new ExtFinalProductQrListener();

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        Integrator integrator = new Integrator() {
            @Override
            public void integrate(Metadata metadata,
                                  BootstrapContext bootstrapContext,
                                  SessionFactoryImplementor sessionFactory) {
                EventListenerRegistry registry = sessionFactory
                        .getServiceRegistry()
                        .getService(EventListenerRegistry.class);
                if (registry != null) {
                    registry.appendListeners(EventType.PRE_INSERT, qrListener);
                }
            }

            @Override
            public void disintegrate(SessionFactoryImplementor sessionFactory,
                                     SessionFactoryServiceRegistry serviceRegistry) {
                // No resources to release
            }
        };
        hibernateProperties.put("hibernate.integrator_provider",
                (IntegratorProvider) () -> List.of(integrator));
    }
}
