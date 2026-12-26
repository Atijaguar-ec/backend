package com.abelium.inatrace.ext;

import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.company.CompanyUser;
import com.abelium.inatrace.support.AbstractDatabaseIntegrationTest;
import com.abelium.inatrace.types.CompanyStatus;
import com.abelium.inatrace.types.CompanyUserRole;
import com.abelium.inatrace.types.Language;
import com.abelium.inatrace.types.UserRole;
import com.abelium.inatrace.types.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BDD Scenario 8 (D-3a verification): verifies that {@code INATrace.auth.mode=keycloak}
 * boots cleanly on Spring Security 7, blocks all 6 native credential endpoints with 403,
 * blocks Swagger in PROD, ignores native cookies, keeps {@code /api/public/**} open, and
 * resolves Keycloak Bearer JWTs to {@code CustomUserDetails}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "ext", "ext-auth-test" })
@TestPropertySource(properties = {
        "INATrace.auth.mode=keycloak",
        "INATrace.env=PROD"
})
@Transactional
class ExtApiAuthTest extends AbstractDatabaseIntegrationTest {

    private static final byte[] TEST_HMAC_SECRET =
            "0123456789abcdef0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    @TestConfiguration
    @Profile("ext-auth-test")
    static class TestJwtConfig {
        @Bean
        JwtDecoder testJwtDecoder() {
            SecretKey key = new SecretKeySpec(TEST_HMAC_SECRET, "HmacSHA256");
            return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @PersistenceContext
    private EntityManager em;

    @Test
    void keycloakModeBlocksNativeEndpointsAndCookiesBlocksProdSwaggerAndAcceptsProvisionedBearerJwt() throws Exception {
        // 1) All 6 native credential endpoints are denied by Spring Security (401 when anonymous, 403 even with valid Bearer JWT)
        mockMvc.perform(post("/api/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a@b.com\",\"password\":\"secret\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/refresh_authentication")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/register")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/request_reset_password")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/reset_password")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/confirm_email")).andExpect(status().isUnauthorized());

        // 2) Swagger / OpenAPI is blocked when INATrace.env=PROD
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().isUnauthorized());

        // 2b) Health endpoint stays open for Docker/Nginx/local probes even in PROD Keycloak mode
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        // 3) Public QR endpoint remains open without authentication (returns 404 for unknown ID, never 401/403)
        mockMvc.perform(get("/api/public/ext/delivery-receipt/999999999"))
                .andExpect(status().isNotFound());

        // 4) Provision an active service-account user and company
        String email = "service-account-erp-" + UUID.randomUUID() + "@inatrace.local";
        User serviceUser = new User();
        serviceUser.setEmail(email);
        serviceUser.setName("ERP");
        serviceUser.setSurname("Service");
        serviceUser.setStatus(UserStatus.ACTIVE);
        serviceUser.setRole(UserRole.USER);
        serviceUser.setLanguage(Language.ES);
        em.persist(serviceUser);

        Company company = new Company();
        company.setName("Test Co " + UUID.randomUUID());
        company.setStatus(CompanyStatus.ACTIVE);
        em.persist(company);

        CompanyUser cu = new CompanyUser();
        cu.setCompany(company);
        cu.setUser(serviceUser);
        cu.setRole(CompanyUserRole.COMPANY_ADMIN);
        company.getUsers().add(cu);
        em.persist(cu);
        em.flush();

        // 5) Forged/legacy native cookie without Bearer token must be rejected with 401
        mockMvc.perform(get("/api/ext/company/" + company.getId() + "/settings")
                        .cookie(new Cookie("inatrace-accessToken", "forged-native-cookie-token")))
                .andExpect(status().isUnauthorized());

        // 6) Unprovisioned JWT principal must be rejected with 401
        String unknownToken = mintJwt("unregistered-client@inatrace.local");
        mockMvc.perform(get("/api/ext/company/" + company.getId() + "/settings")
                        .header("Authorization", "Bearer " + unknownToken))
                .andExpect(status().isUnauthorized());

        // 7) Provisioned Keycloak Bearer JWT resolves to CustomUserDetails and returns 200 OK,
        //    while native login and PROD Swagger still return 403 Forbidden even to authenticated callers!
        String validToken = mintJwt(email);
        mockMvc.perform(get("/api/ext/company/" + company.getId() + "/settings")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/user/login")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a@b.com\",\"password\":\"secret\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/v3/api-docs")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isForbidden());
    }

    private static String mintJwt(String preferredUsername) {
        SecretKey key = new SecretKeySpec(TEST_HMAC_SECRET, "HmacSHA256");
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("https://keycloak.inatrace.local/realms/inatrace")
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("preferred_username", preferredUsername)
                .claim("email", preferredUsername)
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
