package devPilot.backend.github;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import devPilot.backend.exceptions.BadRequestException;

/** The owner and name from a GitHub link such as https://github.com/spring-projects/spring-boot. */
public record RepoUrl(String owner, String name) {
    private static final Pattern LINK = Pattern.compile(
            "^(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))/([A-Za-z0-9._-]{1,100}?)(?:\\.git)?(?:[/?#].*)?$",
            Pattern.CASE_INSENSITIVE);

    public static RepoUrl parse(String link) {
        Matcher matcher = LINK.matcher(link == null ? "" : link.trim());
        if (!matcher.matches() || matcher.group(2).matches("\\.{1,2}")) {
            throw new BadRequestException("Enter a GitHub repo link like https://github.com/owner/repo");
        }
        return new RepoUrl(matcher.group(1), matcher.group(2));
    }
}
