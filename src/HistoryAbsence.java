package io.alex.listok;

/** Only failed access probes contribute to background expiry. */
final class HistoryAbsence {
  static final long RETENTION_MS = 7L * 24 * 60 * 60 * 1000;

  private HistoryAbsence() {}

  static long first(long since, long now) {
    return since > 0 && since <= now ? since : now;
  }

  static boolean expired(long since, long now) {
    return since > 0 && since <= now && now - since >= RETENTION_MS;
  }
}
