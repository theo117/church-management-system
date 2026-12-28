package com.churchmanagement.api.dto;

public record SetPasswordRequest(String token, String password) {}
