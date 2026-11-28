package io.github.xoage.shortener.link;

import io.github.xoage.shortener.exception.DuplicateCodeException;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class PostgresLinkRepositoryIT {

    private static final String URL = "https://example.com";

    private final PostgresLinkRepository repository =
            new PostgresLinkRepository(Containers.dataSource());

    @BeforeEach
    void cleanTable() {
        Containers.clearLinks();
    }

    @Test
    void savedLinkIsFoundWithRemainingTtl() {
        repository.save("abc", URL, Duration.ofMinutes(5));

        assertThat(repository.findUrl("abc")).contains(URL);
        assertThat(repository.remainingTtl("abc").orElseThrow())
                .isBetween(Duration.ofSeconds(290), Duration.ofMinutes(5));
    }

    @Test
    void duplicateCodeThrowsDomainException() {
        repository.save("abc", URL, Duration.ofMinutes(5));

        assertThatThrownBy(() -> repository.save("abc", "https://other.com", Duration.ofMinutes(5)))
                .isInstanceOf(DuplicateCodeException.class);
        assertThat(repository.findUrl("abc")).contains(URL);
    }

    @Test
    void expiredLinkIsNotReturned() {
        repository.save("abc", URL, Duration.ofSeconds(1));

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(repository.findUrl("abc")).isEmpty());
        assertThat(repository.remainingTtl("abc")).isEmpty();
    }

    @Test
    void unknownCodeIsEmpty() {
        assertThat(repository.findUrl("nope")).isEmpty();
        assertThat(repository.remainingTtl("nope")).isEmpty();
    }
}

