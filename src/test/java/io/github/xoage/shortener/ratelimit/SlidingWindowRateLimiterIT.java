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

class SlidingWindowRateLimiterIT {

    private final JedisPool pool = Containers.redisPool();

    @BeforeEach
    void cleanRedis() {
        Containers.flushRedis();
    }

    @Test
    void allowsUpToLimitThenBlocks() {
        RateLimiter limiter = new SlidingWindowRateLimiter(pool, 3, Duration.ofMinutes(1));

        List<RateLimitResult> results = IntStream.range(0, 4)
                .mapToObj(i -> limiter.tryAcquire("u1"))
                .toList();

        assertThat(results).extracting(RateLimitResult::allowed)
                .containsExactly(true, true, true, false);
        assertThat(results).extracting(RateLimitResult::remaining)
                .containsExactly(2L, 1L, 0L, 0L);
    }

    @Test
    void blockedRequestGetsRetryAfterWithinWindow() {
        Duration window = Duration.ofSeconds(10);
        RateLimiter limiter = new SlidingWindowRateLimiter(pool, 2, window);
        limiter.tryAcquire("u1");
        limiter.tryAcquire("u1");

        RateLimitResult blocked = limiter.tryAcquire("u1");

        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfter()).isPositive().isLessThanOrEqualTo(window);
    }

    @Test
    void windowSlidesInsteadOfResettingAtOnce() throws InterruptedException {
        RateLimiter limiter = new SlidingWindowRateLimiter(pool, 3, Duration.ofSeconds(1));

        assertThat(limiter.tryAcquire("u1").allowed()).isTrue();      // t = 0
        Thread.sleep(600);
        assertThat(limiter.tryAcquire("u1").allowed()).isTrue();      // t = 0,6
        assertThat(limiter.tryAcquire("u1").allowed()).isTrue();      // t = 0,6 - лимит исчерпан
        assertThat(limiter.tryAcquire("u1").allowed()).isFalse();

        Thread.sleep(500);                                            // t = 1,1: первый запрос вышел из окна
        assertThat(limiter.tryAcquire("u1").allowed()).isTrue();      // освободилось ровно одно место
        assertThat(limiter.tryAcquire("u1").allowed()).isFalse();
    }

    @Test
    void storesOnlyAllowedRequests() {
        RateLimiter limiter = new SlidingWindowRateLimiter(pool, 3, Duration.ofMinutes(1));

        IntStream.range(0, 10).forEach(i -> limiter.tryAcquire("u1"));

        try (Jedis jedis = pool.getResource()) {
            assertThat(jedis.zcard(RedisKeys.slidingWindow("u1"))).isEqualTo(3);
            assertThat(jedis.pttl(RedisKeys.slidingWindow("u1"))).isPositive();
        }
    }

    @Test
    void exactlyLimitRequestsPassUnderConcurrentLoad() throws Exception {
        RateLimiter limiter = new SlidingWindowRateLimiter(pool, 50, Duration.ofMinutes(1));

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

