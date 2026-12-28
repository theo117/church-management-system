package com.churchmanagement.api.dto;

public record ChangePasswordRequest(String currentPassword, String newPassword) {}
