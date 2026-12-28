package devPilot.backend.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Comparator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class FileFilterTests {
    @Test
    void putsTheMostUsefulFilesFirst() {
        assertThat(Stream.of("src/test/java/AppTests.java", "docs/guide.md", "web/button.test.tsx", "src/App.java",
                        "package.json", "README.md", "web/latest.ts")
                .sorted(Comparator.comparingInt(FileFilter::rank)))
                .containsExactly("README.md", "src/App.java", "web/latest.ts", "docs/guide.md", "package.json",
                        "src/test/java/AppTests.java", "web/button.test.tsx");
    }

    @Test
    void skipsGeneratedFilesAndLargeData() {
        assertThat(FileFilter.accepts("src/api.generated.ts")).isFalse();
        assertThat(FileFilter.accepts("web/app.min.js")).isFalse();
        assertThat(FileFilter.accepts("src/App.java")).isTrue();
        assertThat(FileFilter.looksLikeData("data/cities.json", 50_000)).isTrue();
        assertThat(FileFilter.looksLikeData("package.json", 3_000)).isFalse();
        assertThat(FileFilter.looksLikeData("src/App.java", 50_000)).isFalse();
    }
}
