package com.churchmanagement.api.controller;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.churchmanagement.api.dto.MemberDetailsResponse;
import com.churchmanagement.api.dto.MemberRequest;
import com.churchmanagement.api.service.MemberService;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/members")
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public List<MemberDetailsResponse> getAllMembers(HttpServletRequest request) {
        return memberService.getAllMembers().stream()
                .map(member -> visibleTo(request, member))
                .toList();
    }

    @GetMapping("/{id}")
    public MemberDetailsResponse getMember(@PathVariable Long id, HttpServletRequest request) {
        return visibleTo(request, memberService.getMember(id));
    }

    // Members see the directory, but no email address except their own.
    private static MemberDetailsResponse visibleTo(
            HttpServletRequest request, MemberDetailsResponse member) {
        boolean hideEmail = request.isUserInRole("MEMBER")
                && !request.getRemoteUser().equals(member.email());
        return hideEmail ? member.withoutEmail() : member;
    }

    @PostMapping
    public MemberDetailsResponse createMember(
            @RequestBody MemberRequest request) {
        return memberService.createMember(request);
    }
    @PutMapping("/{id}")
public MemberDetailsResponse updateMember(
        @PathVariable Long id,
        @RequestBody MemberRequest request) {

    return memberService.updateMember(id, request);
}

@DeleteMapping("/{id}")
public void deleteMember(@PathVariable Long id) {
    memberService.deleteMember(id);
}

}