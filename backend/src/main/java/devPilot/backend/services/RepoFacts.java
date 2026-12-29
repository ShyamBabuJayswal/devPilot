package devPilot.backend.services;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import devPilot.backend.config.MemoryCache;
import devPilot.backend.dto.Dtos.FileView;
import devPilot.backend.dto.Dtos.Overview;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.RepoStatus;
import devPilot.backend.rag.ChunkStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** A short description of a whole repo: its size, languages and folders. It is counted, not written by an AI. */
@Component
@RequiredArgsConstructor
public class RepoFacts {
    private static final int MAX_LANGUAGES = 6;
    private static final int MAX_FOLDERS = 25;

    private final ChunkStore chunks;
    private final OverviewService overviews;
    private final MemoryCache<String, List<FileView>> files = new MemoryCache<>(20, Duration.ofMinutes(10));
    private final MemoryCache<String, String> texts = new MemoryCache<>(40, Duration.ofMinutes(10));

    /** All indexed files, in path order. */
    public List<FileView> files(CodeRepo repo) {
        if (repo.getStatus() != RepoStatus.READY) {
            return chunks.files(repo.getId(), Integer.MAX_VALUE); // It still changes.
        }
        List<FileView> known = files.get(key(repo));
        if (known == null) {
            known = List.copyOf(chunks.files(repo.getId(), Integer.MAX_VALUE));
            files.put(key(repo), known);
        }
        return known;
    }

    public String text(CodeRepo repo) {
        String text = texts.get(key(repo));
        if (text == null) {
            text = describe(files(repo), repo.isTruncated(),
                    overviews.find(repo).map(Overview::summary).orElse(null));
            texts.put(key(repo), text);
        }
        return text;
    }

    static String describe(List<FileView> files, boolean truncated, String summary) {
        Map<String, Integer> lines = new TreeMap<>();
        Map<String, Integer> folders = new TreeMap<>();
        for (FileView file : files) {
            String name = file.path().substring(file.path().lastIndexOf('/') + 1);
            int dot = name.lastIndexOf('.');
            lines.merge(dot > 0 ? name.substring(dot + 1).toLowerCase() : "other", file.lines(), Integer::sum);
            int slash = file.path().lastIndexOf('/');
            folders.merge(slash < 0 ? "(top folder)" : file.path().substring(0, slash), 1, Integer::sum);
        }
        Comparator<Map.Entry<String, Integer>> largest = Map.Entry.<String, Integer>comparingByValue().reversed();
        String languages = lines.entrySet().stream().sorted(largest).limit(MAX_LANGUAGES)
                .map(entry -> entry.getKey() + " " + entry.getValue()).collect(Collectors.joining(", "));
        String places = folders.entrySet().stream().sorted(largest).limit(MAX_FOLDERS)
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + " (" + entry.getValue() + ")").collect(Collectors.joining("\n"));
        return (summary == null ? "" : "What it does: " + summary + "\n")
                + "Size: %d files with about %d lines%s\nLines by file type: %s\nLargest folders (files in each):\n%s"
                .formatted(files.size(), files.stream().mapToInt(FileView::lines).sum(),
                        truncated ? ". Only the most useful files were read, so the project is larger" : "",
                        languages, places);
    }

    private static String key(CodeRepo repo) {
        return repo.getId() + "@" + repo.getCommitSha();
    }
}
