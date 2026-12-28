package com.churchmanagement.api.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.churchmanagement.api.config.ApiException;
import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.domain.Role;
import com.churchmanagement.api.dto.MemberDetailsResponse;
import com.churchmanagement.api.dto.MemberRequest;
import com.churchmanagement.api.repository.AccountTokenRepository;
import com.churchmanagement.api.repository.MemberRepository;

/** The member directory. Sign-ups that are not approved yet are not part of it. */
@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final AccountTokenRepository tokenRepository;
    private final PasswordPolicy passwordPolicy;

    public MemberService(
            MemberRepository memberRepository,
            AccountTokenRepository tokenRepository,
            PasswordPolicy passwordPolicy) {
        this.memberRepository = memberRepository;
        this.tokenRepository = tokenRepository;
        this.passwordPolicy = passwordPolicy;
    }

    public List<MemberDetailsResponse> getAllMembers() {
        return memberRepository.findByApprovedTrue().stream().map(this::toResponse).toList();
    }

    public MemberDetailsResponse getMember(Long id) {
        return toResponse(find(id));
    }

    public MemberDetailsResponse createMember(MemberRequest request) {
        Member member = new Member();
        member.setEmail(availableEmail(request.email(), null));
        copyDetails(request, member);
        member.setRole(Role.MEMBER);
        // The member chooses a password with "Create account", "Forgot password?" or Google.
        passwordPolicy.setUnusablePassword(member);
        return toResponse(memberRepository.save(member));
    }

    @Transactional
    public MemberDetailsResponse updateMember(Long id, MemberRequest request) {
        Member member = find(id);
        String email = EmailAddress.normalize(request.email());
        if (!email.equalsIgnoreCase(member.getEmail())) {
            // Whoever controls the address can reset the password.
            requireAdminForStaffAccount(member);
            availableEmail(email, id);
            tokenRepository.deleteForEmail(member.getEmail());
            member.setEmail(email);
            member.setGoogleSubject(null);
        }
        copyDetails(request, member);
        return toResponse(memberRepository.save(member));
    }

    @Transactional
    public void deleteMember(Long id) {
        Member member = find(id);
        requireAdminForStaffAccount(member);
        keepOneAdministrator(member);
        tokenRepository.deleteForEmail(member.getEmail());
        memberRepository.delete(member);
    }

    public MemberDetailsResponse changeRole(Long id, Role role) {
        Member member = find(id);
        if (role != Role.ADMIN) {
            keepOneAdministrator(member);
        }
        member.setRole(role);
        return toResponse(memberRepository.save(member));
    }

    private Member find(Long id) {
        return memberRepository.findByIdAndApprovedTrue(id).orElseThrow();
    }

    private void copyDetails(MemberRequest request, Member member) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Enter a name.");
        }
        member.setName(request.name().trim());
        member.setStatus(request.status());
        member.setMinistry(request.ministry());
        member.setSmallGroup(request.smallGroup());
        member.setLastAttended(request.lastAttended());
    }

    private String availableEmail(String requested, Long ownId) {
        String email = EmailAddress.normalize(requested);
        memberRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(email)
                .filter(existing -> !existing.getId().equals(ownId))
                .ifPresent(existing -> {
                    throw new ApiException(HttpStatus.CONFLICT, "EMAIL_IN_USE",
                            "Another account already uses this email.");
                });
        return email;
    }

    private void requireAdminForStaffAccount(Member member) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        boolean isAdmin = caller != null && caller.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (member.getRole() != Role.MEMBER && !isAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_ONLY",
                    "Only an administrator can do this to a staff account.");
        }
    }

    private void keepOneAdministrator(Member member) {
        if (member.getRole() == Role.ADMIN
                && memberRepository.countByRoleAndEnabledTrueAndApprovedTrue(Role.ADMIN) <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN",
                    "The last administrator cannot be removed.");
        }
    }

    private MemberDetailsResponse toResponse(Member member) {
        return new MemberDetailsResponse(
                member.getId(),
                member.getName(),
                member.getEmail(),
                member.getStatus(),
                member.getMinistry(),
                member.getSmallGroup(),
                member.getLastAttended(),
                member.getRole(),
                member.isEnabled());
    }
}
