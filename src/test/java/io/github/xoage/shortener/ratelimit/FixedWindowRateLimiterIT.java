package io.github.xoage.shortener.ratelimit;

import io.github.xoage.shortener.redis.RedisKeys;
import io.github.xoage.shortener.support.Concurrency;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class FixedWindowRateLimiterIT {

    private final JedisPool pool = Containers.redisPool();

    @BeforeEach
    void cleanRedis() {
        Containers.flushRedis();
    }

    @Test
    void allowsUpToLimitThenBlocks() {
        RateLimiter limiter = new FixedWindowRateLimiter(pool, 3, Duration.ofMinutes(1));

        List<RateLimitResult> results = IntStream.range(0, 4)
                .mapToObj(i -> limiter.tryAcquire("u1"))
                .toList();

        assertThat(results).extracting(RateLimitResult::allowed)
                .containsExactly(true, true, true, false);
        assertThat(results).extracting(RateLimitResult::remaining)
                .containsExactly(2L, 1L, 0L, 0L);
        assertThat(results.get(3).retryAfter()).isPositive();
    }

    @Test
    void clientsHaveIndependentLimits() {
        RateLimiter limiter = new FixedWindowRateLimiter(pool, 1, Duration.ofMinutes(1));

        assertThat(limiter.tryAcquire("u1").allowed()).isTrue();
        assertThat(limiter.tryAcquire("u1").allowed()).isFalse();
        assertThat(limiter.tryAcquire("u2").allowed()).isTrue();
    }

    @Test
    void allowsRequestsAgainAfterWindowEnds() {
        RateLimiter limiter = new FixedWindowRateLimiter(pool, 1, Duration.ofSeconds(1));
        limiter.tryAcquire("u1");
        assertThat(limiter.tryAcquire("u1").allowed()).isFalse();

        await().atMost(Duration.ofSeconds(5))
                .until(() -> limiter.tryAcquire("u1").allowed());
    }

    @Test
    void keyWithoutTtlIsHealedByLuaScript() {
        String key = RedisKeys.fixedWindow("stuck");
        try (Jedis jedis = pool.getResource()) {
            jedis.set(key, "10");   // «вечный» ключ
        }
        RateLimiter limiter = new FixedWindowRateLimiter(pool, 5, Duration.ofMinutes(1));

        limiter.tryAcquire("stuck");

        try (Jedis jedis = pool.getResource()) {
            assertThat(jedis.pttl(key)).isPositive();
        }
    }

    @Test
    void exactlyLimitRequestsPassUnderConcurrentLoad() throws Exception {
        RateLimiter limiter = new FixedWindowRateLimiter(pool, 50, Duration.ofMinutes(1));

        long allowed = Concurrency.runParallel(10, () -> {
            long count = 0;
            for (int i = 0; i < 10; i++) {
                if (limiter.tryAcquire("u1").allowed()) {
                    count++;
                }
            }
            return count;
        }).stream().mapToLong(Long::longValue).sum();

        assertThat(allowed).isEqualTo(50);
    }
}