package dev.clausework;

import static dev.clausework.Policy.*;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class Evaluator {
  private Evaluator() {}

  public record Context(List<Policy> policies, CalendarData calendar, String force) {
    public Decision evaluate(Input x) {
      return new Run(this, x).evaluate();
    }
  }

  private static final class Missing extends RuntimeException {
    Missing(String field) {
      super(field);
    }
  }

  private static void need(boolean ok, String field) {
    if (!ok) throw new Missing(field);
  }

  private static BigDecimal money(String v, String name) {
    need(v != null && v.matches("[0-9]{1,7}([.][0-9]{1,2})?"), name);
    BigDecimal n = new BigDecimal(v);
    need(n.compareTo(new BigDecimal("1000000")) <= 0, name);
    return n;
  }

  private static final class Run {
    final Context context;
    final Input x;
    final CalendarData cal;
    final List<Step> steps = new ArrayList<>();
    String version = "none", ref = "none";
    Policy policy;
    Rule rule;
    boolean retained;

    Run(Context c, Input s) {
      context = c;
      x = s;
      cal = c.calendar;
    }

    void step(String code, String name, String detail) {
      steps.add(new Step(code, name, "Matched", detail, ref));
    }

    Decision done(String outcome, Money amount, String answer) {
      return new Decision(
          version, cal.id(), ENGINE, outcome, amount, ref, null, answer, List.copyOf(steps));
    }

    Decision stop(String trigger, String reason) {
      if (steps.isEmpty())
        steps.add(
            new Step(
                "select",
                "Version selection",
                "Review",
                "Terms could not be resolved for this snapshot.",
                "§0.1"));
      steps.add(new Step("abstain", "Human review", "Review", reason, ref));
      return new Decision(
          version,
          cal.id(),
          ENGINE,
          "Needs review",
          null,
          "none",
          trigger,
          reason,
          List.copyOf(steps));
    }

    Policy find(String id, String field) {
      return context.policies.stream()
          .filter(p -> p.id().equals(id))
          .findFirst()
          .orElseThrow(() -> new Missing(field));
    }

    void select() {
      need(x.asOf() != null && x.asOf().getYear() >= 2024 && x.asOf().getYear() <= 2028, "asOf");
      need(x.action() != null, "action");
      String why;
      if (context.force != null) {
        policy = find(context.force, "version");
        why =
            "Explicit comparison under "
                + policy.id()
                + " bypasses normal date and retention rules.";
      } else {
        var active =
            context.policies.stream()
                .filter(p -> !x.asOf().isBefore(p.start()) && !x.asOf().isAfter(p.end()))
                .toList();
        need(active.size() == 1, "effective range");
        policy = active.getFirst();
        version = policy.id();
        why = version + " covers " + x.asOf() + " under the effective dates.";
        if (x.action() == Action.Fee) {
          Policy opening = find(x.opening(), "opening");
          need(!opening.start().isAfter(x.asOf()), "opening");
          policy = opening;
          LocalDate last = null;
          for (Migration m : x.migrations() == null ? List.<Migration>of() : x.migrations()) {
            need(
                m != null && m.on() != null && (last == null || last.isBefore(m.on())),
                "migrations");
            last = m.on();
            if (last.isAfter(x.asOf())) continue;
            policy =
                context.policies.stream()
                    .filter(
                        p ->
                            p.id().equals(m.version())
                                && !m.on().isBefore(p.start())
                                && !m.on().isAfter(p.end()))
                    .findFirst()
                    .orElseThrow(() -> new Missing("migrations"));
            why = "The migration on " + last + " moved the account to " + policy.id() + ".";
          }
          if (!policy.id().equals(version)) {
            retained = true;
            why =
                "Grandfathering keeps "
                    + policy.id()
                    + " for this fee. "
                    + version
                    + " was in force on "
                    + x.asOf()
                    + ", but the account retains its earlier terms.";
          }
        }
      }
      version = policy.id();
      steps.add(new Step("select", "Policy version", "Matched", why, "§0.1"));
    }

    Decision evaluate() {
      try {
        select();
        need(x.type() != null && TYPES.contains(x.type()), "type");
        need("USD".equals(x.currency()), "currency");
        if (x.action() == Action.Eligibility)
          need("Opening".equals(x.product()) || "Product".equals(x.product()), "product");
        // Validate required inputs before claiming any clause matches.
        switch (x.action()) {
          case Fee -> money(x.balance(), "balance");
          case Interest -> {
            money(x.balance(), "balance");
            need(
                x.since() != null && !x.since().isAfter(x.asOf()) && x.since().getYear() >= 2024,
                "since");
          }
          case Eligibility -> {
            if ("Product".equals(x.product())) months();
            need(x.age() != null && x.age() >= 0 && x.age() <= 125, "age");
            need(x.verified() != null, "verified");
          }
          case Limit -> {
            months();
            amount();
            processing();
            money(x.daily(), "daily");
            money(x.monthly(), "monthly");
          }
          case Hold -> {
            need(x.flagged() != null, "flagged");
            amount();
            processing();
          }
        }
        var family =
            policy.rules().stream()
                .filter(r -> r.kind().action == x.action())
                .sorted(
                    Comparator.comparingInt(Rule::priority)
                        .reversed()
                        .thenComparing(Rule::citation))
                .toList();
        var matches = family.stream().filter(r -> r.applies(x)).toList();
        if (matches.isEmpty())
          return stop(
              "gap",
              "No "
                  + x.action()
                  + " clause covers "
                  + x.type()
                  + ". Ask the policy owner to fill the gap.");
        rule = matches.getFirst();
        var ties =
            matches.stream()
                .filter(r -> r.priority() == rule.priority())
                .map(Rule::citation)
                .toList();
        if (ties.size() > 1) {
          ref = String.join(" and ", ties);
          return stop(
              "conflict",
              ref
                  + " both claim this fee or action at priority "
                  + rule.priority()
                  + ". Ask the policy owner to resolve the conflict.");
        }
        ref = rule.citation();
        for (Rule r : family)
          if (r != rule)
            steps.add(
                new Step(
                    "skip",
                    r.kind().name(),
                    "Not matched",
                    r.applies(x)
                        ? "A higher priority clause applies."
                        : "The "
                            + r.type()
                            + " "
                            + r.kind().name().toLowerCase(Locale.ROOT)
                            + " conditions do not match.",
                    r.citation()));
        step(
            "match",
            switch (rule.kind()) {
              case TIER -> "Balance tier";
              case PERCENT -> "Percentage fee";
              case FLAT -> "Flat fee";
              case DAILY -> "Daily accrual";
              case WINDOW -> "Transaction limits";
              case REVIEW -> "Review criteria";
              default -> "Eligibility criteria";
            },
            x.type()
                + " matches "
                + ref
                + " under "
                + version
                + " at priority "
                + rule.priority()
                + ".");
        return switch (x.action()) {
          case Fee -> fee();
          case Interest -> interest();
          case Limit -> limit();
          case Eligibility -> eligibility();
          case Hold -> hold();
        };
      } catch (Missing e) {
        return stop(
            e.getMessage(),
            "Check the "
                + e.getMessage()
                + " field. The value is missing, unsupported or outside policy bounds.");
      }
    }

    BigDecimal n(String field) {
      return rule.number(field);
    }

    int months() {
      need(x.months() != null && x.months() >= 0 && x.months() <= 1200, "months");
      return x.months();
    }

    BigDecimal amount() {
      return money(x.amount(), "amount");
    }

    Decision post(String status, BigDecimal raw, String reason) {
      var m = Money.posted(raw);
      step(
          "round",
          "Final amount",
          "Round once at posting using HALF_EVEN to two decimal places. The result is USD "
              + m.value()
              + ".");
      return done(
          status,
          m,
          "The "
              + (status.equals("Assessed") ? "monthly fee is " : "interest is ")
              + "USD "
              + m.value()
              + " because "
              + reason
              + (retained ? " under the grandfathered " + version + " terms" : " under " + version)
              + ".");
    }

    Decision fee() {
      var b = money(x.balance(), "balance");
      switch (rule.kind()) {
        case TIER:
          int i = b.compareTo(n("low")) < 0 ? 1 : b.compareTo(n("high")) < 0 ? 2 : 3;
          var cost = n(List.of("first", "second", "third").get(i - 1));
          step(
              "calculate",
              "Monthly fee",
              "USD "
                  + b
                  + " falls in tier "
                  + i
                  + ". The tiers start at USD 0, "
                  + n("low")
                  + " and "
                  + n("high")
                  + ". Tier "
                  + i
                  + " costs USD "
                  + cost
                  + ".");
          return post("Assessed", cost, "the USD " + b + " balance falls in tier " + i);
        case PERCENT:
          var raw = b.multiply(n("rate"));
          var value = raw.max(n("floor")).min(n("cap"));
          String edge =
              raw.compareTo(n("cap")) > 0
                  ? "the cap applies"
                  : raw.compareTo(n("cap")) == 0
                      ? "the fee equals the cap"
                      : raw.compareTo(n("floor")) < 0
                          ? "the floor applies"
                          : "the fee is within bounds";
          step(
              "calculate",
              "Apply floor and cap",
              "USD "
                  + b
                  + " × "
                  + n("rate")
                  + " = USD "
                  + raw.toPlainString()
                  + ". With a USD "
                  + n("floor")
                  + " floor and USD "
                  + n("cap")
                  + " cap, "
                  + edge
                  + ".");
          return post("Assessed", value, edge);
        default:
          step("calculate", "Fixed amount", "The flat rate is USD " + n("fee") + ".");
          return post("Assessed", n("fee"), "a flat rate applies");
      }
    }

    Decision interest() {
      var b = money(x.balance(), "balance");
      need(
          x.since() != null && !x.since().isAfter(x.asOf()) && x.since().getYear() >= 2024,
          "since");
      long days = ChronoUnit.DAYS.between(x.since(), x.asOf()) + 1;
      if (context.force == null) {
        for (LocalDate d = x.since(); !d.isAfter(x.asOf()); d = d.plusDays(1)) {
          LocalDate date = d;
          var prior =
              context.policies.stream()
                  .filter(p -> !date.isBefore(p.start()) && !date.isAfter(p.end()))
                  .findFirst()
                  .orElseThrow(() -> new Missing("effective range"));
          var rate =
              prior.rules().stream()
                  .filter(r -> r.applies(x))
                  .max(Comparator.comparingInt(Rule::priority))
                  .orElseThrow(() -> new Missing("rate"));
          if (rate.number("rate").compareTo(n("rate")) != 0)
            return stop("rate change", "Split this interval at the rate change before posting.");
        }
      }
      step(
          "days",
          "Actual/365 fixed",
          "Count all "
              + days
              + " days from "
              + x.since()
              + " through "
              + x.asOf()
              + ", including weekends and holidays.");
      var numerator = b.multiply(n("rate")).multiply(BigDecimal.valueOf(days));
      step(
          "calculate",
          "Unrounded accrual",
          "USD "
              + b
              + " × "
              + n("rate")
              + " × "
              + days
              + " ÷ 365 = USD "
              + numerator.toPlainString()
              + " ÷ 365. No daily rounding.");
      return post(
          "Accrued",
          numerator.divide(BigDecimal.valueOf(365), 2, RoundingMode.HALF_EVEN),
          days + " calendar days earned interest on USD " + b);
    }

    LocalDate processing() {
      need(x.time() != null, "time");
      return cal.date(x);
    }

    Decision limit() {
      var date = processing();
      need(x.window() != null && !x.window().isAfter(date) && cal.open(x.window()), "window");
      var d = money(x.daily(), "daily");
      var m = money(x.monthly(), "monthly");
      need(m.compareTo(d) >= 0, "monthly");
      if (!date.equals(x.window())) d = BigDecimal.ZERO;
      if (!YearMonth.from(date).equals(YearMonth.from(x.window()))) m = BigDecimal.ZERO;
      step(
          "window",
          "Business window",
          x.asOf()
              + " at "
              + x.time()
              + " is "
              + (cal.open(x.asOf()) ? "an open day" : "a closed day")
              + ". With the "
              + cal.cutoff()
              + " cutoff, use "
              + date
              + ". Prior window "
              + x.window()
              + " carries USD "
              + d
              + " daily and USD "
              + m
              + " monthly.");
      var base =
          months() < n("months").intValueExact() ? n("base").divide(BigDecimal.TWO) : n("base");
      var a = amount();
      var day = base.multiply(BigDecimal.TWO);
      var month = base.multiply(BigDecimal.valueOf(8));
      String why =
          a.compareTo(base) > 0
              ? "the single cap is exceeded"
              : d.add(a).compareTo(day) > 0
                  ? "the daily cap is exceeded"
                  : m.add(a).compareTo(month) > 0 ? "the monthly cap is exceeded" : null;
      step(
          "compare",
          "Inclusive caps",
          "At "
              + months()
              + " months, compare USD "
              + a
              + " with "
              + base
              + ", day "
              + d.add(a)
              + " with "
              + day
              + " and month "
              + m.add(a)
              + " with "
              + month
              + ". Equality passes.");
      return done(
          why == null ? "Within limit" : "Held",
          null,
          why == null
              ? "USD " + a + " is within all three limits."
              : "USD " + a + " is held because " + why + ".");
    }

    Decision eligibility() {
      need(x.age() != null && x.age() >= 0 && x.age() <= 125, "age");
      need(x.verified() != null, "verified");
      boolean product = rule.kind() == Kind.PRODUCT;
      int tenure = product ? months() : 0;
      String why =
          !x.verified()
              ? "verification is incomplete"
              : x.age() < n("age").intValueExact()
                  ? "age is below " + n("age")
                  : product && tenure < n("months").intValueExact()
                      ? "tenure is below " + n("months") + " months"
                      : null;
      step(
          "criteria",
          "Named criteria",
          "Verified = "
              + x.verified()
              + ". Age "
              + x.age()
              + " requires at least "
              + n("age")
              + "."
              + (product
                  ? " Tenure " + tenure + " requires at least " + n("months") + " months."
                  : ""));
      return done(
          why == null ? "Eligible" : "Ineligible",
          null,
          why == null
              ? "The applicant meets all " + version + " criteria."
              : "The applicant is ineligible because " + why + ".");
    }

    Decision hold() {
      need(x.flagged() != null, "flagged");
      var date = processing();
      var a = amount();
      boolean hold = x.flagged() || a.compareTo(n("threshold")) >= 0;
      step(
          "review",
          "Review window",
          "Flagged = "
              + x.flagged()
              + ". Compare USD "
              + a
              + " with USD "
              + n("threshold")
              + " inclusive. Processing date "
              + date
              + "."
              + (hold ? " Next human review on " + cal.next(date) + "." : ""));
      return done(
          hold ? "Held" : "Clear",
          null,
          hold
              ? "Human review is required because "
                  + (x.flagged()
                      ? "the transaction is flagged."
                      : "the amount reached the threshold.")
              : "Neither review condition applies.");
    }
  }
}
