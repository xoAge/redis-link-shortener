package io.github.xoage.shortener.code;

import io.github.xoage.shortener.support.Concurrency;
import io.github.xoage.shortener.support.Containers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RedisCodeGeneratorIT {

    private final RedisCodeGenerator generator = new RedisCodeGenerator(Containers.redisPool());

    @BeforeEach
    void cleanRedis() {
        Containers.flushRedis();
    }

    @Test
    void codesStartFromSixCharactersAndGoInOrder() {
        assertThat(generator.next()).isEqualTo("100001");
        assertThat(generator.next()).isEqualTo("100002");
    }

    @Test
    void codesAreUniqueUnderConcurrentLoad() throws Exception {
        List<List<String>> perThread = Concurrency.runParallel(8, () -> {
            List<String> codes = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                codes.add(generator.next());
            }
            return codes;
        });

        List<String> all = perThread.stream().flatMap(List::stream).toList();
        assertThat(all).hasSize(1600).doesNotHaveDuplicates();
    }
}

