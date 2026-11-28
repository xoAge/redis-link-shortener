package io.github.xoage.shortener.link;

import io.github.xoage.shortener.code.RedisCodeGenerator;
import io.github.xoage.shortener.redis.RedisKeys;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class LinkFlowIT {

    private static final String URL = "https://example.com";

    private final JedisPool pool = Containers.redisPool();
    private final CachedLinkRepository repository = new CachedLinkRepository(
            new RedisLinkRepository(pool),
            new PostgresLinkRepository(Containers.dataSource()));
    private final LinkService service = new LinkService(
            repository,
            new RedisCodeGenerator(pool),
            UrlValidator.withDefaultRules(),
            new RedisClickCounter(pool));

    @BeforeEach
    void cleanStorages() {
        Containers.flushRedis();
        Containers.clearLinks();
    }

    @Test
    void linkIsServedFromPostgresWhenRedisKeyIsLost() {
        String code = service.shorten(URL, Duration.ofMinutes(5));
        service.open(code);
        try (Jedis jedis = pool.getResource()) {
            jedis.del(RedisKeys.url(code));
        }

        assertThat(service.open(code)).contains(URL);

        assertThat(repository.misses()).isEqualTo(1);
        assertThat(service.stats(code).orElseThrow().clicks()).isEqualTo(2);
    }

    @Test
    void cacheRefillKeepsRemainingTtlOfLink() {
        String code = service.shorten(URL, Duration.ofMinutes(5));
        try (Jedis jedis = pool.getResource()) {
            jedis.del(RedisKeys.url(code));
        }

        service.resolve(code);

        try (Jedis jedis = pool.getResource()) {
            assertThat(jedis.ttl(RedisKeys.url(code))).isBetween(1L, 300L);
        }
    }

    @Test
    void codeCollisionAfterRedisFlushIsResolvedByRetry() {
        String first = service.shorten(URL);
        String second = service.shorten("https://example.org");

        Containers.flushRedis();   // счётчик id:seq сброшен, генератор снова выдаст занятые коды
        String third = service.shorten("https://github.com/xoAge");

        assertThat(third).isNotIn(first, second);
        assertThat(service.resolve(third)).contains("https://github.com/xoAge");
        assertThat(service.resolve(first)).contains(URL);
        assertThat(service.resolve(second)).contains("https://example.org");
    }
}

