package com.olalla.plantplan.security;

import com.olalla.plantplan.config.JwtProperties;
import com.olalla.plantplan.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtStartupTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(context -> {
                var sources = context.getEnvironment().getPropertySources();
                sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
            })
            .withUserConfiguration(JwtConfiguration.class);

    @Test
    void rejectsMissingSigningKey() {
        assertStartupFailure(contextRunner, "Set PLANTPLAN_JWT_SECRET to a Base64-encoded signing key");
    }

    @Test
    void rejectsBlankSigningKey() {
        assertStartupFailure(withEnvironmentKey(" "), "Set PLANTPLAN_JWT_SECRET to a Base64-encoded signing key");
    }

    @Test
    void rejectsMalformedBase64() {
        assertStartupFailure(withEnvironmentKey("invalid!"), "PLANTPLAN_JWT_SECRET must be valid Base64");
    }

    @Test
    void rejectsKeysShorterThan32Bytes() {
        assertStartupFailure(withEnvironmentKey(randomKey(31)),
                "PLANTPLAN_JWT_SECRET must contain at least 32 bytes before Base64 encoding");
    }

    @Test
    void acceptsEnvironmentKeyAndInvalidatesPreviousTokensAfterRotation() {
        String originalKey = randomKey(32);
        String replacementKey = randomKey(32);

        withEnvironmentKey(originalKey).run(originalContext -> {
            assertThat(originalContext).hasNotFailed();
            JwtService original = originalContext.getBean(JwtService.class);
            String originalToken = original.generateToken(42L, Role.USER, 3);
            assertThat(original.readSession(originalToken)).hasValueSatisfying(session -> {
                assertThat(session.userId()).isEqualTo(42L);
                assertThat(session.credentialVersion()).isEqualTo(3);
                assertThat(session.fingerprint()).hasSize(64);
            });

            withEnvironmentKey(replacementKey).run(replacementContext -> {
                assertThat(replacementContext).hasNotFailed();
                JwtService replacement = replacementContext.getBean(JwtService.class);
                assertThat(replacement.readSession(originalToken)).isEmpty();
                assertThat(replacement.readSession(replacement.generateToken(42L, Role.USER, 3))).isPresent();
            });
        });
    }

    private ApplicationContextRunner withEnvironmentKey(String key) {
        return contextRunner
                .withPropertyValues("plantplan.jwt.expiration=3600")
                .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of("PLANTPLAN_JWT_SECRET", key))));
    }

    private static void assertStartupFailure(ApplicationContextRunner runner, String message) {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseMessage(message);
        });
    }

    private static String randomKey(int bytes) {
        byte[] key = new byte[bytes];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(JwtProperties.class)
    @Import(JwtService.class)
    static class JwtConfiguration {
    }
}
