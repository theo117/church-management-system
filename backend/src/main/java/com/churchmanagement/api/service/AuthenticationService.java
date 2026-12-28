package com.churchmanagement.api.service;

import java.time.Duration;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.churchmanagement.api.config.ApiException;
import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.dto.LoginRequest;
import com.churchmanagement.api.dto.LoginResponse;
import com.churchmanagement.api.repository.MemberRepository;
import com.churchmanagement.api.security.AccountPrincipal;
import com.churchmanagement.api.security.AttemptLimiter;
import com.churchmanagement.api.security.GoogleTokenVerifier;
import com.churchmanagement.api.security.GoogleTokenVerifier.GoogleUser;
import com.churchmanagement.api.security.JwtService;

@Service
public class AuthenticationService {

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int FAILURES_PER_ACCOUNT = 10;
    // Higher, because everyone on the church Wi-Fi shares one address.
    private static final int FAILURES_PER_ADDRESS = 100;

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final JwtService jwtService;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final SignupService signupService;
    private final AttemptLimiter limiter;
    private final String unknownAccountHash;

    public AuthenticationService(
            MemberRepository memberRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            JwtService jwtService,
            GoogleTokenVerifier googleTokenVerifier,
            SignupService signupService,
            AttemptLimiter limiter) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.jwtService = jwtService;
        this.googleTokenVerifier = googleTokenVerifier;
        this.signupService = signupService;
        this.limiter = limiter;
        this.unknownAccountHash = passwordEncoder.encode(PasswordPolicy.randomToken());
    }

    public LoginResponse login(LoginRequest request, String clientAddress) {
        String email = request.getEmail() == null ? "" : request.getEmail().trim();
        String password = request.getPassword() == null ? "" : request.getPassword();
        String accountKey = "login:" + clientAddress + ":" + email.toLowerCase(Locale.ROOT);
        String addressKey = "login:" + clientAddress;

        if (limiter.isBlocked(accountKey, FAILURES_PER_ACCOUNT)
                || limiter.isBlocked(addressKey, FAILURES_PER_ADDRESS)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many sign-in attempts. Please wait 15 minutes and try again.");
        }

        Member member = memberRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(email).orElse(null);
        // Always check a hash, so unknown addresses take as long as known ones.
        boolean matches = passwordEncoder.matches(password,
                member == null ? unknownAccountHash : member.getPasswordHash());

        if (member == null || !matches || !member.isEnabled()) {
            limiter.record(accountKey, LOGIN_WINDOW);
            limiter.record(addressKey, LOGIN_WINDOW);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid email or password.");
        }
        if (password.equals(PasswordPolicy.OLD_DEFAULT_PASSWORD)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PASSWORD_RESET_REQUIRED",
                    "This account still has the old default password. "
                            + "Use \"Forgot password?\" to choose your own.");
        }

        limiter.clear(accountKey);
        return startSession(member);
    }

    public LoginResponse loginWithGoogle(String credential) {
        GoogleUser google = googleTokenVerifier.verify(credential);
        return startSession(memberRepository.findByGoogleSubject(google.subject())
                .orElseGet(() -> linkOrCreate(google)));
    }

    private Member linkOrCreate(GoogleUser google) {
        Member member = memberRepository
                .findFirstByEmailIgnoreCaseOrderByIdAsc(google.email()).orElse(null);
        if (member == null) {
            return signupService.createPending(google.name(), google.email(), google.subject());
        }
        // Joining an existing account needs proof that this person owns the mailbox today.
        if (!google.ownsMailbox() || member.getGoogleSubject() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS",
                    "An account with this email already exists. Sign in with your password instead.");
        }
        member.setGoogleSubject(google.subject());
        return memberRepository.save(member);
    }

    /** Returns a new session, because the change ends all existing ones. */
    public LoginResponse changePassword(String email, String currentPassword, String newPassword) {
        Member member = memberRepository.findByEmail(email).orElseThrow();
        String key = "change-password:" + member.getId();
        if (limiter.isBlocked(key, FAILURES_PER_ACCOUNT)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many attempts. Please wait 15 minutes and try again.");
        }
        if (currentPassword == null
                || !passwordEncoder.matches(currentPassword, member.getPasswordHash())) {
            limiter.record(key, LOGIN_WINDOW);
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD",
                    "Your current password is not correct.");
        }
        passwordPolicy.setPassword(member, newPassword);
        return startSession(memberRepository.save(member));
    }

    private LoginResponse startSession(Member member) {
        if (!member.isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED",
                    "This account is disabled. Please contact the church office.");
        }
        if (!member.isApproved()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PENDING_APPROVAL",
                    "Your account is waiting for an administrator to approve it.");
        }
        return new LoginResponse(jwtService.generateToken(new AccountPrincipal(member)));
    }
}
