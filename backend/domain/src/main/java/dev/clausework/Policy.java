package dev.clausework;

import java.math.*;
import java.time.*;
import java.util.*;

public record Policy(
    String id, LocalDate start, LocalDate end, String author, String reason, List<Rule> rules) {
  public static final List<String> TYPES = List.of("Checking", "Savings", "Youth", "Business");
  public static final String ENGINE = "1.0.0";

  public enum Action {
    Fee,
    Interest,
    Limit,
    Eligibility,
    Hold
  }

  public enum Kind {
    TIER(Action.Fee, "low high first second third"),
    PERCENT(Action.Fee, "rate floor cap"),
    FLAT(Action.Fee, "fee"),
    DAILY(Action.Interest, "rate"),
    WINDOW(Action.Limit, "base months"),
    PRODUCT(Action.Eligibility, "age months"),
    OPENING(Action.Eligibility, "age"),
    REVIEW(Action.Hold, "threshold");
    public final Action action;
    final Set<String> keys;

    Kind(Action a, String keys) {
      action = a;
      this.keys = Set.of(keys.split(" "));
    }
  }

  public record Rule(
      Kind kind,
      String type,
      int priority,
      String citation,
      LocalDate reviewBy,
      Map<String, String> params) {
    public Rule {
      params = Map.copyOf(params);
    }

    public BigDecimal number(String k) {
      return new BigDecimal(params.get(k));
    }

    public boolean applies(Input x) {
      return kind.action == x.action
          && (type.equals("All") || type.equals(x.type))
          && (x.action != Action.Eligibility || kind.name().equalsIgnoreCase(x.product));
    }

    void validate(LocalDate end) {
      check(kind != null && kind.keys.equals(params.keySet()), "Unexpected parameters");
      check(TYPES.contains(type) || "All".equals(type), "Invalid segment");
      check(
          priority > 0
              && citation != null
              && citation.matches("§[0-9]+(\\.[0-9]+)+")
              && reviewBy != null
              && !reviewBy.isBefore(end),
          "Check priority, citation and review date");
      for (String k : params.keySet()) {
        String pattern =
            switch (k) {
              case "rate" -> "0[.][0-9]{1,8}";
              case "months", "age" -> "[0-9]{1,3}";
              default -> "[0-9]{1,7}([.][0-9]{1,2})?";
            };
        check(
            params.get(k).matches(pattern) && number(k).compareTo(new BigDecimal("1000000")) <= 0,
            "Invalid " + k);
      }
      if (kind == Kind.TIER) check(number("low").compareTo(number("high")) < 0, "Tier order");
      if (kind == Kind.PERCENT)
        check(number("floor").compareTo(number("cap")) <= 0, "Floor exceeds cap");
      if (kind == Kind.WINDOW)
        check(
            number("base").movePointRight(2).intValueExact() % 2 == 0,
            "Half of base must be whole cents");
    }
  }

  public Policy {
    rules = List.copyOf(rules);
  }

  public static void check(boolean b, String msg) {
    if (!b) throw new IllegalArgumentException(msg);
  }

  public void validate() {
    check(
        id != null
            && id.matches("v[1-9][0-9]{0,5}")
            && author != null
            && !author.isBlank()
            && reason != null
            && !reason.isBlank(),
        "Specify version, author and reason");
    check(
        start != null
            && end != null
            && !end.isBefore(start)
            && start.getYear() >= 2024
            && end.getYear() <= 2028,
        "Invalid dates");
    Set<String> priorities = new HashSet<>(), refs = new HashSet<>();
    for (Rule r : rules) {
      r.validate(end);
      check(
          priorities.add(r.kind.action + "-" + r.priority),
          "Conflicting priority at " + r.citation);
      check(refs.add(r.citation), "Repeated citation");
    }
    for (String type : TYPES)
      for (Action a : Action.values())
        for (String product : List.of("Opening", "Product")) {
          check(
              rules.stream()
                  .anyMatch(
                      r ->
                          r.kind.action == a
                              && (r.type.equals("All") || r.type.equals(type))
                              && (a != Action.Eligibility
                                  || r.kind.name().equalsIgnoreCase(product))),
              "Missing " + type + " " + a + " " + product);
        }
  }

  public record Migration(LocalDate on, String version) {}

  public record Input(
      String label,
      Action action,
      LocalDate asOf,
      String type,
      String currency,
      String opening,
      List<Migration> migrations,
      String balance,
      String amount,
      String daily,
      String monthly,
      LocalDate window,
      LocalTime time,
      Integer months,
      Integer age,
      Boolean verified,
      Boolean flagged,
      LocalDate since,
      String product) {}

  public record CalendarData(String id, LocalTime cutoff, SortedSet<LocalDate> holidays) {
    public boolean open(LocalDate d) {
      return d.getDayOfWeek().getValue() < 6 && !holidays.contains(d);
    }

    public LocalDate next(LocalDate d) {
      do {
        d = d.plusDays(1);
      } while (!open(d));
      return d;
    }

    public LocalDate date(Input s) {
      LocalDate d = s.asOf;
      if (open(d) && !s.time.isBefore(cutoff)) return next(d);
      while (!open(d)) d = d.minusDays(1);
      return d;
    }
  }

  public record Money(String value, String currency) {
    public static Money posted(BigDecimal value) {
      return new Money(value.setScale(2, RoundingMode.HALF_EVEN).toPlainString(), "USD");
    }

    public BigDecimal subtract(Money other) {
      check(currency.equals(other.currency), "currency");
      return new BigDecimal(value).subtract(new BigDecimal(other.value));
    }
  }

  public record Step(String code, String title, String status, String text, String citation) {}

  public record Decision(
      String version,
      String calendar,
      String engine,
      String outcome,
      Money amount,
      String rule,
      String trigger,
      String answer,
      List<Step> trace) {}

  public record Golden(
      String title,
      Input input,
      String fixture,
      String version,
      String outcome,
      String expected,
      String rule,
      String trigger,
      String steps,
      String reason) {
    public boolean exact(Decision d) {
      return outcome.equals(d.outcome)
          && Objects.equals(expected, d.amount == null ? null : d.amount.value)
          && Objects.equals(trigger, d.trigger)
          && version.equals(d.version);
    }

    public boolean agrees(Decision d) {
      return rule.equals(d.rule)
          && steps.equals(
              String.join(
                  " ", d.trace.stream().map(Step::code).filter(c -> !c.equals("skip")).toList()));
    }
  }

  public Policy fixture(String mode) {
    if ("normal".equals(mode)) return this;
    List<Rule> list = new ArrayList<>(rules);
    Rule r = list.getFirst();
    if ("conflict".equals(mode))
      list.add(new Rule(r.kind, r.type, r.priority, "§1.9", r.reviewBy, r.params));
    else if ("gap".equals(mode)) list.removeFirst();
    else throw new IllegalArgumentException("Unknown fixture");
    return new Policy(id, start, end, author, reason, list);
  }
}
