package devPilot.backend.github;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IssueUrlTests {
    @Test
    void findsAnIssueLink() {
        IssueUrl url = IssueUrl.find("Help with https://github.com/Some-One/my.repo/issues/42#issuecomment-1 please");
        assertThat(url).isEqualTo(new IssueUrl("Some-One", "my.repo", 42));
        assertThat(url.isIn("some-one", "MY.repo")).isTrue();
        assertThat(url.isIn("some-one", "other")).isFalse();
        assertThat(IssueUrl.find("https://github.com/a/b/pull/42")).isNull();
        assertThat(IssueUrl.find("issue 42")).isNull();
    }

    @Test
    void knowsWhenThereIsOnlyALink() {
        assertThat(IssueUrl.isOnlyALink(" github.com/a/b/issues/1?x=2 ")).isTrue();
        assertThat(IssueUrl.isOnlyALink("https://github.com/a/b/issues/1 why?")).isFalse();
        assertThat(IssueUrl.isOnlyALink("See https://github.com/a/b/issues/1")).isFalse();
    }
}
