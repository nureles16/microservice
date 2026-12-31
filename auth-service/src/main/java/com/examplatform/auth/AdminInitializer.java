package com.examplatform.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Creates the first admin from ADMIN_EMAIL and ADMIN_PASSWORD. An existing account is never changed. */
@Component
public class AdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final AuthService authService;
    private final UserRepository users;
    private final String email;
    private final String password;

    public AdminInitializer(AuthService authService, UserRepository users,
            @Value("${app.admin.email}") String email, @Value("${app.admin.password}") String password) {
        this.authService = authService;
        this.users = users;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.warn("ADMIN_EMAIL or ADMIN_PASSWORD is not set, so no admin was created");
            return;
        }
        if (users.existsByEmail(AuthService.normalize(email))) {
            return;
        }
        try {
            authService.createUser(new CreateUserRequest(email, password, "Administrator"), Role.ADMIN);
            log.info("Created the first admin account");
        } catch (ResponseStatusException e) {
            // Another replica may have created the admin first. Any other problem must stop startup.
            if (!users.existsByEmail(AuthService.normalize(email))) {
                throw e;
            }
        }
    }
}
