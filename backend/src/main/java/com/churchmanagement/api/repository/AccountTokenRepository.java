package com.churchmanagement.api.repository;

import java.time.Instant;
import java.util.Optional;

import com.churchmanagement.api.domain.AccountToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AccountTokenRepository extends JpaRepository<AccountToken, Long> {

    Optional<AccountToken> findByTokenHash(String tokenHash);

    // Returns 0 if another request already used the link.
    @Modifying
    @Query("delete from AccountToken t where t.tokenHash = :tokenHash")
    int consume(String tokenHash);

    @Modifying
    @Query("delete from AccountToken t where lower(t.email) = lower(:email)")
    void deleteForEmail(String email);

    @Modifying
    @Query("delete from AccountToken t where t.expiresAt < :now")
    void deleteExpired(Instant now);
}
