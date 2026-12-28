package com.churchmanagement.api.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.churchmanagement.api.config.ApiException;
import com.churchmanagement.api.domain.AccountToken;
import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.domain.Role;
import com.churchmanagement.api.dto.PendingMemberResponse;
import com.churchmanagement.api.repository.AccountTokenRepository;
import com.churchmanagement.api.repository.MemberRepository;
import com.churchmanagement.api.security.AttemptLimiter;

/**
 * Self-service accounts. A password is only ever chosen through an emailed link, so nobody
 * can set one for an address they do not own. New accounts then wait for an administrator.
 */
@Service
public class SignupService {

    private static final Duration LINK_LIFETIME = Duration.ofHours(1);
    private static final int EMAILS_PER_RECIPIENT = 3;
    private static final int REQUESTS_PER_ADDRESS = 60;

    private final MemberRepository memberRepository;
    private final AccountTokenRepository tokenRepository;
    private final PasswordPolicy passwordPolicy;
    private final AccountMailer mailer;
    private final AttemptLimiter limiter;

    public SignupService(
            MemberRepository memberRepository,
            AccountTokenRepository tokenRepository,
            PasswordPolicy passwordPolicy,
            AccountMailer mailer,
            AttemptLimiter limiter) {
        this.memberRepository = memberRepository;
        this.tokenRepository = tokenRepository;
        this.passwordPolicy = passwordPolicy;
        this.mailer = mailer;
        this.limiter = limiter;
    }

    /** Behaves the same whether or not the address already has an account. */
    @Transactional
    public void register(String name, String email, String clientAddress) {
        String cleanName = cleanName(name);
        if (cleanName.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Enter your name.");
        }
        String address = EmailAddress.normalize(email);
        if (!mayEmail(address, clientAddress)) {
            return;
        }
        if (memberRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(address).isPresent()) {
            mailer.sendPasswordLink(address, createToken(address, null));
        } else {
            mailer.sendSignupLink(address, createToken(address, cleanName));
        }
    }

    /** Behaves the same whether or not the address has an account. */
    @Transactional
    public void requestPasswordReset(String email, String clientAddress) {
        String address = EmailAddress.normalize(email);
        if (mayEmail(address, clientAddress)
                && memberRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(address).isPresent()) {
            mailer.sendPasswordLink(address, createToken(address, null));
        }
    }

    /** @return true if the account can sign in now, false if it still needs approval. */
    @Transactional
    public boolean setPassword(String rawToken, String password) {
        passwordPolicy.check(password);
        String hash = hash(rawToken == null ? "" : rawToken);
        AccountToken token = tokenRepository.findByTokenHash(hash)
                .filter(found -> found.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(SignupService::invalidLink);
        if (tokenRepository.consume(hash) == 0) {
            throw invalidLink();
        }

        Member member = memberRepository
                .findFirstByEmailIgnoreCaseOrderByIdAsc(token.getEmail()).orElse(null);
        boolean created = member == null;
        if (created) {
            if (token.getName() == null) {
                throw invalidLink(); // The account was removed after the reset was requested.
            }
            member = newPendingMember(token.getName(), token.getEmail());
        }
        passwordPolicy.setPassword(member, password);
        memberRepository.saveAndFlush(member);
        tokenRepository.deleteForEmail(token.getEmail());
        if (created) {
            notifyAdministrators(member);
        }
        return member.isApproved();
    }

    @Transactional
    public Member createPending(String name, String email, String googleSubject) {
        String cleanName = cleanName(name);
        Member member = newPendingMember(cleanName.isEmpty() ? email : cleanName, email);
        member.setGoogleSubject(googleSubject);
        passwordPolicy.setUnusablePassword(member);
        memberRepository.saveAndFlush(member);
        notifyAdministrators(member);
        return member;
    }

    public List<PendingMemberResponse> pending() {
        return memberRepository.findByApprovedFalseOrderByIdAsc().stream()
                .map(member -> new PendingMemberResponse(member.getId(), member.getName(),
                        member.getEmail(), member.getGoogleSubject() != null))
                .toList();
    }

    @Transactional
    public void approve(Long id) {
        Member member = findPending(id);
        member.setApproved(true);
        memberRepository.save(member);
        mailer.sendApproved(member.getEmail());
    }

    @Transactional
    public void decline(Long id) {
        Member member = findPending(id);
        tokenRepository.deleteForEmail(member.getEmail());
        memberRepository.delete(member);
    }

    private Member findPending(Long id) {
        return memberRepository.findById(id)
                .filter(member -> !member.isApproved())
                .orElseThrow();
    }

    private Member newPendingMember(String name, String email) {
        Member member = new Member();
        member.setName(name);
        member.setEmail(email);
        member.setStatus("new");
        member.setRole(Role.MEMBER);
        member.setApproved(false);
        return member;
    }

    private void notifyAdministrators(Member member) {
        memberRepository.findByRoleAndEnabledTrueAndApprovedTrue(Role.ADMIN).stream()
                .map(Member::getEmail)
                .filter(email -> !email.endsWith(".local"))
                .forEach(email -> mailer.sendApprovalNeeded(
                        email, member.getName(), member.getEmail()));
    }

    /** Refuses a busy client, but silently skips an address that has had enough email. */
    private boolean mayEmail(String address, String clientAddress) {
        if (!mailer.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_DISABLED",
                    "Email is not available right now. Please contact the church office.");
        }
        if (!limiter.tryAcquire("email-from:" + clientAddress, REQUESTS_PER_ADDRESS, LINK_LIFETIME)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many requests. Please try again in an hour.");
        }
        return limiter.tryAcquire("email-to:" + address, EMAILS_PER_RECIPIENT, LINK_LIFETIME);
    }

    private String createToken(String email, String name) {
        tokenRepository.deleteExpired(Instant.now());
        String token = PasswordPolicy.randomToken();
        tokenRepository.save(new AccountToken(
                hash(token), email, name, Instant.now().plus(LINK_LIFETIME)));
        return token;
    }

    private static String cleanName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return clean.length() > 100 ? clean.substring(0, 100).trim() : clean;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static ApiException invalidLink() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LINK",
                "This link has expired or was already used. Please request a new one.");
    }
}
