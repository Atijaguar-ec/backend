package com.abelium.inatrace.ext;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ExtArchitectureTest {

    private static final JavaClasses ALL_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.abelium");

    @Test
    void coreMustNeverDependOnExtPackages() {
        noClasses()
                .that().resideOutsideOfPackages("com.abelium.inatrace.ext..", "com.abelium.ext..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.abelium.inatrace.ext..", "com.abelium.ext..")
                .check(ALL_CLASSES);
    }

    @Test
    void jpaEntitiesMustResideInIsolatedSiblingPackageToProtectCoreSchemaSnapshots() {
        noClasses()
                .that().resideInAPackage("com.abelium.inatrace.ext..")
                .should().beAnnotatedWith(Entity.class)
                .check(ALL_CLASSES);
    }

    @Test
    void serviceLoaderHibernateIntegratorFileIsStrictlyProhibited() {
        Path forbidden = Path.of("src", "main", "resources", "META-INF", "services",
                "org.hibernate.integrator.spi.Integrator");
        assertFalse(Files.exists(forbidden),
                "META-INF/services/org.hibernate.integrator.spi.Integrator bypasses @Profile(\"ext\") and is prohibited");
    }
}
