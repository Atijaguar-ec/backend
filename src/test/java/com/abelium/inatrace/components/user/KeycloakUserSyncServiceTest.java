package com.abelium.inatrace.components.user;

import com.abelium.inatrace.db.entities.common.User;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class KeycloakUserSyncServiceTest {

    @Mock
    private Keycloak keycloakAdminClient;

    @Mock
    private RealmResource realmResource;

    @Mock
    private UsersResource usersResource;

    @Mock
    private UserResource userResource;

    @Mock
    private Response response;

    private KeycloakUserSyncService syncService;

    @BeforeEach
    void setUp() {
        when(keycloakAdminClient.realm("unocace")).thenReturn(realmResource);
        when(realmResource.users()).thenReturn(usersResource);
        syncService = new KeycloakUserSyncService(keycloakAdminClient, "unocace");
    }

    @Test
    void syncUserCreation_sendsExactPasswordAsPermanentAndRespectsFlags() {
        User user = new User();
        user.setEmail("Asosiberia8@Gmail.com");
        user.setName("Jomaira");
        user.setSurname("Gonzales");

        when(response.getStatus()).thenReturn(201);
        when(usersResource.create(any(UserRepresentation.class))).thenReturn(response);

        syncService.syncUserCreation(user, "Asosiberia2026", false, false);

        ArgumentCaptor<UserRepresentation> captor = ArgumentCaptor.forClass(UserRepresentation.class);
        verify(usersResource).create(captor.capture());
        verify(response).close();

        UserRepresentation created = captor.getValue();
        assertEquals("asosiberia8@gmail.com", created.getUsername());
        assertEquals("asosiberia8@gmail.com", created.getEmail());
        assertEquals("Jomaira", created.getFirstName());
        assertEquals("Gonzales", created.getLastName());
        assertFalse(created.isEnabled());
        assertFalse(created.isEmailVerified());
        assertNotNull(created.getCredentials());
        assertEquals(1, created.getCredentials().size());

        CredentialRepresentation cred = created.getCredentials().get(0);
        assertEquals(CredentialRepresentation.PASSWORD, cred.getType());
        assertEquals("Asosiberia2026", cred.getValue());
        assertFalse(cred.isTemporary());
    }

    @Test
    void syncUserCreation_demoModeEnablesAndVerifiesEmail() {
        User user = new User();
        user.setEmail("demo@unocace.com");
        user.setName("Demo");
        user.setSurname("User");

        when(response.getStatus()).thenReturn(201);
        when(usersResource.create(any(UserRepresentation.class))).thenReturn(response);

        syncService.syncUserCreation(user, "DemoPass2026!", true, true);

        ArgumentCaptor<UserRepresentation> captor = ArgumentCaptor.forClass(UserRepresentation.class);
        verify(usersResource).create(captor.capture());
        assertTrue(captor.getValue().isEnabled());
        assertTrue(captor.getValue().isEmailVerified());
    }

    @Test
    void syncUserCreation_conflictReconcilesExistingUserAndClearsUpdatePassword() {
        User user = new User();
        user.setEmail("asosiberia8@gmail.com");
        user.setName("Jomaira");
        user.setSurname("Gonzales");

        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-1");
        existing.setUsername("asosiberia8@gmail.com");
        existing.setEmail("asosiberia8@gmail.com");
        existing.setRequiredActions(List.of("UPDATE_PASSWORD"));

        when(response.getStatus()).thenReturn(409);
        when(usersResource.create(any(UserRepresentation.class))).thenReturn(response);
        when(usersResource.searchByEmail("asosiberia8@gmail.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-1")).thenReturn(userResource);

        syncService.syncUserCreation(user, "Asosiberia2026", true, true);

        verify(response).close();
        verify(userResource).update(existing);
        assertTrue(existing.isEnabled());
        assertTrue(existing.isEmailVerified());
        assertFalse(existing.getRequiredActions().contains("UPDATE_PASSWORD"));

        ArgumentCaptor<CredentialRepresentation> credCaptor = ArgumentCaptor.forClass(CredentialRepresentation.class);
        verify(userResource).resetPassword(credCaptor.capture());
        assertEquals("Asosiberia2026", credCaptor.getValue().getValue());
        assertFalse(credCaptor.getValue().isTemporary());
    }

    @Test
    void syncEmailVerified_updatesEmailVerifiedFlag() {
        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-2");
        existing.setEmail("user@unocace.com");
        existing.setEmailVerified(false);

        when(usersResource.searchByEmail("user@unocace.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-2")).thenReturn(userResource);

        syncService.syncEmailVerified("USER@unocace.com");

        assertTrue(existing.isEmailVerified());
        verify(userResource).update(existing);
    }

    @Test
    void syncUserActivation_enablesAndVerifiesEmail() {
        User user = new User();
        user.setEmail("debora@unocace.com");

        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-3");
        existing.setEmail("debora@unocace.com");
        existing.setEnabled(false);
        existing.setEmailVerified(false);

        when(usersResource.searchByEmail("debora@unocace.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-3")).thenReturn(userResource);

        syncService.syncUserActivation(user);

        assertTrue(existing.isEnabled());
        assertTrue(existing.isEmailVerified());
        verify(userResource).update(existing);
    }

    @Test
    void syncUserDeactivation_disablesAndLogsOutUser() {
        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-4");
        existing.setUsername("inactive@unocace.com");
        existing.setEnabled(true);

        when(usersResource.searchByEmail("inactive@unocace.com", true)).thenReturn(List.of());
        when(usersResource.search("inactive@unocace.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-4")).thenReturn(userResource);

        syncService.syncUserDeactivation("inactive@unocace.com");

        assertFalse(existing.isEnabled());
        verify(userResource).update(existing);
        verify(userResource).logout();
    }

    @Test
    void syncPasswordReset_resetsPasswordAndClearsUpdatePasswordAction() {
        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-5");
        existing.setEmail("reset@unocace.com");
        existing.setRequiredActions(List.of("UPDATE_PASSWORD"));

        when(usersResource.searchByEmail("reset@unocace.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-5")).thenReturn(userResource);

        syncService.syncPasswordReset("reset@unocace.com", "NewStrongPass2026!");

        ArgumentCaptor<CredentialRepresentation> captor = ArgumentCaptor.forClass(CredentialRepresentation.class);
        verify(userResource).resetPassword(captor.capture());
        assertEquals("NewStrongPass2026!", captor.getValue().getValue());
        assertFalse(captor.getValue().isTemporary());
        assertFalse(existing.getRequiredActions().contains("UPDATE_PASSWORD"));
        verify(userResource).update(existing);
    }

    @Test
    void syncUserProfile_updatesFirstAndLastName() {
        UserRepresentation existing = new UserRepresentation();
        existing.setId("kc-user-6");
        existing.setEmail("profile@unocace.com");

        when(usersResource.searchByEmail("profile@unocace.com", true)).thenReturn(List.of(existing));
        when(usersResource.get("kc-user-6")).thenReturn(userResource);

        syncService.syncUserProfile("profile@unocace.com", "Nombre", "Apellido");

        assertEquals("Nombre", existing.getFirstName());
        assertEquals("Apellido", existing.getLastName());
        verify(userResource).update(existing);
    }

    @Test
    void syncMethods_doNotThrowWhenKeycloakFails() {
        User user = new User();
        user.setEmail("err@unocace.com");

        when(usersResource.create(any())).thenThrow(new RuntimeException("Keycloak down"));
        when(usersResource.searchByEmail(anyString(), anyBoolean())).thenThrow(new RuntimeException("Keycloak down"));

        assertDoesNotThrow(() -> syncService.syncUserCreation(user, "Pass1234!", true, true));
        assertDoesNotThrow(() -> syncService.syncUserActivation(user));
        assertDoesNotThrow(() -> syncService.syncUserDeactivation("err@unocace.com"));
        assertDoesNotThrow(() -> syncService.syncPasswordReset("err@unocace.com", "Pass1234!"));
        assertDoesNotThrow(() -> syncService.syncEmailVerified("err@unocace.com"));
        assertDoesNotThrow(() -> syncService.syncUserProfile("err@unocace.com", "A", "B"));
    }
}
