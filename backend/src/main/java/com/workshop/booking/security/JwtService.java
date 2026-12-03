package com.workshop.booking.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workshop.booking.config.AppProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@Service
public class JwtService {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public JwtService(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public String generateToken(AuthenticatedUser user) {
        try {
            long now = Instant.now().getEpochSecond();
            long exp = now + properties.getJwt().getExpirationSeconds();

            String headerJson = objectMapper.writeValueAsString(Map.of("alg", "HS256", "typ", "JWT"));
            String payloadJson = objectMapper.writeValueAsString(Map.of(
                    "sub", String.valueOf(user.id()),
                    "email", user.email(),
                    "name", user.name(),
                    "iat", now,
                    "exp", exp
            ));

            String header = URL_ENCODER.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
            String payload = URL_ENCODER.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signingInput = header + "." + payload;
            String signature = sign(signingInput);

            return signingInput + "." + signature;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate JWT", e);
        }
    }

    public Optional<AuthenticatedUser> parseAndVerify(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            String signingInput = parts[0] + "." + parts[1];
            String expectedSig = sign(signingInput);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                return Optional.empty();
            }

            byte[] payloadBytes = URL_DECODER.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});

            Object expObj = claims.get("exp");
            if (!(expObj instanceof Number expNum)) {
                return Optional.empty();
            }
            if (Instant.now().getEpochSecond() >= expNum.longValue()) {
                return Optional.empty();
            }

            Long userId = Long.parseLong(String.valueOf(claims.get("sub")));
            String email = String.valueOf(claims.get("email"));
            String name = String.valueOf(claims.get("name"));
            return Optional.of(new AuthenticatedUser(userId, email, name));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private String sign(String input) throws Exception {
        byte[] secretBytes = properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        Mac mac = Mac.getInstance(HMAC_ALG);
        mac.init(new SecretKeySpec(secretBytes, HMAC_ALG));
        byte[] sig = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        return URL_ENCODER.encodeToString(sig);
    }
}
