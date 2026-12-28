package com.churchmanagement.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Sends account emails in the background, so response times reveal nothing about accounts. */
@Service
public class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

    private final JavaMailSender mailSender;
    private final TaskExecutor executor;
    private final String from;
    private final String siteUrl;
    private final boolean logOnly;
    private final boolean enabled;

    public AccountMailer(
            ObjectProvider<JavaMailSender> mailSender,
            TaskExecutor applicationTaskExecutor,
            @Value("${spring.mail.host:}") String host,
            @Value("${app.mail.from:}") String from,
            @Value("${app.mail.log-only:false}") boolean logOnly,
            @Value("${app.frontend-url}") String siteUrl) {
        this.mailSender = mailSender.getIfAvailable();
        this.executor = applicationTaskExecutor;
        this.from = from;
        this.logOnly = logOnly;
        this.siteUrl = siteUrl.replaceAll("/+$", "");
        this.enabled = logOnly || (!host.isBlank() && !from.isBlank() && this.mailSender != null);
        if (!enabled) {
            log.warn("Email is not configured (SMTP_HOST and MAIL_FROM), "
                    + "so email sign-up and password resets are unavailable.");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    // The registrant's name is left out: anyone can type a name and someone else's address.
    public void sendSignupLink(String email, String token) {
        send(email, "Finish creating your account", """
                Hello,

                Use this link to choose a password and finish creating your church account:

                %s

                The link works once and expires in 1 hour. If you did not ask for this,
                you can ignore this email.
                """.formatted(passwordLink(token)));
    }

    public void sendPasswordLink(String email, String token) {
        send(email, "Set your password", """
                Hello,

                You already have a church account. Use this link to choose a new password:

                %s

                The link works once and expires in 1 hour. If you did not ask for this,
                you can ignore this email and nothing will change.
                """.formatted(passwordLink(token)));
    }

    public void sendApprovalNeeded(String adminEmail, String name, String email) {
        send(adminEmail, "A new account is waiting for approval", """
                %s (%s) created an account and is waiting for approval.

                Sign in and open Settings to approve or decline it:

                %s
                """.formatted(name, email, siteUrl));
    }

    public void sendApproved(String email) {
        send(email, "Your account is approved", """
                Hello,

                Your church account has been approved. You can now sign in:

                %s/login.html
                """.formatted(siteUrl));
    }

    // The token follows a '#', so browsers never send it to the web server or its logs.
    private String passwordLink(String token) {
        return siteUrl + "/login.html#set-password=" + token;
    }

    private void send(String to, String subject, String text) {
        if (!enabled) {
            return;
        }
        if (logOnly) {
            log.info("Email to {}: {}\n{}", to, subject, text);
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        executor.execute(() -> {
            try {
                mailSender.send(message);
            } catch (MailException exception) {
                log.error("Could not send \"{}\": {}", subject, exception.getMessage());
            }
        });
    }
}
