package pat;

/** Shared, deterministic resource limits; no unbounded program execution. */
final class PatLimits {
    static final int SOURCE_BYTES = 2 * 1024 * 1024;
    static final int MAX_LINES = 100_000;
    static final int MAX_DEPTH = 32;
    static final int MAX_FRAMES = 256;
    static final long MAX_WORK = 32_000_000;
    private long remaining = MAX_WORK;

    void spend(long amount) {
        if (amount < 0 || amount > remaining) throw new IllegalArgumentException("PAT work budget exceeded");
        remaining -= amount;
    }

    static void checkSource(String source) {
        if (source.length() > SOURCE_BYTES || source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > SOURCE_BYTES) {
            throw new IllegalArgumentException("PAT source exceeds 2 MiB");
        }
    }
}
