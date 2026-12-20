package com.gigfinder.config;

import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.Role;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.Optional;

@Configuration
@Slf4j
public class DataSeeder {

    /** Demo accounts for local development only: their passwords are public in the README. */
    @Bean
    @Profile("dev")
    public CommandLineRunner seedDefaultUsers(UserRepository userRepository,
                                              ClientProfileRepository clientProfileRepository,
                                              PasswordEncoder passwordEncoder) {
        return args -> {
            ensureUser(userRepository, passwordEncoder,
                    "Admin", "admin@test.com", "7000000000", "admin1234", Role.ADMIN);

            Optional<User> clientOpt = ensureUser(userRepository, passwordEncoder,
                    "Client User", "user@test.com", "7000000001", "secret12", Role.CLIENT);
            clientOpt.ifPresent(client -> clientProfileRepository.findByUser(client).orElseGet(() ->
                    clientProfileRepository.save(ClientProfile.builder()
                            .user(client)
                            .address("N/A")
                            .locationLat(BigDecimal.ZERO)
                            .locationLng(BigDecimal.ZERO)
                            .build())));
        };
    }

    /**
     * Outside dev, creates the first admin from ADMIN_EMAIL / ADMIN_PHONE / ADMIN_PASSWORD
     * when all are set. Does nothing if that email already exists.
     */
    @Bean
    @Profile("!dev")
    public CommandLineRunner bootstrapAdmin(UserRepository userRepository,
                                            PasswordEncoder passwordEncoder,
                                            @Value("${app.bootstrap-admin.email:}") String email,
                                            @Value("${app.bootstrap-admin.phone:}") String phone,
                                            @Value("${app.bootstrap-admin.password:}") String password) {
        return args -> {
            if (email.isBlank() || phone.isBlank() || password.isBlank()) {
                return;
            }
            if (password.length() < 12) {
                throw new IllegalStateException("ADMIN_PASSWORD must be at least 12 characters");
            }
            if (userRepository.findByEmail(email).isEmpty()) {
                ensureUser(userRepository, passwordEncoder, "Admin", email, phone, password, Role.ADMIN);
                log.info("Created bootstrap admin {}", email);
            }
        };
    }

    private Optional<User> ensureUser(UserRepository userRepository,
                                      PasswordEncoder passwordEncoder,
                                      String name,
                                      String email,
                                      String phone,
                                      String rawPassword,
                                      Role role) {
        return userRepository.findByEmail(email).or(() -> Optional.of(userRepository.save(User.builder()
                .name(name)
                .email(email)
                .phone(phone)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .role(role)
                .build())));
    }
}
