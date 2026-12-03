package com.workshop.booking.service;

import com.workshop.booking.domain.AppUser;
import com.workshop.booking.dto.AuthDtos.AuthResponse;
import com.workshop.booking.dto.AuthDtos.LoginRequest;
import com.workshop.booking.dto.AuthDtos.RegisterRequest;
import com.workshop.booking.dto.AuthDtos.UserSummary;
import com.workshop.booking.exception.ApiException;
import com.workshop.booking.repository.UserRepository;
import com.workshop.booking.security.AuthenticatedUser;
import com.workshop.booking.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "An account with this email already exists.");
        }

        String hash = passwordEncoder.encode(req.password());
        AppUser user = userRepository.save(new AppUser(req.name().trim(), normalizedEmail, hash, Instant.now()));
        return buildAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        AppUser user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password."));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password.");
        }

        return buildAuthResponse(user);
    }

    private AuthResponse buildAuthResponse(AppUser user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getEmail(), user.getName());
        String token = jwtService.generateToken(principal);
        return new AuthResponse(token, new UserSummary(user.getId(), user.getName(), user.getEmail()));
    }
}
