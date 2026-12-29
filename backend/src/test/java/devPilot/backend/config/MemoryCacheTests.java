package devPilot.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class MemoryCacheTests {
    @Test
    void forgetsWhatWasNotUsedForTheLongestTime() {
        MemoryCache<String, Integer> cache = new MemoryCache<>(2, Duration.ofMinutes(1));
        cache.put("a", 1);
        cache.put("b", 2);
        cache.get("a");
        cache.put("c", 3);
        assertThat(cache.get("b")).isNull();
        cache.change("a", value -> value + 10);
        cache.change("b", value -> value + 10);
        assertThat(cache.get("a")).isEqualTo(11);
        assertThat(cache.get("b")).isNull();
        cache.remove("a");
        assertThat(cache.get("a")).isNull();
        assertThat(cache.get("c")).isEqualTo(3);
    }

    @Test
    void forgetsAfterTheTimeIsOver() throws InterruptedException {
        MemoryCache<String, Integer> cache = new MemoryCache<>(2, Duration.ofMillis(20));
        cache.put("a", 1);
        Thread.sleep(40);
        assertThat(cache.get("a")).isNull();
    }
}
