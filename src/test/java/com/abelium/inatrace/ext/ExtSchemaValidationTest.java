package com.abelium.inatrace.ext;

import com.abelium.inatrace.INATraceBackendApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies full bootstrap ({@code ddl-auto=update} + Flyway {@code db/ext-migrations/{vendor}})
 * followed by strict production restart ({@code ddl-auto=validate}) scanning both core and
 * {@code com.abelium.ext.entities}, plus contractual view queryability.
 */
class ExtSchemaValidationTest {

    @TempDir
    Path tempDir;

    @Test
    @Timeout(300)
    void extBootstrapAndStrictValidatePassWithContractViews() throws Exception {
        String vendor = System.getenv().getOrDefault("INATRACE_TEST_DB", "mysql");
        if (vendor.equalsIgnoreCase("postgresql") || vendor.equalsIgnoreCase("postgres")) {
            verifyOnPostgreSql18();
        } else {
            verifyOnMySql84();
        }
    }

    @Test
    @Timeout(180)
    @EnabledIfEnvironmentVariable(named = "EXT_EXTERNAL_PG_URL", matches = ".+")
    void validateExternalPostgreSqlSchema() throws Exception {
        String url = System.getenv("EXT_EXTERNAL_PG_URL");
        String user = System.getenv().getOrDefault("EXT_EXTERNAL_PG_USER", "inatrace");
        String pass = System.getenv().getOrDefault("EXT_EXTERNAL_PG_PASSWORD", "inatrace");
        String ddlMode = System.getenv().getOrDefault("EXT_EXTERNAL_DDL_MODE", "validate");
        String locations = "classpath:com/abelium/inatrace/db/migrations,"
                + "classpath:/db/migrations/postgresql,classpath:/db/migrations/common,"
                + "classpath:/db/ext-migrations/postgresql";

        try (ConfigurableApplicationContext ctx = startContext(
                url, user, pass,
                "com.abelium.inatrace.configuration.CustomPostgreSQLDialect", "true",
                ddlMode, "true", locations)) {
            DataSource ds = ctx.getBean(DataSource.class);
            assertEquals(ddlMode, ctx.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
            assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_company_settings") >= 0);
            assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_active_stock_orders") >= 0);
        }
    }

    private void verifyOnPostgreSql18() throws Exception {
        String locations = "classpath:com/abelium/inatrace/db/migrations,"
                + "classpath:/db/migrations/postgresql,classpath:/db/migrations/common,"
                + "classpath:/db/ext-migrations/postgresql";

        try (PostgreSQLContainer pg = new PostgreSQLContainer("postgres:18")
                .withInitScript("db/postgresql/init.sql")) {
            pg.start();

            try (ConfigurableApplicationContext ctx = startContext(
                    pg.getJdbcUrl(), pg.getUsername(), pg.getPassword(),
                    "com.abelium.inatrace.configuration.CustomPostgreSQLDialect", "true",
                    "update", "true", locations)) {
                DataSource ds = ctx.getBean(DataSource.class);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_company_settings") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_active_stock_orders") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_lot_dag_edges") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_farmer_plots_geo") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_auth_user_companies") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_integration_deliveries") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_integration_shipments") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_views.v_integration_deletions") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM bi.v_cacao_deliveries") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM bi.rpt_cacao_agrocalidad_guia") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM bi.rpt_cacao_compras_certificadas") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM bi.rpt_cacao_beneficio_fortaleza") >= 0);
            }

            try (ConfigurableApplicationContext ctx = startContext(
                    pg.getJdbcUrl(), pg.getUsername(), pg.getPassword(),
                    "com.abelium.inatrace.configuration.CustomPostgreSQLDialect", "true",
                    "validate", "true", locations)) {
                assertEquals("validate",
                        ctx.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
            }
        }
    }

    private void verifyOnMySql84() throws Exception {
        String locations = "classpath:com/abelium/inatrace/db/migrations,"
                + "classpath:/db/migrations/mysql,classpath:/db/migrations/common,"
                + "classpath:/db/ext-migrations/mysql";

        try (MySQLContainer mysql = new MySQLContainer("mysql:8.4.11")
                .withUrlParam("allowPublicKeyRetrieval", "true")
                .withUrlParam("useSSL", "false")
                .withTmpFs(Map.of("/var/lib/mysql", "rw"))) {
            mysql.start();

            try (ConfigurableApplicationContext ctx = startContext(
                    mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword(),
                    "com.abelium.inatrace.configuration.CustomMySQLDialect", "false",
                    "update", "true", locations)) {
                DataSource ds = ctx.getBean(DataSource.class);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_v_company_settings") >= 0);
                assertTrue(queryCount(ds, "SELECT COUNT(*) FROM ext_v_active_stock_orders") >= 0);
            }

            try (ConfigurableApplicationContext ctx = startContext(
                    mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword(),
                    "com.abelium.inatrace.configuration.CustomMySQLDialect", "false",
                    "validate", "true", locations)) {
                assertEquals("validate",
                        ctx.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
            }
        }
    }

    private ConfigurableApplicationContext startContext(String url,
                                                        String user,
                                                        String pass,
                                                        String dialect,
                                                        String autoQuote,
                                                        String ddlMode,
                                                        String flywayEnabled,
                                                        String locations) {
        return new SpringApplicationBuilder(INATraceBackendApplication.class).run(
                "--spring.config.location=classpath:/application-test.properties,classpath:/application-ext.properties",
                "--spring.profiles.active=test,ext",
                "--server.port=0",
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + pass,
                "--spring.datasource.hikari.minimum-idle=0",
                "--spring.datasource.hikari.maximum-pool-size=4",
                "--spring.jpa.properties.hibernate.dialect=" + dialect,
                "--spring.jpa.properties.hibernate.auto_quote_keyword=" + autoQuote,
                "--spring.jpa.hibernate.ddl-auto=" + ddlMode,
                "--spring.jpa.properties.hibernate.hbm2ddl.auto=" + ddlMode,
                "--spring.flyway.enabled=" + flywayEnabled,
                "--spring.flyway.locations=" + locations,
                "--spring.flyway.fail-on-missing-locations=true",
                "--spring.flyway.out-of-order=true",
                "--INATrace.fileStorage.root=" + tempDir.resolve("storage"),
                "--INATrace.documents.root=" + tempDir.resolve("documents"));
    }

    private long queryCount(DataSource ds, String sql) throws Exception {
        try (Connection c = ds.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }
}
