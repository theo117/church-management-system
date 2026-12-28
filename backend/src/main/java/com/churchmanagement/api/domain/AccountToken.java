package com.churchmanagement.api.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** A single-use emailed link that lets the owner of an address choose a password. */
@Entity
public class AccountToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Only a hash is stored, so a database leak does not expose usable links.
    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private String email;

    // Set for sign-ups; null for password resets, which never create an account.
    private String name;

    @Column(nullable = false)
    private Instant expiresAt;

    protected AccountToken() {
    }

    public AccountToken(String tokenHash, String email, String name, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.email = email;
        this.name = name;
        this.expiresAt = expiresAt;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
