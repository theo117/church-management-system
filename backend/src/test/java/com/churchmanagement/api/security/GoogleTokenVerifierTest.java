package com.churchmanagement.api.security;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.churchmanagement.api.config.ApiException;

import io.jsonwebtoken.Jwts;

class GoogleTokenVerifierTest {
    private static final String CLIENT_ID = "church.apps.googleusercontent.com";
    private static KeyPair googleKeys;
    private static KeyPair otherKeys;

    @BeforeAll
    static void createKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        googleKeys = generator.generateKeyPair();
        otherKeys = generator.generateKeyPair();
    }

    @Test
    void acceptsAGenuineTokenFromEitherIssuerSpelling() {
        var user = verifier(CLIENT_ID).verify(token(googleKeys, Map.of()));
        assertEquals("google-1", user.subject());
        assertEquals("person@gmail.com", user.email());
        assertTrue(user.ownsMailbox());
        verifier(CLIENT_ID).verify(token(googleKeys, Map.of("iss", "accounts.google.com")));
    }

    @Test
    void onlyGmailAndWorkspaceProveMailboxOwnership() {
        Map<String, Object> outside = Map.of("email", "person@example.test");
        assertFalse(verifier(CLIENT_ID).verify(token(googleKeys, outside)).ownsMailbox());
        assertTrue(verifier(CLIENT_ID).verify(token(googleKeys,
                Map.of("email", "person@example.test", "hd", "example.test"))).ownsMailbox());
    }

    @Test
    void rejectsForgedForeignExpiredAndUnverifiedTokens() {
        assertRejected(token(otherKeys, Map.of()));
        assertRejected(token(googleKeys, Map.of("aud", "another-app")));
        assertRejected(token(googleKeys, Map.of("iss", "https://evil.test")));
        assertRejected(token(googleKeys, Map.of("email_verified", false)));
        assertRejected(token(googleKeys, Map.of("exp", Date.from(Instant.now().minusSeconds(3600)))));
        assertRejected("not-a-token");
        assertRejected(null);
    }

    @Test
    void isUnavailableWithoutAClientId() {
        ApiException error = assertThrows(ApiException.class,
                () -> verifier("").verify(token(googleKeys, Map.of())));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
    }

    private static void assertRejected(String token) {
        ApiException error = assertThrows(ApiException.class, () -> verifier(CLIENT_ID).verify(token));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    private static GoogleTokenVerifier verifier(String clientId) {
        return new GoogleTokenVerifier(clientId,
                NimbusJwtDecoder.withPublicKey((RSAPublicKey) googleKeys.getPublic()).build());
    }

    private static String token(KeyPair keys, Map<String, Object> changes) {
        Map<String, Object> claims = new HashMap<>(Map.of(
                "iss", "https://accounts.google.com",
                "aud", CLIENT_ID,
                "sub", "google-1",
                "email", "Person@Gmail.com",
                "email_verified", true,
                "name", "A Person",
                "iat", new Date(),
                "exp", Date.from(Instant.now().plusSeconds(3600))));
        claims.putAll(changes);
        return Jwts.builder().claims(claims).signWith(keys.getPrivate(), Jwts.SIG.RS256).compact();
    }
}
