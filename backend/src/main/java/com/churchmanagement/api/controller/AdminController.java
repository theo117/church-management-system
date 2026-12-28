package com.churchmanagement.api.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.churchmanagement.api.dto.MemberDetailsResponse;
import com.churchmanagement.api.dto.PendingMemberResponse;
import com.churchmanagement.api.dto.RoleChangeRequest;
import com.churchmanagement.api.service.MemberService;
import com.churchmanagement.api.service.SignupService;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final MemberService memberService;
    private final SignupService signupService;

    public AdminController(MemberService memberService, SignupService signupService) {
        this.memberService = memberService;
        this.signupService = signupService;
    }

    @GetMapping
    public String admin() {
        return "Welcome Admin!";
    }

    @GetMapping("/signups")
    public List<PendingMemberResponse> pendingSignups() {
        return signupService.pending();
    }

    @PostMapping("/signups/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveSignup(@PathVariable Long id) {
        signupService.approve(id);
    }

    @DeleteMapping("/signups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void declineSignup(@PathVariable Long id) {
        signupService.decline(id);
    }

    @PutMapping("/members/{id}/role")
    public MemberDetailsResponse changeMemberRole(
            @PathVariable Long id,
            @RequestBody RoleChangeRequest request) {
        if (request == null || request.role() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Role is required");
        }
        return memberService.changeRole(id, request.role());
    }
}