package dev.clausework;

import static dev.clausework.Policy.*;

import dev.clausework.Evaluator.Context;
import java.math.*;
import java.time.*;
import java.util.*;

/** Paired rollout experiment. Each applicant has a snapshot for every family. */
public final class Study {
  private Study() {}

  public static final int SIZE = 5000;
  public static final String SEED = "grid-01", CORPUS = "gold-01";

  public record Pair(Input input, Decision before, Decision after) {}

  public record Change(
      String account,
      String segment,
      Action action,
      String before,
      String after,
      String delta,
      String why) {}

  public record Segment(
      int accounts,
      int higher,
      int lower,
      int lost,
      int gained,
      int held,
      int released,
      String delta) {}

  public record Report(
      String baseline,
      String candidate,
      LocalDate effective,
      int population,
      int evaluations,
      int changed,
      int goldenCompared,
      int goldenChanged,
      Map<Action, Integer> families,
      Map<String, Segment> segments,
      Segment total,
      List<Pair> largest,
      List<Change> changes,
      long p50Micros,
      long p95Micros,
      long p99Micros,
      String currency) {}

  public static List<Policy> extend(Policy base, LocalDate end) {
    return List.of(
        new Policy(base.id(), base.start(), end, base.author(), base.reason(), base.rules()));
  }

  public static Input sample(
      int i, Action action, Policy base, Policy proposed, CalendarData calendar) {
    int tenure = i / 4 % 25;
    LocalDate day =
        proposed
            .start()
            .plusDays(
                Math.min(
                    106,
                    java.time.temporal.ChronoUnit.DAYS.between(proposed.start(), proposed.end())));
    LocalDate window = day;
    while (!calendar.open(window)) window = window.minusDays(1);
    boolean retained = i / 100 % 2 == 0;
    return new Input(
        "SIM-" + (10000 + i),
        action,
        day,
        TYPES.get(i % 4),
        "USD",
        retained ? base.id() : proposed.id(),
        List.of(),
        Integer.toString((i * 37 + 81) % 2601),
        Integer.toString(i * 53 % 4200),
        "0",
        "0",
        window,
        LocalTime.NOON,
        tenure,
        26,
        true,
        i % 17 == 0,
        day.withDayOfMonth(1),
        "Product");
  }

  public static Input baseline(Input x, Policy base) {
    return new Input(
        x.label(),
        x.action(),
        x.asOf(),
        x.type(),
        x.currency(),
        base.id(),
        List.of(),
        x.balance(),
        x.amount(),
        x.daily(),
        x.monthly(),
        x.window(),
        x.time(),
        x.months(),
        x.age(),
        x.verified(),
        x.flagged(),
        x.since(),
        x.product());
  }

  public static boolean differs(Decision a, Decision b) {
    return !a.outcome().equals(b.outcome()) || !Objects.equals(a.amount(), b.amount());
  }

  public static BigDecimal delta(Decision a, Decision b) {
    return a.amount() == null || b.amount() == null
        ? new BigDecimal("0.00")
        : b.amount().subtract(a.amount());
  }

  static class Counts {
    int accounts, higher, lower, lost, gained, held, released;
    BigDecimal amount = new BigDecimal("0.00");

    void add(Action act, Decision a, Decision b, BigDecimal diff) {
      if (act == Action.Fee) {
        accounts++;
        if (diff.signum() > 0) higher++;
        if (diff.signum() < 0) lower++;
      }
      if (a.outcome().equals("Eligible") && b.outcome().equals("Ineligible")) lost++;
      if (a.outcome().equals("Ineligible") && b.outcome().equals("Eligible")) gained++;
      if (!a.outcome().equals("Held") && b.outcome().equals("Held")) held++;
      if (a.outcome().equals("Held")
          && !b.outcome().equals("Held")
          && !b.outcome().equals("Needs review")) released++;
      amount = amount.add(diff);
    }

    Segment result() {
      return new Segment(
          accounts, higher, lower, lost, gained, held, released, amount.toPlainString());
    }
  }

  public static Report run(Policy base, Policy proposed, CalendarData cal, List<Golden> golden) {
    Context left = new Context(extend(base, proposed.end()), cal, null),
        right = new Context(List.of(base, proposed), cal, null);
    var counts = new LinkedHashMap<String, Counts>();
    TYPES.forEach(t -> counts.put(t, new Counts()));
    var families = new EnumMap<Action, Integer>(Action.class);
    for (Action a : Action.values()) families.put(a, 0);
    Counts all = new Counts();
    var changes = new ArrayList<Change>();
    var examples = new ArrayList<Pair>();
    long[] latency = new long[SIZE * Action.values().length];
    int index = 0;
    for (int i = 0; i < SIZE; i++)
      for (Action a : Action.values()) {
        Input x = sample(i, a, base, proposed, cal);
        Decision before = left.evaluate(baseline(x, base));
        long start = System.nanoTime();
        Decision after = right.evaluate(x);
        latency[index++] = System.nanoTime() - start;
        BigDecimal diff = delta(before, after);
        counts.get(x.type()).add(a, before, after, diff);
        all.add(a, before, after, diff);
        if (differs(before, after)) {
          families.merge(a, 1, Integer::sum);
          changes.add(
              new Change(
                  x.label(),
                  x.type(),
                  a,
                  before.outcome(),
                  after.outcome(),
                  diff.toPlainString(),
                  after.answer()));
          examples.add(new Pair(x, before, after));
        }
      }
    examples.sort(Comparator.comparing((Pair p) -> delta(p.before, p.after).abs()).reversed());
    var segments = new LinkedHashMap<String, Segment>();
    counts.forEach((t, c) -> segments.put(t, c.result()));
    int goldenChanges = 0;
    for (Golden g : golden) {
      var a = new Context(List.of(base.fixture(g.fixture())), cal, base.id()).evaluate(g.input());
      var b =
          new Context(List.of(proposed.fixture(g.fixture())), cal, proposed.id())
              .evaluate(g.input());
      if (differs(a, b)) goldenChanges++;
    }
    Arrays.sort(latency);
    return new Report(
        base.id(),
        proposed.id(),
        proposed.start(),
        SIZE,
        index,
        changes.size(),
        golden.size(),
        goldenChanges,
        families,
        segments,
        all.result(),
        examples.stream().limit(5).toList(),
        changes,
        latency[index / 2] / 1000,
        latency[index * 95 / 100] / 1000,
        latency[index * 99 / 100] / 1000,
        "USD");
  }
}
