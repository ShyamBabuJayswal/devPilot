package devPilot.backend.entity;

public enum RepoStatus {
    PENDING, DOWNLOADING, INDEXING, READY, FAILED;

    public boolean isRunning() {
        return this == PENDING || this == DOWNLOADING || this == INDEXING;
    }
}
