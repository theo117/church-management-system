package com.churchmanagement.api.dto;

import com.churchmanagement.api.domain.Role;

public record AccountResponse(String name, String email, Role role) {}
