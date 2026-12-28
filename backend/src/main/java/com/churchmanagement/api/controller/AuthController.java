package com.churchmanagement.api.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.churchmanagement.api.dto.AccountStatusResponse;
import com.churchmanagement.api.dto.AuthConfigResponse;
import com.churchmanagement.api.dto.EmailRequest;
import com.churchmanagement.api.dto.GoogleLoginRequest;
import com.churchmanagement.api.dto.LoginRequest;
import com.churchmanagement.api.dto.LoginResponse;
import com.churchmanagement.api.dto.RegisterRequest;
import com.churchmanagement.api.dto.SetPasswordRequest;
import com.churchmanagement.api.security.GoogleTokenVerifier;
import com.churchmanagement.api.service.AccountMailer;
import com.churchmanagement.api.service.AuthenticationService;
import com.churchmanagement.api.service.SignupService;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationService authenticationService;
    private final SignupService signupService;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final AccountMailer mailer;

    public AuthController(
            AuthenticationService authenticationService,
            SignupService signupService,
            GoogleTokenVerifier googleTokenVerifier,
            AccountMailer mailer) {
        this.authenticationService = authenticationService;
        this.signupService = signupService;
        this.googleTokenVerifier = googleTokenVerifier;
        this.mailer = mailer;
    }

    /** Tells the login page which options to show. The client ID is public by design. */
    @GetMapping("/config")
    public AuthConfigResponse config() {
        return new AuthConfigResponse(googleTokenVerifier.clientId(), mailer.isEnabled());
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request, HttpServletRequest http) {
        return authenticationService.login(request, http.getRemoteAddr());
    }

    @PostMapping("/google")
    public LoginResponse google(@RequestBody GoogleLoginRequest request) {
        return authenticationService.loginWithGoogle(request.credential());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void register(@RequestBody RegisterRequest request, HttpServletRequest http) {
        signupService.register(request.name(), request.email(), http.getRemoteAddr());
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@RequestBody EmailRequest request, HttpServletRequest http) {
        signupService.requestPasswordReset(request.email(), http.getRemoteAddr());
    }

    @PostMapping("/set-password")
    public AccountStatusResponse setPassword(@RequestBody SetPasswordRequest request) {
        boolean ready = signupService.setPassword(request.token(), request.password());
        return new AccountStatusResponse(ready ? "ACTIVE" : "PENDING_APPROVAL");
    }
}
