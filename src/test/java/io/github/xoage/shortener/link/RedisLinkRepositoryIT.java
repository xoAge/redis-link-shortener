package io.github.xoage.shortener.link;

import io.github.xoage.shortener.redis.RedisKeys;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class RedisLinkRepositoryIT {

    private static final String URL = "https://example.com";

    private final JedisPool pool = Containers.redisPool();
    private final RedisLinkRepository repository = new RedisLinkRepository(pool);
    private final RedisClickCounter counter = new RedisClickCounter(pool);

    @BeforeEach
    void cleanRedis() {
        Containers.flushRedis();
    }

    @Test
    void savedLinkIsFoundWithRemainingTtl() {
        repository.save("abc", URL, Duration.ofMinutes(5));

        assertThat(repository.findUrl("abc")).contains(URL);
        assertThat(repository.remainingTtl("abc").orElseThrow())
                .isBetween(Duration.ofSeconds(290), Duration.ofMinutes(5));
    }

    @Test
    void linkDisappearsAfterTtl() {
        repository.save("abc", URL, Duration.ofSeconds(1));

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(repository.findUrl("abc")).isEmpty());
    }

    @Test
    void clickCounterIsCreatedTogetherWithLinkAndHasTtl() {
        repository.save("abc", URL, Duration.ofMinutes(5));

        try (Jedis jedis = pool.getResource()) {
            assertThat(jedis.get(RedisKeys.clicks("abc"))).isEqualTo("0");
            assertThat(jedis.ttl(RedisKeys.clicks("abc"))).isPositive();
        }
    }

    @Test
    void repeatedSaveDoesNotResetClicks() {
        repository.save("abc", URL, Duration.ofMinutes(5));
        counter.increment("abc");
        counter.increment("abc");

        repository.save("abc", URL, Duration.ofMinutes(5));

        assertThat(counter.count("abc")).isEqualTo(2);
    }

    @Test
    void unknownCodeIsEmpty() {
        assertThat(repository.findUrl("nope")).isEmpty();
        assertThat(repository.remainingTtl("nope")).isEmpty();
    }
}

