package com.ticketing.api.config;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.EnumSet;

@Configuration
@Profile("!test")
public class DataSeeder {

    @Bean
    public CommandLineRunner seedUsers(UserRepository userRepository, PasswordEncoder encoder) {
        return args -> {
            if (userRepository.count() > 0) return;
            userRepository.save(new User("admin@ticketing.dev", encoder.encode("Admin123!"), EnumSet.of(Role.ADMIN)));
            userRepository.save(new User("organizer@ticketing.dev", encoder.encode("Organizer123!"), EnumSet.of(Role.ORGANIZER)));
            userRepository.save(new User("customer@ticketing.dev", encoder.encode("Customer123!"), EnumSet.of(Role.CUSTOMER)));
        };
    }
}
