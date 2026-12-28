package com.churchmanagement.api.controller;

import java.security.Principal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.dto.AccountResponse;
import com.churchmanagement.api.dto.ChangePasswordRequest;
import com.churchmanagement.api.dto.LoginResponse;
import com.churchmanagement.api.repository.MemberRepository;
import com.churchmanagement.api.service.AuthenticationService;

/** The signed-in user's own account. */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final MemberRepository memberRepository;
    private final AuthenticationService authenticationService;

    public AccountController(
            MemberRepository memberRepository,
            AuthenticationService authenticationService) {
        this.memberRepository = memberRepository;
        this.authenticationService = authenticationService;
    }

    @GetMapping
    public AccountResponse account(Principal principal) {
        Member member = memberRepository.findByEmail(principal.getName()).orElseThrow();
        return new AccountResponse(member.getName(), member.getEmail(), member.getRole());
    }

    @PostMapping("/password")
    public LoginResponse changePassword(
            @RequestBody ChangePasswordRequest request, Principal principal) {
        return authenticationService.changePassword(
                principal.getName(), request.currentPassword(), request.newPassword());
    }
}
