package com.churchmanagement.api.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.churchmanagement.api.config.ApiException;
import com.churchmanagement.api.domain.Member;

@Component
public class PasswordPolicy {

    /** Earlier versions gave every account this password, so it is no longer accepted. */
    static final String OLD_DEFAULT_PASSWORD = "ChangeMe123!";

    private static final int MIN_LENGTH = 10;
    private static final int MAX_BYTES = 72; // bcrypt ignores anything longer
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasswordEncoder passwordEncoder;

    public PasswordPolicy(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    public void check(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_LENGTH) {
            throw weak("Use a password of at least " + MIN_LENGTH + " characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw weak("Use a password of " + MAX_BYTES + " characters or fewer.");
        }
        if (password.equals(OLD_DEFAULT_PASSWORD)) {
            throw weak("Choose a different password.");
        }
    }

    public void setPassword(Member member, String password) {
        check(password);
        member.setPasswordHash(passwordEncoder.encode(password));
        // Session tokens record whole seconds, so compare whole seconds.
        member.setPasswordChangedAt(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    /** For accounts whose owner has not chosen a password: nobody can sign in with one. */
    public void setUnusablePassword(Member member) {
        member.setPasswordHash(passwordEncoder.encode(randomToken()));
    }

    static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ApiException weak(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", message);
    }
}
