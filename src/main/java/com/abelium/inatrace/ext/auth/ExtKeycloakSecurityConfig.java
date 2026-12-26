package com.abelium.inatrace.ext.auth;

import com.abelium.inatrace.security.configuration.RestAuthenticationEntryPoint;
import com.abelium.inatrace.security.configuration.TokenAuthenticationFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Pattern P8 (D-3a resolution): zero-regression OAuth2 Resource Server chain for Keycloak 26.
 * Applies 4 mandatory anti-regression controls without editing {@code SpringSecurityConfig}:
 * 1) Explicit {@code securityMatcher} to prevent double-AnyRequestMatcher startup failure in Spring Security 7.
 * 2) {@code denyAll()} on all 6 native credential endpoints (and Swagger in PROD).
 * 3) Disables global Servlet container auto-registration of {@link TokenAuthenticationFilter}.
 * 4) Maps Bearer JWTs to {@code CustomUserDetails} via {@link ExtKeycloakJwtConverter}.
 */
@Configuration
@Profile("ext")
@ConditionalOnProperty(name = "INATrace.auth.mode", havingValue = "keycloak")
public class ExtKeycloakSecurityConfig {

    private static final String[] NATIVE_AUTH_ENDPOINTS = {
            "/api/user/login",
            "/api/user/refresh_authentication",
            "/api/user/register",
            "/api/user/request_reset_password",
            "/api/user/reset_password",
            "/api/user/confirm_email"
    };

    private static final String[] SWAGGER_PATHS = {
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui.html",
            "/swagger-ui/**"
    };

    @Value("${INATrace.env:DEV}")
    private String environment;

    @Value("${INATrace.ext.keycloak.jwkSetUri:}")
    private String jwkSetUri;

    @Value("${INATrace.ext.keycloak.issuerUri:}")
    private String issuerUri;

    @Bean
    public FilterRegistrationBean<TokenAuthenticationFilter> disableNativeTokenFilterServletRegistration(
            TokenAuthenticationFilter nativeFilter) {
        FilterRegistrationBean<TokenAuthenticationFilter> registration = new FilterRegistrationBean<>(nativeFilter);
        registration.setEnabled(false);
        return registration;
    }

    private JwtDecoder resolveDefaultJwtDecoder() {
        if (jwkSetUri != null && !jwkSetUri.isBlank()) {
            return NimbusJwtDecoder.withJwkSetUri(jwkSetUri.trim()).build();
        }
        if (issuerUri != null && !issuerUri.isBlank()) {
            return JwtDecoders.fromIssuerLocation(issuerUri.trim());
        }
        throw new IllegalStateException(
                "INATrace.auth.mode=keycloak requires INATrace.ext.keycloak.jwkSetUri or issuerUri");
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    public SecurityFilterChain extKeycloakFilterChain(HttpSecurity http,
                                                      ExtKeycloakJwtConverter jwtConverter,
                                                      ObjectProvider<JwtDecoder> jwtDecoderProvider) throws Exception {
        boolean isProd = "PROD".equalsIgnoreCase(environment != null ? environment.trim() : "");
        JwtDecoder jwtDecoder = jwtDecoderProvider.getIfAvailable(this::resolveDefaultJwtDecoder);

        http
                .securityMatcher(
                        "/api/**",
                        "/v3/**",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/actuator/health",
                        "/actuator/health/**",
                        "/error")
                .cors(Customizer.withDefaults())
                .sessionManagement(smc -> smc.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(ehc -> ehc.authenticationEntryPoint(new RestAuthenticationEntryPoint()))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(NATIVE_AUTH_ENDPOINTS).denyAll();
                    if (isProd) {
                        auth.requestMatchers(SWAGGER_PATHS).denyAll();
                    } else {
                        auth.requestMatchers(SWAGGER_PATHS).permitAll();
                    }
                    auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
                    auth.requestMatchers("/api/public/**", "/error").permitAll();
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(new RestAuthenticationEntryPoint())
                        .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(jwtConverter)));

        return http.build();
    }
}
