package com.abelium.inatrace.security.configuration;

import com.abelium.inatrace.db.entities.common.User;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.service.CustomUserDetailsServiceImpl;
import com.abelium.inatrace.types.UserRole;
import com.abelium.inatrace.types.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KeycloakJwtAuthenticationConverterTest {

    @Mock
    private CustomUserDetailsServiceImpl userDetailsService;

    private KeycloakJwtAuthenticationConverter converter;

    @BeforeEach
    void setUp() {
        converter = new KeycloakJwtAuthenticationConverter(userDetailsService);
    }

    private Jwt buildJwt(Map<String, Object> claims) {
        return new Jwt(
                "token-value",
                Instant.now(),
                Instant.now().plusSeconds(300),
                Map.of("alg", "RS256"),
                claims
        );
    }

    private CustomUserDetails buildUserDetails(String email, UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 13L);
        user.setEmail(email);
        user.setName("Test");
        user.setSurname("User");
        user.setRole(UserRole.USER);
        user.setStatus(status);
        return new CustomUserDetails(user);
    }

    @Test
    void activeUserJwt_authenticatesSuccessfully() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-1", "email", "asosiberia8@gmail.com"));
        when(userDetailsService.loadUserByUsername("asosiberia8@gmail.com"))
                .thenReturn(buildUserDetails("asosiberia8@gmail.com", UserStatus.ACTIVE));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.isAuthenticated());
        assertEquals("asosiberia8@gmail.com", ((CustomUserDetails) auth.getPrincipal()).getUsername());
    }

    @Test
    void deactivatedUserJwt_throwsDisabledException() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-2", "email", "deactivated@unocace.com"));
        when(userDetailsService.loadUserByUsername("deactivated@unocace.com"))
                .thenReturn(buildUserDetails("deactivated@unocace.com", UserStatus.DEACTIVATED));

        assertThrows(DisabledException.class, () -> converter.convert(jwt));
    }

    @Test
    void unconfirmedUserJwt_throwsDisabledException() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-3", "email", "unconfirmed@unocace.com"));
        when(userDetailsService.loadUserByUsername("unconfirmed@unocace.com"))
                .thenReturn(buildUserDetails("unconfirmed@unocace.com", UserStatus.UNCONFIRMED));

        assertThrows(DisabledException.class, () -> converter.convert(jwt));
    }

    @Test
    void confirmedEmailButNotActivatedUserJwt_throwsDisabledException() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-4", "email", "confirmed@unocace.com"));
        when(userDetailsService.loadUserByUsername("confirmed@unocace.com"))
                .thenReturn(buildUserDetails("confirmed@unocace.com", UserStatus.CONFIRMED_EMAIL));

        assertThrows(DisabledException.class, () -> converter.convert(jwt));
    }

    @Test
    void unknownUserJwt_throwsUsernameNotFoundException() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-5", "preferred_username", "unknown@unocace.com"));
        when(userDetailsService.loadUserByUsername("unknown@unocace.com"))
                .thenThrow(new UsernameNotFoundException("Not found"));

        assertThrows(UsernameNotFoundException.class, () -> converter.convert(jwt));
    }

    @Test
    void missingClaimsJwt_throwsUsernameNotFoundException() {
        Jwt jwt = buildJwt(Map.of("sub", "sub-6"));
        assertThrows(UsernameNotFoundException.class, () -> converter.convert(jwt));
    }
}
