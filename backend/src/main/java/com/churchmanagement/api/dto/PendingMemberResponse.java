package com.churchmanagement.api.dto;

public record PendingMemberResponse(Long id, String name, String email, boolean google) {}
