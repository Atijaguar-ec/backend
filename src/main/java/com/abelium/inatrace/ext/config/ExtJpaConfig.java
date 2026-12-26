package com.abelium.inatrace.ext.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Registers lateral JPA entities in {@code com.abelium.ext.entities} ONLY when the {@code ext}
 * profile is active. When {@code ext} is off, Spring Boot's default scan stays confined to
 * {@code com.abelium.inatrace}, keeping {@code docs/db/schema-snapshot.json} and
 * {@code expected-tables.txt} 100% untouched.
 */
@Configuration
@Profile("ext")
@EntityScan(basePackages = { "com.abelium.inatrace", "com.abelium.ext.entities" })
public class ExtJpaConfig {
}
