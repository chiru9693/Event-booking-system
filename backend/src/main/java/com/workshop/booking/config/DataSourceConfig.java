package com.workshop.booking.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

@Configuration
public class DataSourceConfig {

    @Bean
    public DataSource dataSource(Environment env) {
        String springUrl = env.getProperty("spring.datasource.url");
        if (springUrl != null && !springUrl.isBlank()) {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(springUrl);
            String user = env.getProperty("spring.datasource.username");
            String pass = env.getProperty("spring.datasource.password");
            if (user != null) config.setUsername(user);
            if (pass != null) config.setPassword(pass);
            String driver = env.getProperty("spring.datasource.driver-class-name");
            if (driver != null && !driver.isBlank()) config.setDriverClassName(driver);
            config.setMaximumPoolSize(10);
            return new HikariDataSource(config);
        }

        String databaseUrl = env.getProperty("DATABASE_URL");
        if (databaseUrl != null && !databaseUrl.isBlank()) {
            return buildPostgresDataSource(databaseUrl.trim());
        }

        // Local development fallback: file-persisted H2 in PostgreSQL compatibility mode
        HikariConfig h2 = new HikariConfig();
        h2.setJdbcUrl("jdbc:h2:file:./data/workshopdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH");
        h2.setDriverClassName("org.h2.Driver");
        h2.setUsername("sa");
        h2.setPassword("");
        h2.setMaximumPoolSize(10);
        return new HikariDataSource(h2);
    }

    private DataSource buildPostgresDataSource(String rawUrl) {
        if (rawUrl.startsWith("jdbc:")) {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(rawUrl);
            config.setDriverClassName("org.postgresql.Driver");
            config.setMaximumPoolSize(10);
            return new HikariDataSource(config);
        }

        String normalized = rawUrl.startsWith("postgres://")
                ? "postgresql://" + rawUrl.substring("postgres://".length())
                : rawUrl;

        URI uri = URI.create(normalized);
        String host = uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 5432;
        String path = uri.getRawPath();
        String query = uri.getRawQuery();

        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://")
                .append(host)
                .append(':')
                .append(port)
                .append(path != null ? path : "");
        if (query != null && !query.isBlank()) {
            jdbc.append('?').append(query);
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbc.toString());
        config.setDriverClassName("org.postgresql.Driver");
        config.setMaximumPoolSize(10);

        String userInfo = uri.getRawUserInfo();
        if (userInfo != null && !userInfo.isBlank()) {
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                config.setUsername(URLDecoder.decode(userInfo.substring(0, colon), StandardCharsets.UTF_8));
                config.setPassword(URLDecoder.decode(userInfo.substring(colon + 1), StandardCharsets.UTF_8));
            } else {
                config.setUsername(URLDecoder.decode(userInfo, StandardCharsets.UTF_8));
            }
        }
        return new HikariDataSource(config);
    }
}
