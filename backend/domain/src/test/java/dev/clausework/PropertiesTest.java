package dev.clausework;

import static dev.clausework.EngineTest.*;
import static dev.clausework.Policy.*;
import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;

class PropertiesTest {
  Input input(int i, Action a) {
    var x = Study.sample(i, a, first, second, cal);
    return new Input(
        x.label(),
        a,
        x.asOf(),
        "Savings",
        "USD",
        "v2",
        List.of(),
        BigDecimal.valueOf(i, 2).toPlainString(),
        Integer.toString(i % 1000),
        "0",
        "0",
        x.window(),
        x.time(),
        x.months(),
        25,
        true,
        false,
        x.since(),
        "Product");
  }

  @Property(tries = 1000)
  void boundedFee(@ForAll @IntRange(min = 0, max = 100000000) int n) {
    assertThat(new BigDecimal(normal.evaluate(input(n % 1000000, Action.Fee)).amount().value()))
        .isBetween(new BigDecimal("2"), new BigDecimal("12"));
  }

  @Property(tries = 1000)
  void nonnegativeInterest(@ForAll @IntRange(min = 1, max = 1000000) int n) {
    assertThat(new BigDecimal(normal.evaluate(input(n, Action.Interest)).amount().value()))
        .isNotNegative();
  }

  @Property(tries = 1000)
  void monotoneLimits(@ForAll @IntRange(min = 0, max = 1000000) int n) {
    Input x = input(n, Action.Limit);
    if (new Evaluator.Context(List.of(first), cal, "v1")
        .evaluate(x)
        .outcome()
        .equals("Within limit")) assertThat(normal.evaluate(x).outcome()).isEqualTo("Within limit");
  }

  @Property(tries = 1000)
  void determinism(@ForAll @IntRange(min = 0, max = 4999) int n, @ForAll Action act) {
    var x = Study.sample(n, act, first, second, cal);
    assertThat(normal.evaluate(x))
        .isEqualTo(new Evaluator.Context(List.of(second, first), cal, null).evaluate(x));
  }

  @Property(tries = 1000)
  void effectiveOrdering(@ForAll @IntRange(min = 0, max = 1459) int n) {
    var day = LocalDate.of(2024, 1, 1).plusDays(n);
    var s =
        new Input(
            "CW-2200",
            Action.Eligibility,
            day,
            "Youth",
            "USD",
            "v1",
            List.of(),
            "0",
            "0",
            "0",
            "0",
            day,
            null,
            8,
            20,
            true,
            false,
            day,
            "Product");
    assertThat(normal.evaluate(s).version()).isEqualTo(day.isBefore(second.start()) ? "v1" : "v2");
  }
}
