package com.churchmanagement.api.service;

import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.domain.Role;
import com.churchmanagement.api.repository.MemberRepository;
import com.churchmanagement.api.security.AccountPrincipal;
import com.churchmanagement.api.security.GoogleTokenVerifier;
import com.churchmanagement.api.security.GoogleTokenVerifier.GoogleUser;
import com.churchmanagement.api.security.JwtService;
import com.jayway.jsonpath.JsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:account-flow;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.admin.password=integration-admin-pass",
        "JWT_SECRET=integration-test-runtime-key-2a5d90b327f84211"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AccountFlowTest {
    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private MemberRepository members;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JwtService jwtService;
    @MockBean private AccountMailer mailer;
    @MockBean private GoogleTokenVerifier google;

    private String email;
    private String clientAddress;

    @BeforeEach
    void setUp() {
        String id = UUID.randomUUID().toString();
        email = "person-" + id + "@gmail.com";
        clientAddress = id; // Keeps attempt limits separate between tests.
        when(mailer.isEnabled()).thenReturn(true);
    }

    @Test
    void signupNeedsTheEmailedLinkAndThenApproval() throws Exception {
        post("/api/auth/register", "{'name':'New Person','email':' " + email.toUpperCase() + "'}", null)
                .andExpect(status().isNoContent());
        assertTrue(members.findByEmail(email).isEmpty());
        String link = signupLink();

        post("/api/auth/set-password", "{'token':'" + link + "','password':'short'}", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        setPassword(link, PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        setPassword(link, "another-long-password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LINK"));
        login(PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PENDING_APPROVAL"));

        String admin = tokenFor(save(Role.ADMIN));
        send(HttpMethod.GET, "/api/members", null, admin)
                .andExpect(jsonPath("$[*].email", not(hasItem(email))));
        send(HttpMethod.GET, "/api/admin/signups", null, admin)
                .andExpect(jsonPath("$[*].email", hasItem(email)));
        Member pending = members.findByEmail(email).orElseThrow();
        String approve = "/api/admin/signups/" + pending.getId() + "/approve";
        post(approve, "{}", tokenFor(save(Role.SECRETARY))).andExpect(status().isForbidden());
        post(approve, "{}", tokenFor(pending)).andExpect(status().isUnauthorized());
        post(approve, "{}", admin).andExpect(status().isNoContent());
        post(approve, "{}", admin).andExpect(status().isNotFound());

        String session = JsonPath.read(login(PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");
        send(HttpMethod.GET, "/api/account", null, session)
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("MEMBER"));
    }

    @Test
    void declinedSignupIsRemovedButApprovedMembersCannotBeDeclined() throws Exception {
        String admin = tokenFor(save(Role.ADMIN));
        Member pending = member(Role.MEMBER);
        pending.setApproved(false);
        pending = members.saveAndFlush(pending);
        send(HttpMethod.DELETE, "/api/admin/signups/" + pending.getId(), null, admin)
                .andExpect(status().isNoContent());
        assertTrue(members.findById(pending.getId()).isEmpty());

        Member approved = save(Role.MEMBER);
        send(HttpMethod.DELETE, "/api/admin/signups/" + approved.getId(), null, admin)
                .andExpect(status().isNotFound());
        assertTrue(members.findById(approved.getId()).isPresent());
    }

    @Test
    void registeringAKnownAddressLooksTheSameAndOnlyEmailsItsOwner() throws Exception {
        Member member = save(Role.MEMBER);
        email = member.getEmail();
        post("/api/auth/register", "{'name':'Impostor','email':'" + email + "'}", null)
                .andExpect(status().isNoContent());
        verify(mailer, never()).sendSignupLink(any(), any());
        setPassword(passwordLink(), PASSWORD).andExpect(jsonPath("$.status").value("ACTIVE"));
        assertEquals("Test User", members.findByEmail(email).orElseThrow().getName());
        login(PASSWORD).andExpect(status().isOk());
    }

    @Test
    void resetRevealsNothingLimitsEmailAndEndsOldSessions() throws Exception {
        post("/api/auth/forgot-password", "{'email':'" + email + "'}", null)
                .andExpect(status().isNoContent());
        verify(mailer, never()).sendPasswordLink(any(), any());

        Member member = save(Role.MEMBER);
        email = member.getEmail();
        String oldSession = io.jsonwebtoken.Jwts.builder().subject(email)
                .issuedAt(new java.util.Date(System.currentTimeMillis() - 5000))
                .expiration(new java.util.Date(System.currentTimeMillis() + 60_000))
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "integration-test-runtime-key-2a5d90b327f84211".getBytes()))
                .compact();
        send(HttpMethod.GET, "/api/account", null, oldSession).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            post("/api/auth/forgot-password", "{'email':'" + email + "'}", null)
                    .andExpect(status().isNoContent());
        }
        verify(mailer, times(3)).sendPasswordLink(eq(email), any());
        setPassword(passwordLink(), PASSWORD).andExpect(status().isOk());
        send(HttpMethod.GET, "/api/account", null, oldSession).andExpect(status().isUnauthorized());
    }

    @Test
    void oldDefaultPasswordNoLongerSignsIn() throws Exception {
        Member member = member(Role.MEMBER);
        member.setPasswordHash(encoder.encode("ChangeMe123!"));
        email = members.saveAndFlush(member).getEmail();
        login("ChangeMe123!").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_RESET_REQUIRED"));

        String staff = tokenFor(save(Role.SECRETARY));
        email = "added-" + email;
        post("/api/members", "{'name':'Added','email':'" + email + "'}", staff)
                .andExpect(status().isOk());
        login("ChangeMe123!").andExpect(status().isUnauthorized());
        post("/api/members", "{'name':'Again','email':'" + email.toUpperCase() + "'}", staff)
                .andExpect(status().isConflict());
        send(HttpMethod.GET, "/api/members/999999", null, staff).andExpect(status().isNotFound());
    }

    @Test
    void repeatedFailuresAreBlocked() throws Exception {
        email = save(Role.MEMBER).getEmail();
        for (int i = 0; i < 10; i++) {
            login("wrong").andExpect(status().isUnauthorized());
        }
        login(PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void googleCreatesPendingAccountsAndLinksProvenOnes() throws Exception {
        google("g-" + email, email, true).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PENDING_APPROVAL"));
        Member created = members.findByEmail(email).orElseThrow();
        assertFalse(created.isApproved());
        google("g-" + email, email, true).andExpect(status().isForbidden());

        Member existing = save(Role.MEMBER);
        google("g-2-" + email, existing.getEmail(), false).andExpect(status().isConflict());
        google("g-2-" + email, existing.getEmail(), true).andExpect(status().isOk());
        google("g-3-" + email, existing.getEmail(), true).andExpect(status().isConflict());
        google("g-2-" + email, "renamed@gmail.com", true).andExpect(status().isOk());

        Member disabled = member(Role.MEMBER);
        disabled.setEnabled(false);
        disabled = members.saveAndFlush(disabled);
        google("g-4-" + email, disabled.getEmail(), true).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void staffCannotTakeOverOrRemoveStaffAccounts() throws Exception {
        Member admin = save(Role.ADMIN);
        String secretary = tokenFor(save(Role.SECRETARY));
        String path = "/api/members/" + admin.getId();
        send(HttpMethod.PUT, path, "{'name':'A','email':'" + email + "'}", secretary)
                .andExpect(status().isForbidden());
        send(HttpMethod.DELETE, path, null, secretary).andExpect(status().isForbidden());
        send(HttpMethod.PUT, path, "{'name':'Renamed','email':'" + admin.getEmail() + "'}", secretary)
                .andExpect(status().isOk());
        send(HttpMethod.PUT, path, "{'name':'A','email':'" + email + "'}", tokenFor(admin))
                .andExpect(status().isOk());
    }

    @Test
    void changingPasswordNeedsTheCurrentOne() throws Exception {
        Member member = save(Role.MEMBER);
        email = member.getEmail();
        String session = tokenFor(member);
        post("/api/account/password", "{'currentPassword':'wrong','newPassword':'" + PASSWORD + "'}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        String fresh = JsonPath.read(post("/api/account/password",
                "{'currentPassword':'original-password','newPassword':'" + PASSWORD + "'}", session)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        send(HttpMethod.GET, "/api/account", null, fresh).andExpect(status().isOk());
        login(PASSWORD).andExpect(status().isOk());
        post("/api/account/password", "{}", null).andExpect(status().isUnauthorized());
    }

    private String signupLink() {
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendSignupLink(eq(email), token.capture());
        return token.getValue();
    }

    private String passwordLink() {
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce()).sendPasswordLink(eq(email), token.capture());
        return token.getValue();
    }

    private Member member(Role role) {
        Member member = new Member("Test User", "active", "Choir", "North", "Jun 1");
        member.setEmail(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@gmail.com");
        member.setPasswordHash(encoder.encode("original-password"));
        member.setRole(role);
        return member;
    }

    private Member save(Role role) {
        return members.saveAndFlush(member(role));
    }

    private String tokenFor(Member member) {
        return jwtService.generateToken(new AccountPrincipal(member));
    }

    private ResultActions login(String password) throws Exception {
        return post("/api/auth/login", "{'email':'" + email + "','password':'" + password + "'}", null);
    }

    private ResultActions setPassword(String token, String password) throws Exception {
        return post("/api/auth/set-password",
                "{'token':'" + token + "','password':'" + password + "'}", null);
    }

    private ResultActions google(String subject, String address, boolean ownsMailbox) throws Exception {
        when(google.verify("credential"))
                .thenReturn(new GoogleUser(subject, address, "Google Person", ownsMailbox));
        return post("/api/auth/google", "{'credential':'credential'}", null);
    }

    private ResultActions post(String path, String body, String token) throws Exception {
        return send(HttpMethod.POST, path, body, token);
    }

    private ResultActions send(HttpMethod method, String path, String body, String token) throws Exception {
        var builder = request(method, path).with(http -> {
            http.setRemoteAddr(clientAddress);
            return http;
        });
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body.replace((char) 39, (char) 34));
        }
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(builder);
    }
}
