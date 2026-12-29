package devPilot.backend.github;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A link such as https://github.com/spring-projects/spring-boot/issues/123. */
public record IssueUrl(String owner, String name, long number) {
    private static final Pattern LINK = Pattern.compile(
            "(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9-]{1,39})/([A-Za-z0-9._-]{1,100})/issues/(\\d{1,9})\\b",
            Pattern.CASE_INSENSITIVE);

    /** The first issue link in a text, or null. */
    public static IssueUrl find(String text) {
        Matcher matcher = LINK.matcher(text);
        return matcher.find()
                ? new IssueUrl(matcher.group(1), matcher.group(2), Long.parseLong(matcher.group(3))) : null;
    }

    /** True when the text is a link and nothing else. */
    public static boolean isOnlyALink(String text) {
        Matcher matcher = LINK.matcher(text.strip());
        return matcher.lookingAt() && !text.strip().substring(matcher.end()).matches("(?s).*\\s.*");
    }

    public boolean isIn(String owner, String name) {
        return this.owner.equalsIgnoreCase(owner) && this.name.equalsIgnoreCase(name);
    }
}
