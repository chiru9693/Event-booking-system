
package com.workshop.booking.controller;

import com.workshop.booking.dto.AuthDtos.AuthResponse;
import com.workshop.booking.dto.AuthDtos.ForgotPasswordRequest;
import com.workshop.booking.dto.AuthDtos.LoginRequest;
import com.workshop.booking.dto.AuthDtos.RegisterRequest;
import com.workshop.booking.dto.AuthDtos.ResetPasswordRequest;
import com.workshop.booking.dto.AuthDtos.UserSummary;
import com.workshop.booking.security.AuthenticatedUser;
import com.workshop.booking.service.AuthService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request) {

        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<String> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {

        return ResponseEntity.ok(
                authService.forgotPassword(request)
        );
    }

    @PostMapping("/reset-password")
    public ResponseEntity<String> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {

        return ResponseEntity.ok(
                authService.resetPassword(request)
        );
    }

    @GetMapping("/me")
    public ResponseEntity<UserSummary> me(
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(
                new UserSummary(user.id(), user.name(), user.email())
        );
    }
}
