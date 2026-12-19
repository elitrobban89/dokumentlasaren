package se.elitrobban.dokumentlasaren.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SystemControllerTest {

    @Test
    void valkeyVisasFöreRedis() {
        assertThat(SystemController.cacheVersion("# Server\r\nredis_version:7.2.4\r\nserver_name:valkey\r\nvalkey_version:8.1.4\r\n"))
                .isEqualTo("Valkey 8.1.4");
        assertThat(SystemController.cacheVersion("# Server\r\nredis_version:8.2.1\r\n")).isEqualTo("Redis 8.2.1");
        assertThat(SystemController.cacheVersion(null)).isNull();
    }

    @Test
    void commitenKortasTillSjuTecken() {
        assertThat(SystemController.shortCommit("4eb9436aa0012345")).isEqualTo("4eb9436");
        assertThat(SystemController.shortCommit(null)).isNull();
    }
}
