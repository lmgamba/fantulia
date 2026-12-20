package com.fantulia.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.zaxxer.hikari.HikariConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

// @SpringJUnitConfig: runs the test inside a Spring context. The
// ConfigDataApplicationContextInitializer makes that context load
// application.yml and the active profile's file the same way the real app
// does, without starting a web server or a database, so this test is fast.
// @ActiveProfiles("prod"): activates application-prod.yml. A misspelled or
// deleted profile file would otherwise fail silently and leave the API
// listening on every network interface.
@SpringJUnitConfig(
        classes = ProdProfileConfigTest.Config.class,
        initializers = ConfigDataApplicationContextInitializer.class)
@ActiveProfiles("prod")
class ProdProfileConfigTest {

    // @EnableConfigurationProperties: binds the `server.*` properties into a
    // ServerProperties bean so the test can read what the profile resolved to.
    @EnableConfigurationProperties(ServerProperties.class)
    static class Config {
    }

    @Autowired
    private ServerProperties serverProperties;

    @Autowired
    private Environment environment;

    @Test
    void prodProfileBindsTheApiToLoopbackOnly() {
        assertThat(serverProperties.getAddress())
                .as("server.address must be set in application-prod.yml, otherwise the API listens on every network interface")
                .isNotNull();
        assertThat(serverProperties.getAddress().getHostAddress()).isEqualTo("127.0.0.1");
    }

    @Test
    void prodProfileLetsTheConnectionPoolDrainSoTheDatabaseCanScaleToZero() {
        // Binding into a real HikariConfig (what Spring Boot does for
        // spring.datasource.hikari.*) means a misspelled key leaves the Hikari
        // default (-1 = "same as maximum") in place and fails the assertion below.
        HikariConfig pool = Binder.get(environment)
                .bind("spring.datasource.hikari", Bindable.ofInstance(new HikariConfig()))
                .get();

        assertThat(pool.getMinimumIdle())
                .as("with the default fixed-size pool, connections are recycled every few minutes and Neon never suspends its compute, which burned the free monthly allowance in ~17 days")
                .isZero();
        assertThat(pool.getMaximumPoolSize()).isEqualTo(5);
        assertThat(pool.getIdleTimeout()).isEqualTo(60_000L);
    }
}
