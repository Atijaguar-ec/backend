package com.abelium.inatrace.components.user;

import com.abelium.inatrace.db.entities.common.User;
import jakarta.ws.rs.core.Response;
import org.apache.commons.lang3.StringUtils;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Synchronizes INATrace user lifecycle events (creation, email verification,
 * activation, deactivation, password reset, and profile updates) to Keycloak.
 * All operations are resilient so transient Keycloak failures are logged
 * without aborting the primary database transaction.
 */
@Lazy
@Service
public class KeycloakUserSyncService {

    private static final Logger logger = LoggerFactory.getLogger(KeycloakUserSyncService.class);
    private static final String REQUIRED_ACTION_UPDATE_PASSWORD = "UPDATE_PASSWORD";

    private final Keycloak keycloakAdminClient;
    private final String keycloakRealm;

    public KeycloakUserSyncService(
            @Autowired(required = false) Keycloak keycloakAdminClient,
            @Value("${inatrace.keycloak.admin.realm:}") String keycloakRealm) {
        this.keycloakAdminClient = keycloakAdminClient;
        this.keycloakRealm = keycloakRealm;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    public void syncUserCreation(User user, String rawPassword, boolean enabled, boolean emailVerified) {
        if (!isConfigured() || user == null || StringUtils.isBlank(user.getEmail())) {
            return;
        }
        String normalizedEmail = normalizeEmail(user.getEmail());
        try {
            UsersResource usersResource = getUsersResource();
            CredentialRepresentation passwordCredential = buildPermanentPassword(rawPassword);

            UserRepresentation kcUser = new UserRepresentation();
            kcUser.setUsername(normalizedEmail);
            kcUser.setEmail(normalizedEmail);
            kcUser.setFirstName(user.getName());
            kcUser.setLastName(user.getSurname());
            kcUser.setEnabled(enabled);
            kcUser.setEmailVerified(emailVerified);
            kcUser.setCredentials(Collections.singletonList(passwordCredential));

            try (Response response = usersResource.create(kcUser)) {
                int status = response.getStatus();
                if (status == Response.Status.CREATED.getStatusCode()) {
                    logger.info("Provisioned Keycloak user '{}' (enabled={}, emailVerified={})",
                            normalizedEmail, enabled, emailVerified);
                } else if (status == Response.Status.CONFLICT.getStatusCode()) {
                    logger.warn("Keycloak user '{}' already exists (409). Reconciling profile, flags, and password.",
                            normalizedEmail);
                    UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
                    if (existing != null) {
                        UserResource ur = usersResource.get(existing.getId());
                        existing.setFirstName(user.getName());
                        existing.setLastName(user.getSurname());
                        existing.setEnabled(enabled);
                        existing.setEmailVerified(emailVerified);
                        clearUpdatePasswordRequiredAction(existing);
                        ur.update(existing);
                        if (StringUtils.isNotEmpty(rawPassword)) {
                            ur.resetPassword(passwordCredential);
                        }
                    } else {
                        logger.error("Keycloak returned 409 Conflict for '{}' but user could not be located.",
                                normalizedEmail);
                    }
                } else {
                    logger.error("Failed to create user '{}' in Keycloak. HTTP status: {}", normalizedEmail, status);
                }
            }
        } catch (Exception e) {
            logger.error("Error syncing user creation to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    public void syncEmailVerified(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (!isConfigured() || StringUtils.isBlank(normalizedEmail)) {
            return;
        }
        try {
            UsersResource usersResource = getUsersResource();
            UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
            if (existing == null) {
                logger.warn("Cannot sync email verification to Keycloak: user '{}' not found.", normalizedEmail);
                return;
            }
            existing.setEmailVerified(true);
            usersResource.get(existing.getId()).update(existing);
            logger.info("Synced emailVerified=true in Keycloak for '{}'", normalizedEmail);
        } catch (Exception e) {
            logger.error("Error syncing email verification to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    public void syncUserActivation(User user) {
        if (!isConfigured() || user == null || StringUtils.isBlank(user.getEmail())) {
            return;
        }
        String normalizedEmail = normalizeEmail(user.getEmail());
        try {
            UsersResource usersResource = getUsersResource();
            UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
            if (existing == null) {
                logger.warn("Cannot sync activation to Keycloak: user '{}' not found.", normalizedEmail);
                return;
            }
            existing.setEnabled(true);
            existing.setEmailVerified(true);
            usersResource.get(existing.getId()).update(existing);
            logger.info("Activated Keycloak user '{}' (enabled=true, emailVerified=true)", normalizedEmail);
        } catch (Exception e) {
            logger.error("Error syncing user activation to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    public void syncUserDeactivation(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (!isConfigured() || StringUtils.isBlank(normalizedEmail)) {
            return;
        }
        try {
            UsersResource usersResource = getUsersResource();
            UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
            if (existing == null) {
                logger.warn("Cannot sync deactivation to Keycloak: user '{}' not found.", normalizedEmail);
                return;
            }
            UserResource ur = usersResource.get(existing.getId());
            existing.setEnabled(false);
            ur.update(existing);
            ur.logout();
            logger.info("Deactivated Keycloak user '{}' (enabled=false) and revoked active sessions", normalizedEmail);
        } catch (Exception e) {
            logger.error("Error syncing user deactivation to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    public void syncPasswordReset(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        if (!isConfigured() || StringUtils.isBlank(normalizedEmail) || StringUtils.isEmpty(rawPassword)) {
            return;
        }
        try {
            UsersResource usersResource = getUsersResource();
            UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
            if (existing == null) {
                logger.warn("Cannot sync password reset to Keycloak: user '{}' not found.", normalizedEmail);
                return;
            }
            UserResource ur = usersResource.get(existing.getId());
            ur.resetPassword(buildPermanentPassword(rawPassword));
            if (clearUpdatePasswordRequiredAction(existing)) {
                ur.update(existing);
            }
            logger.info("Synced password reset in Keycloak for '{}'", normalizedEmail);
        } catch (Exception e) {
            logger.error("Error syncing password reset to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    public void syncUserProfile(String email, String firstName, String lastName) {
        String normalizedEmail = normalizeEmail(email);
        if (!isConfigured() || StringUtils.isBlank(normalizedEmail)) {
            return;
        }
        try {
            UsersResource usersResource = getUsersResource();
            UserRepresentation existing = findKeycloakUser(usersResource, normalizedEmail);
            if (existing == null) {
                logger.warn("Cannot sync profile update to Keycloak: user '{}' not found.", normalizedEmail);
                return;
            }
            existing.setFirstName(firstName);
            existing.setLastName(lastName);
            usersResource.get(existing.getId()).update(existing);
            logger.info("Synced profile update in Keycloak for '{}'", normalizedEmail);
        } catch (Exception e) {
            logger.error("Error syncing profile update to Keycloak for '{}'", normalizedEmail, e);
        }
    }

    private boolean isConfigured() {
        return keycloakAdminClient != null && StringUtils.isNotBlank(keycloakRealm);
    }

    private UsersResource getUsersResource() {
        return keycloakAdminClient.realm(keycloakRealm).users();
    }

    private CredentialRepresentation buildPermanentPassword(String rawPassword) {
        CredentialRepresentation cred = new CredentialRepresentation();
        cred.setTemporary(false);
        cred.setType(CredentialRepresentation.PASSWORD);
        cred.setValue(rawPassword);
        return cred;
    }

    private boolean clearUpdatePasswordRequiredAction(UserRepresentation userRep) {
        List<String> actions = userRep.getRequiredActions();
        if (actions != null && actions.contains(REQUIRED_ACTION_UPDATE_PASSWORD)) {
            List<String> updated = new ArrayList<>(actions);
            updated.removeIf(REQUIRED_ACTION_UPDATE_PASSWORD::equals);
            userRep.setRequiredActions(updated);
            return true;
        }
        return false;
    }

    private UserRepresentation findKeycloakUser(UsersResource usersResource, String normalizedEmail) {
        List<UserRepresentation> byEmail = usersResource.searchByEmail(normalizedEmail, true);
        if (byEmail != null) {
            for (UserRepresentation candidate : byEmail) {
                if (normalizedEmail.equalsIgnoreCase(candidate.getEmail())
                        || normalizedEmail.equalsIgnoreCase(candidate.getUsername())) {
                    return candidate;
                }
            }
        }
        List<UserRepresentation> byUsername = usersResource.search(normalizedEmail, true);
        if (byUsername != null) {
            for (UserRepresentation candidate : byUsername) {
                if (normalizedEmail.equalsIgnoreCase(candidate.getUsername())
                        || normalizedEmail.equalsIgnoreCase(candidate.getEmail())) {
                    return candidate;
                }
            }
        }
        return null;
    }
}
