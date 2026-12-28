package com.churchmanagement.api.dto;

import com.churchmanagement.api.domain.Role;

public record MemberDetailsResponse(
        Long id,
        String name,
        String email,
        String status,
        String ministry,
        String smallGroup,
        String lastAttended,
        Role role,
        boolean enabled
) {
    public MemberDetailsResponse withoutEmail() {
        return new MemberDetailsResponse(
                id, name, null, status, ministry, smallGroup, lastAttended, role, enabled);
    }
}