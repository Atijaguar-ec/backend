package com.abelium.inatrace.components.user;

import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.company.CompanyQueries;
import com.abelium.inatrace.components.mail.MailEngine;
import com.abelium.inatrace.components.user.api.ApiCreateUserRequest;
import com.abelium.inatrace.components.user.api.ApiUserUpdate;
import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import com.abelium.inatrace.types.UserRole;
import com.abelium.inatrace.types.UserStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceKeycloakSyncTest {

    @Mock
    private EntityManager em;

    @Mock
    private MailEngine mailEngine;

    @Mock
    private NotificationService notificationEngine;

    @Mock
    private UserQueries userQueries;

    @Mock
    private CompanyQueries companyQueries;

    @Mock
    private KeycloakUserSyncService keycloakUserSyncService;

    @Spy
    private UserService userService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(userService, "em", em);
        ReflectionTestUtils.setField(userService, "mailEngine", mailEngine);
        ReflectionTestUtils.setField(userService, "notificationEngine", notificationEngine);
        ReflectionTestUtils.setField(userService, "userQueries", userQueries);
        ReflectionTestUtils.setField(userService, "companyQueries", companyQueries);
        ReflectionTestUtils.setField(userService, "keycloakUserSyncService", keycloakUserSyncService);
        ReflectionTestUtils.setField(userService, "env", "PROD");
        ReflectionTestUtils.setField(userService, "loginManagerMail", "admin@unocace.com");
        ReflectionTestUtils.setField(userService, "emailConfirmationUrl", "https://inatrace.unocace.com/confirm-email/");
        ReflectionTestUtils.setField(userService, "passwordResetUrl", "https://inatrace.unocace.com/reset-password/");
    }

    @Test
    void createUser_defaultsLanguageToEsWhenOmittedOrNull() throws ApiException {
        ApiCreateUserRequest omittedReq = new ApiCreateUserRequest();
        omittedReq.email = "qa.omitted@unocace.com";
        omittedReq.password = "Secret1234";
        omittedReq.name = "Ana";
        omittedReq.surname = "Perez";

        assertEquals(Language.ES, omittedReq.language);

        doReturn(null).when(userService).fetchUserByEmail("qa.omitted@unocace.com");
        userService.createUser(omittedReq);

        ApiCreateUserRequest nullReq = new ApiCreateUserRequest();
        nullReq.email = "qa.null@unocace.com";
        nullReq.password = "Secret1234";
        nullReq.name = "Luis";
        nullReq.surname = "Gomez";
        nullReq.language = null;

        doReturn(null).when(userService).fetchUserByEmail("qa.null@unocace.com");
        userService.createUser(nullReq);

        ArgumentCaptor<Object> persistedCaptor = ArgumentCaptor.forClass(Object.class);
        verify(em, atLeastOnce()).persist(persistedCaptor.capture());

        java.util.List<User> persistedUsers = persistedCaptor.getAllValues().stream()
                .filter(User.class::isInstance)
                .map(User.class::cast)
                .toList();

        assertEquals(2, persistedUsers.size());
        assertEquals(Language.ES, persistedUsers.get(0).getLanguage());
        assertEquals(Language.ES, persistedUsers.get(1).getLanguage());
    }

    @Test
    void createUser_inProdSetsConfirmedEmailAndKeepsKeycloakDisabledUntilActivated() throws ApiException {
        ApiCreateUserRequest req = new ApiCreateUserRequest();
        req.email = "Asosiberia8@Gmail.com";
        req.password = "Asosiberia2026";
        req.name = "Jomaira";
        req.surname = "Gonzales";
        req.language = Language.ES;

        doReturn(null).when(userService).fetchUserByEmail("asosiberia8@gmail.com");

        userService.createUser(req);

        ArgumentCaptor<Object> persistedCaptor = ArgumentCaptor.forClass(Object.class);
        verify(em, atLeastOnce()).persist(persistedCaptor.capture());

        User persistedUser = persistedCaptor.getAllValues().stream()
                .filter(User.class::isInstance)
                .map(User.class::cast)
                .findFirst()
                .orElseThrow();

        assertEquals("asosiberia8@gmail.com", persistedUser.getEmail());
        assertEquals(UserStatus.CONFIRMED_EMAIL, persistedUser.getStatus());
        assertTrue(new BCryptPasswordEncoder().matches("Asosiberia2026", persistedUser.getPassword()));

        verify(keycloakUserSyncService).syncUserCreation(
                same(persistedUser),
                eq("Asosiberia2026"),
                eq(false),
                eq(true)
        );
    }

    @Test
    void activateUser_succeedsDirectlyFromUnconfirmed() throws ApiException {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 77L);
        user.setEmail("prueba@local.com");
        user.setName("Prueba");
        user.setSurname("Usuario");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.UNCONFIRMED);

        when(notificationEngine.createConfirmationEmail(anyString(), anyString())).thenReturn("<p>Active</p>");
        userService.activateUser(user);

        assertEquals(UserStatus.ACTIVE, user.getStatus());
        verify(keycloakUserSyncService).syncUserActivation(user);
    }

    @Test
    void createUser_inDemoSyncsExactPasswordAndEnabled() throws ApiException {
        ReflectionTestUtils.setField(userService, "env", "DEMO");
        when(companyQueries.fetchAllActiveCompanies()).thenReturn(Collections.emptyList());

        ApiCreateUserRequest req = new ApiCreateUserRequest();
        req.email = "demo.user@unocace.com";
        req.password = "DemoPass2026!";
        req.name = "Demo";
        req.surname = "User";
        req.language = Language.ES;

        doReturn(null).when(userService).fetchUserByEmail("demo.user@unocace.com");

        userService.createUser(req);

        verify(keycloakUserSyncService).syncUserCreation(
                any(User.class),
                eq("DemoPass2026!"),
                eq(true),
                eq(true)
        );
    }

    @Test
    void lifecycleActions_delegateToKeycloakUserSyncService() throws ApiException {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setEmail("socio@unocace.com");
        user.setName("Juan");
        user.setSurname("Perez");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.UNCONFIRMED);

        userService.confirmUserEmail(user);
        assertEquals(UserStatus.CONFIRMED_EMAIL, user.getStatus());
        verify(keycloakUserSyncService).syncEmailVerified("socio@unocace.com");

        when(notificationEngine.createConfirmationEmail(anyString(), anyString())).thenReturn("<p>Active</p>");
        userService.activateUser(user);
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        verify(keycloakUserSyncService).syncUserActivation(user);

        userService.deactivateUser(user);
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
        verify(keycloakUserSyncService).syncUserDeactivation("socio@unocace.com");

        when(userQueries.fetchUser(42L)).thenReturn(user);
        CustomUserDetails authUser = new CustomUserDetails(42L, "socio@unocace.com", "Juan", "Perez", UserRole.USER);
        ApiUserUpdate updateReq = new ApiUserUpdate();
        updateReq.name = "Juan Carlos";
        updateReq.surname = "Perez Gomez";
        updateReq.language = Language.ES;

        userService.updateProfile(authUser, 42L, updateReq);
        verify(keycloakUserSyncService).syncUserProfile("socio@unocace.com", "Juan Carlos", "Perez Gomez");
    }
}
