package com.churchmanagement.api.security;

import java.time.Instant;
import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import com.churchmanagement.api.domain.Member;

public class AccountPrincipal extends User {

    private final Instant passwordChangedAt;

    public AccountPrincipal(Member member) {
        super(member.getEmail(),
                member.getPasswordHash() == null ? "" : member.getPasswordHash(),
                member.isEnabled() && member.isApproved(), true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_" + member.getRole().name())));
        this.passwordChangedAt = member.getPasswordChangedAt();
    }

    /** Changing a password signs out every session that started before the change. */
    public boolean acceptsTokenIssuedAt(Instant issuedAt) {
        return passwordChangedAt == null
                || (issuedAt != null && !issuedAt.isBefore(passwordChangedAt));
    }
}
