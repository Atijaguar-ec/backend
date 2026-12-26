package com.abelium.inatrace.ext.auth;

import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Resolves a validated Keycloak 26 OIDC or M2M JWT ({@code email} or {@code preferred_username})
 * to an active INATrace {@link User} and returns the core's {@link CustomUserDetails} principal.
 */
@Component
@Profile("ext")
public class ExtKeycloakJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @PersistenceContext
    private EntityManager em;

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        String preferredUsername = jwt.getClaimAsString("preferred_username");
        String candidate = (email != null && !email.isBlank()) ? email.trim()
                : (preferredUsername != null && !preferredUsername.isBlank() ? preferredUsername.trim() : null);

        if (candidate == null) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_token", "JWT lacks email and preferred_username claims", null));
        }

        List<User> users = em.createQuery(
                        "SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:candidate)", User.class)
                .setParameter("candidate", candidate)
                .setMaxResults(1)
                .getResultList();

        if (users.isEmpty() && preferredUsername != null && !preferredUsername.equalsIgnoreCase(candidate)) {
            users = em.createQuery(
                            "SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:candidate)", User.class)
                    .setParameter("candidate", preferredUsername.trim())
                    .setMaxResults(1)
                    .getResultList();
        }

        if (users.isEmpty() || users.get(0).getStatus() != UserStatus.ACTIVE) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_token",
                            "Authenticated principal is not provisioned as an ACTIVE INATrace User", null));
        }

        CustomUserDetails principal = new CustomUserDetails(users.get(0));
        return new UsernamePasswordAuthenticationToken(principal, jwt, principal.getAuthorities());
    }
}
