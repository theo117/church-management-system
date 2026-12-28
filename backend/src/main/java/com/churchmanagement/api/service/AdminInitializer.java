package com.churchmanagement.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.domain.Role;
import com.churchmanagement.api.repository.MemberRepository;

/** Creates the first administrator, or replaces the old built-in default password. */
@Component
@Order(2)
public class AdminInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final String email;
    private final String password;

    public AdminInitializer(
            MemberRepository memberRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            @Value("${app.admin.email:admin@church.local}") String email,
            @Value("${app.admin.password:}") String password) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.email = EmailAddress.normalize(email);
        this.password = password;
    }

    @Override
    public void run(String... args) {
        Member admin = memberRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(email).orElse(null);

        if (admin == null) {
            if (!password.isBlank()) {
                admin = new Member();
                admin.setName("Administrator");
                admin.setStatus("active");
                admin.setEmail(email);
                admin.setRole(Role.ADMIN);
                passwordPolicy.setPassword(admin, password);
                memberRepository.save(admin);
                log.info("Administrator account created.");
            } else if (memberRepository.countByRoleAndEnabledTrueAndApprovedTrue(Role.ADMIN) == 0) {
                log.warn("There is no administrator. Set ADMIN_EMAIL and ADMIN_PASSWORD and restart.");
            }
            return;
        }

        if (admin.getRole() != Role.ADMIN) {
            log.warn("ADMIN_EMAIL belongs to an account that is not an administrator; left unchanged.");
        } else if (passwordEncoder.matches(
                PasswordPolicy.OLD_DEFAULT_PASSWORD, admin.getPasswordHash())) {
            if (password.isBlank()) {
                log.warn("The administrator still has the old default password, which is no longer "
                        + "accepted. Set ADMIN_PASSWORD and restart.");
            } else {
                passwordPolicy.setPassword(admin, password);
                memberRepository.save(admin);
                log.info("The administrator's old default password was replaced.");
            }
        }
    }
}
