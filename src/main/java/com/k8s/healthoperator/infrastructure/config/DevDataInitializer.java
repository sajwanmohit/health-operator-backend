package com.k8s.healthoperator.infrastructure.config;

import com.k8s.healthoperator.adapter.out.persistence.RoleRepository;
import com.k8s.healthoperator.adapter.out.persistence.UserRepository;
import com.k8s.healthoperator.domain.model.Role;
import com.k8s.healthoperator.domain.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@Profile("dev")
@RequiredArgsConstructor
@Slf4j
public class DevDataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userRepository.findByEmail("admin@example.com").isEmpty()) {
            Role adminRole = roleRepository.findByName("ADMIN")
                .orElseGet(() -> roleRepository.save(Role.builder()
                    .name("ADMIN")
                    .description("Full access to all features")
                    .build()));
            Role userRole = roleRepository.findByName("USER")
                .orElseGet(() -> roleRepository.save(Role.builder()
                    .name("USER")
                    .description("Standard user with basic access")
                    .build()));

            User admin = User.builder()
                .username("admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("Admin@123"))
                .firstName("Admin")
                .lastName("User")
                .fullName("Admin User")
                .enabled(true)
                .build();
            admin.getRoles().add(adminRole);
            userRepository.save(admin);
            log.info("Default admin user created: admin@example.com / Admin@123");
        }
    }
}
