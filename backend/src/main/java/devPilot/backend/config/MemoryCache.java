package devPilot.backend.config;

import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Keeps a few things in memory for a short time, so that the database is asked less often. */
public class MemoryCache<K, V> {
    private record Entry<V>(V value, long endsAt) {
    }

    private final int max;
    private final long nanos;
    /** The entry that was not used for the longest time comes first. */
    private final Map<K, Entry<V>> entries = new LinkedHashMap<>(16, 0.75f, true);

    public MemoryCache(int max, Duration time) {
        this.max = max;
        this.nanos = time.toNanos();
    }

    /** Null when it is not in memory, or has been there for too long. */
    public synchronized V get(K key) {
        Entry<V> entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (System.nanoTime() - entry.endsAt() > 0) {
            entries.remove(key);
            return null;
        }
        return entry.value();
    }

    public synchronized void put(K key, V value) {
        entries.put(key, new Entry<>(value, System.nanoTime() + nanos));
        for (Iterator<K> oldest = entries.keySet().iterator(); entries.size() > max; ) {
            oldest.next();
            oldest.remove();
        }
    }

    /** Changes a value that is still in memory. It does not stay any longer because of that. */
    public synchronized void change(K key, UnaryOperator<V> change) {
        if (get(key) != null) {
            entries.computeIfPresent(key, (k, entry) -> new Entry<>(change.apply(entry.value()), entry.endsAt()));
        }
    }

    public synchronized void remove(K key) {
        entries.remove(key);
    }

    public synchronized void clear() {
        entries.clear();
    }
}
