package com.devcollab.devcollab.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Translates Neon libpq connection strings (DATABASE_URL and DATABASE_URL_UNPOOLED)
 * into Spring Boot JDBC datasource and Flyway migration properties.
 */
public class NeonDatabaseEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final String PROPERTY_SOURCE_NAME = "neonDatabaseProperties";

    @Override
    public int getOrder() {
        // Run after ConfigDataEnvironmentPostProcessor has imported .env / .env.local
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (Arrays.asList(environment.getActiveProfiles()).contains("test")) {
            return;
        }

        // Respect explicit JDBC configuration (e.g., Docker Compose DB_URL)
        if (StringUtils.hasText(environment.getProperty("DB_URL"))) {
            return;
        }

        String databaseUrl = stripQuotes(environment.getProperty("DATABASE_URL"));
        if (!isPostgresUri(databaseUrl)) {
            return;
        }

        Map<String, Object> props = new HashMap<>();
        ParsedPostgresUri pooled = parsePostgresUri(databaseUrl);
        props.put("spring.datasource.url", pooled.jdbcUrl());
        if (StringUtils.hasText(pooled.username())) {
            props.put("spring.datasource.username", pooled.username());
        }
        if (pooled.password() != null) {
            props.put("spring.datasource.password", pooled.password());
        }

        String unpooledUrl = stripQuotes(environment.getProperty("DATABASE_URL_UNPOOLED"));
        if (isPostgresUri(unpooledUrl)) {
            ParsedPostgresUri direct = parsePostgresUri(unpooledUrl);
            props.put("spring.flyway.url", direct.jdbcUrl());
            if (StringUtils.hasText(direct.username())) {
                props.put("spring.flyway.user", direct.username());
            }
            if (direct.password() != null) {
                props.put("spring.flyway.password", direct.password());
            }
        }

        environment.getPropertySources().addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, props));
    }

    static ParsedPostgresUri parsePostgresUri(String rawUri) {
        URI uri = URI.create(rawUri);
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new IllegalArgumentException("Postgres URI must include a host");
        }

        int port = uri.getPort();
        String path = uri.getRawPath();
        StringBuilder jdbcUrl = new StringBuilder("jdbc:postgresql://").append(host);
        if (port > 0) {
            jdbcUrl.append(":").append(port);
        }
        jdbcUrl.append(StringUtils.hasText(path) ? path : "/postgres");

        String query = uri.getRawQuery();
        if (StringUtils.hasText(query)) {
            // pgJDBC expects camelCase channelBinding instead of libpq's channel_binding
            String normalizedQuery = query.replace("channel_binding=", "channelBinding=");
            jdbcUrl.append("?").append(normalizedQuery);
        }

        String username = null;
        String password = null;
        String userInfo = uri.getRawUserInfo();
        if (StringUtils.hasText(userInfo)) {
            int colonIdx = userInfo.indexOf(':');
            if (colonIdx >= 0) {
                username = urlDecode(userInfo.substring(0, colonIdx));
                password = urlDecode(userInfo.substring(colonIdx + 1));
            } else {
                username = urlDecode(userInfo);
            }
        }

        return new ParsedPostgresUri(jdbcUrl.toString(), username, password);
    }

    private static boolean isPostgresUri(String value) {
        return StringUtils.hasText(value)
                && (value.startsWith("postgres://") || value.startsWith("postgresql://"));
    }

    private static String stripQuotes(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2
                && ((trimmed.startsWith("\"") && trimmed.endsWith("\""))
                || (trimmed.startsWith("'") && trimmed.endsWith("'")))) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String urlDecode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    record ParsedPostgresUri(String jdbcUrl, String username, String password) {}
}
