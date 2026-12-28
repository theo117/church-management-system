package com.churchmanagement.api.security;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import com.churchmanagement.api.config.ApiException;

/** Checks the ID token that "Sign in with Google" gives the browser. */
@Component
public class GoogleTokenVerifier {

    private static final String KEYS_URL = "https://www.googleapis.com/oauth2/v3/certs";
    private static final Set<String> ISSUERS =
            Set.of("https://accounts.google.com", "accounts.google.com");

    /**
     * @param ownsMailbox true when Google itself runs the mailbox (Gmail or Workspace).
     *     Other addresses were only checked once, when the Google account was created.
     */
    public record GoogleUser(String subject, String email, String name, boolean ownsMailbox) {}

    private final String clientId;
    private final JwtDecoder decoder;

    @Autowired
    public GoogleTokenVerifier(@Value("${app.google.client-id:}") String clientId) {
        this(clientId.trim(), NimbusJwtDecoder.withJwkSetUri(KEYS_URL).build());
    }

    GoogleTokenVerifier(String clientId, NimbusJwtDecoder decoder) {
        this.clientId = clientId;
        decoder.setJwtValidator(validator(clientId));
        this.decoder = decoder;
    }

    private static OAuth2TokenValidator<Jwt> validator(String clientId) {
        return new DelegatingOAuth2TokenValidator<>(List.of(
                new JwtTimestampValidator(),
                new JwtClaimValidator<Object>("iss",
                        issuer -> issuer != null && ISSUERS.contains(issuer.toString())),
                new JwtClaimValidator<List<String>>("aud",
                        audience -> audience != null && audience.contains(clientId))));
    }

    public String clientId() {
        return clientId;
    }

    public GoogleUser verify(String credential) {
        if (clientId.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_DISABLED",
                    "Google sign-in is not available.");
        }
        if (credential == null || credential.isBlank()) {
            throw rejected();
        }

        Jwt token;
        try {
            token = decoder.decode(credential);
        } catch (BadJwtException exception) {
            throw rejected();
        } catch (JwtException exception) {
            // Google's signing keys could not be fetched; the token may be fine.
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_UNAVAILABLE",
                    "Google could not be reached. Please try again.");
        }

        String email = token.getClaimAsString("email");
        if (token.getSubject() == null || email == null
                || !Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified"))) {
            throw rejected();
        }
        email = email.trim().toLowerCase(Locale.ROOT);
        boolean ownsMailbox = email.endsWith("@gmail.com") || token.hasClaim("hd");
        return new GoogleUser(token.getSubject(), email, token.getClaimAsString("name"), ownsMailbox);
    }

    private static ApiException rejected() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_REJECTED",
                "Google sign-in failed. Please try again.");
    }
}
