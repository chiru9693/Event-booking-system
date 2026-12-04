
package com.workshop.booking.service;

import com.workshop.booking.config.AppProperties;
import com.workshop.booking.domain.AppUser;
import com.workshop.booking.domain.PasswordResetToken;
import com.workshop.booking.dto.AuthDtos.AuthResponse;
import com.workshop.booking.dto.AuthDtos.ForgotPasswordRequest;
import com.workshop.booking.dto.AuthDtos.LoginRequest;
import com.workshop.booking.dto.AuthDtos.RegisterRequest;
import com.workshop.booking.dto.AuthDtos.ResetPasswordRequest;
import com.workshop.booking.dto.AuthDtos.UserSummary;
import com.workshop.booking.exception.ApiException;
import com.workshop.booking.repository.PasswordResetTokenRepository;
import com.workshop.booking.repository.UserRepository;
import com.workshop.booking.security.AuthenticatedUser;
import com.workshop.booking.security.JwtService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JavaMailSender mailSender;
    private final AppProperties appProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            PasswordResetTokenRepository resetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JavaMailSender mailSender,
            AppProperties appProperties) {

        this.userRepository = userRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.mailSender = mailSender;
        this.appProperties = appProperties;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_EXISTS",
                    "An account with this email already exists."
            );
        }

        String hash = passwordEncoder.encode(req.password());

        AppUser user = userRepository.save(
                new AppUser(req.name().trim(), normalizedEmail, hash, Instant.now())
        );

        return buildAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);

        AppUser user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS",
                        "Invalid email or password."
                ));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_CREDENTIALS",
                    "Invalid email or password."
            );
        }

        return buildAuthResponse(user);
    }

    @Transactional
    public String forgotPassword(ForgotPasswordRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);

        Optional<AppUser> optionalUser =
                userRepository.findByEmailIgnoreCase(normalizedEmail);

        // Same response whether the email exists or not.
        if (optionalUser.isEmpty()) {
            return "If an account exists for this email, a password reset link will be sent.";
        }

        AppUser user = optionalUser.get();

        // Remove any previously issued reset tokens for this user.
        resetTokenRepository.deleteAllByUser(user);

        // Generate a cryptographically secure token.
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);

        String rawToken = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);

        String tokenHash = sha256(rawToken);

        long expiryMinutes =
                appProperties.getReset().getTokenExpirationMinutes();

        PasswordResetToken resetToken = new PasswordResetToken(
                user,
                tokenHash,
                Instant.now().plus(expiryMinutes, ChronoUnit.MINUTES),
                Instant.now()
        );

        resetTokenRepository.save(resetToken);

        String frontendUrl = appProperties.getReset()
                .getFrontendUrl()
                .replaceAll("/+$", "");

        String resetLink = frontendUrl + "/?resetToken=" + rawToken;

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(user.getEmail());
            message.setSubject("CohortSeat - Password Reset");
            message.setText(
                    "Hello " + user.getName() + ",\n\n"
                    + "We received a request to reset your CohortSeat password.\n\n"
                    + "Open the link below to choose a new password:\n"
                    + resetLink + "\n\n"
                    + "This link expires in " + expiryMinutes + " minutes "
                    + "and can only be used once.\n\n"
                    + "If you did not request this, you can ignore this email."
            );

            mailSender.send(message);

        } catch (MailException ex) {
            // Do not expose the reset token in the API response or logs.
            log.error("Password reset email could not be sent. Check SMTP configuration.");
        }

        return "If an account exists for this email, a password reset link will be sent.";
    }

    @Transactional
    public String resetPassword(ResetPasswordRequest req) {
        String tokenHash = sha256(req.token());

        PasswordResetToken resetToken =
                resetTokenRepository.findByTokenHash(tokenHash)
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.BAD_REQUEST,
                                "INVALID_RESET_TOKEN",
                                "Invalid or expired password reset link."
                        ));

        if (resetToken.isUsed() ||
                resetToken.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_RESET_TOKEN",
                    "Invalid or expired password reset link."
            );
        }

        AppUser user = resetToken.getUser();

        user.updatePasswordHash(
                passwordEncoder.encode(req.newPassword())
        );

        userRepository.save(user);

        resetToken.markUsed();
        resetTokenRepository.save(resetToken);

        return "Password has been reset successfully. Please log in.";
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));

            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }

            return hex.toString();

        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available.", ex);
        }
    }

    private AuthResponse buildAuthResponse(AppUser user) {
        AuthenticatedUser principal = new AuthenticatedUser(
                user.getId(),
                user.getEmail(),
                user.getName()
        );

        String token = jwtService.generateToken(principal);

        return new AuthResponse(
                token,
                new UserSummary(user.getId(), user.getName(), user.getEmail())
        );
    }
}
