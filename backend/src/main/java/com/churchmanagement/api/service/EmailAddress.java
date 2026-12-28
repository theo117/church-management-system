package com.churchmanagement.api.service;

import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.churchmanagement.api.config.ApiException;

final class EmailAddress {

    private static final Pattern FORMAT =
            Pattern.compile("[^\\s@<>(),;:\"\\[\\]\\\\]+@[^\\s@<>(),;:\"\\[\\]\\\\]+");

    private EmailAddress() {
    }

    static String normalize(String email) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !FORMAT.matcher(normalized).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL",
                    "Enter a valid email address.");
        }
        return normalized;
    }
}
