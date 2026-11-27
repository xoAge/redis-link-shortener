package io.github.xoage.shortener.link;

import io.github.xoage.shortener.support.Concurrency;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RedisClickCounterIT {

    private final RedisClickCounter counter = new RedisClickCounter(Containers.redisPool());

    @BeforeEach
    void cleanRedis() {
        Containers.flushRedis();
    }

    @Test
    void unknownCodeHasZeroClicks() {
        assertThat(counter.count("nope")).isZero();
    }

    @Test
    void incrementReturnsNewValue() {
        assertThat(counter.increment("a")).isEqualTo(1);
        assertThat(counter.increment("a")).isEqualTo(2);
        assertThat(counter.count("a")).isEqualTo(2);
    }

    @Test
    void noClicksAreLostUnderConcurrentLoad() throws Exception {
        Concurrency.runParallel(10, () -> {
            for (int i = 0; i < 100; i++) {
                counter.increment("a");
            }
            return null;
        });

        assertThat(counter.count("a")).isEqualTo(1000);
    }
}

