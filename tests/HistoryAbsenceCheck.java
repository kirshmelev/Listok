package io.alex.listok;

public final class HistoryAbsenceCheck {
  private static void check(boolean condition) {
    if (!condition) throw new AssertionError();
  }

  public static void main(String[] args) {
    long first = 1760000000000L, period = HistoryAbsence.RETENTION_MS;
    check(HistoryAbsence.first(0, first) == first);
    check(!HistoryAbsence.expired(0, first));
    check(HistoryAbsence.first(first, first + period - 1) == first);
    check(!HistoryAbsence.expired(first, first + period - 1));
    check(HistoryAbsence.expired(first, first + period));
    check(!HistoryAbsence.expired(first, first - 1));
    check(HistoryAbsence.first(first, first - 1) == first - 1);
    // A readable probe clears the marker; its next miss starts a new period.
    check(!HistoryAbsence.expired(0, first + 2 * period));
    check(HistoryAbsence.first(0, first + 2 * period) == first + 2 * period);
    System.out.println("HistoryAbsenceCheck passed");
  }
}
