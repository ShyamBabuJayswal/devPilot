package devPilot.backend.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import devPilot.backend.exceptions.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RepoUrlTests {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://github.com/octocat/Hello-World", " https://github.com/octocat/Hello-World/ ",
            "github.com/octocat/Hello-World", "https://www.github.com/octocat/Hello-World.git",
            "https://github.com/octocat/Hello-World/tree/main/src?x=1#top"})
    void acceptsRepoLinks(String link) {
        assertThat(RepoUrl.parse(link)).isEqualTo(new RepoUrl("octocat", "Hello-World"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "hello", "https://github.com/octocat", "https://gitlab.com/a/b", "https://evil.com/github.com/a/b",
            "https://github.com.evil.com/a/b", "https://github.com/a/..", "https://github.com/a/b%2Fc"})
    void rejectsOtherLinks(String link) {
        assertThatThrownBy(() -> RepoUrl.parse(link)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void choosesUsefulFiles() {
        assertThat(FileFilter.accepts("src/Main.java")).isTrue();
        assertThat(FileFilter.accepts("Dockerfile")).isTrue();
        assertThat(FileFilter.accepts("web/node_modules/x/index.js")).isFalse();
        assertThat(FileFilter.accepts("package-lock.json")).isFalse();
        assertThat(FileFilter.accepts("logo.png")).isFalse();
        assertThat(FileFilter.accepts("java")).isFalse();
    }
}
