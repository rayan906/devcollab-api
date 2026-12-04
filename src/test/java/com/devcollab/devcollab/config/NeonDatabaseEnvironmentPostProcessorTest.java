package com.devcollab.devcollab.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NeonDatabaseEnvironmentPostProcessorTest {

    private final NeonDatabaseEnvironmentPostProcessor processor =
            new NeonDatabaseEnvironmentPostProcessor();

    @Test
    void translatesPooledAndUnpooledNeonUrlsIntoJdbcProperties() {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("dotenv", Map.of(
                "DATABASE_URL", "\"postgresql://neondb_owner:s3cr%40t@ep-test-pooler.ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require\"",
                "DATABASE_URL_UNPOOLED", "postgresql://neondb_owner:s3cr%40t@ep-test.ap-southeast-1.aws.neon.tech/neondb?sslmode=require"
        )));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals(
                "jdbc:postgresql://ep-test-pooler.ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channelBinding=require",
                env.getProperty("spring.datasource.url"));
        assertEquals("neondb_owner", env.getProperty("spring.datasource.username"));
        assertEquals("s3cr@t", env.getProperty("spring.datasource.password"));

        assertEquals(
                "jdbc:postgresql://ep-test.ap-southeast-1.aws.neon.tech/neondb?sslmode=require",
                env.getProperty("spring.flyway.url"));
        assertEquals("neondb_owner", env.getProperty("spring.flyway.user"));
        assertEquals("s3cr@t", env.getProperty("spring.flyway.password"));
    }

    @Test
    void skipsWhenExplicitDbUrlIsProvided() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("DB_URL", "jdbc:postgresql://postgres:5432/devcollab");
        env.setProperty("DATABASE_URL", "postgresql://user:pass@ep-test.aws.neon.tech/neondb?sslmode=require");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertNull(env.getProperty("spring.datasource.url"));
        assertNull(env.getProperty("spring.flyway.url"));
    }

    @Test
    void skipsInTestProfile() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");
        env.setProperty("DATABASE_URL", "postgresql://user:pass@ep-test.aws.neon.tech/neondb?sslmode=require");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertNull(env.getProperty("spring.datasource.url"));
    }
}
