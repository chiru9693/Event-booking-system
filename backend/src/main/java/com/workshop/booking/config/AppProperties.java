
package com.workshop.booking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private long holdTtlSeconds = 120;
    private long sweeperIntervalMs = 5000;
    private Cors cors = new Cors();
    private Reset reset = new Reset();

    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }

    public long getHoldTtlSeconds() { return holdTtlSeconds; }
    public void setHoldTtlSeconds(long value) { this.holdTtlSeconds = value; }

    public long getSweeperIntervalMs() { return sweeperIntervalMs; }
    public void setSweeperIntervalMs(long value) { this.sweeperIntervalMs = value; }

    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }

    public Reset getReset() { return reset; }
    public void setReset(Reset reset) { this.reset = reset; }

    public static class Jwt {
        private String secret;
        private long expirationSeconds = 86400;

        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }

        public long getExpirationSeconds() { return expirationSeconds; }
        public void setExpirationSeconds(long value) { this.expirationSeconds = value; }
    }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:5173");

        public List<String> getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class Reset {
        private String frontendUrl = "http://localhost:5173";
        private long tokenExpirationMinutes = 15;

        public String getFrontendUrl() { return frontendUrl; }
        public void setFrontendUrl(String frontendUrl) {
            this.frontendUrl = frontendUrl;
        }

        public long getTokenExpirationMinutes() {
            return tokenExpirationMinutes;
        }
        public void setTokenExpirationMinutes(long value) {
            this.tokenExpirationMinutes = value;
        }
    }
}
