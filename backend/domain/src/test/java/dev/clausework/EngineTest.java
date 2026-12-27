package dev.clausework;

import static dev.clausework.Policy.*;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import dev.clausework.Evaluator.Context;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;

class EngineTest {
  static final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

  static <T> T load(String name, Class<T> t) {
    try {
      return mapper.readValue(EngineTest.class.getResourceAsStream("/" + name + ".json"), t);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static final Policy first = load("v1", Policy.class), second = load("v2", Policy.class);
  static final CalendarData cal = load("calendar", CalendarData.class);
  static final List<Golden> cases = List.of(load("cases", Golden[].class));
  static final Context normal = new Context(List.of(first, second), cal, null);

  @TestFactory
  List<DynamicTest> corpus() {
    return cases.stream()
        .map(
            g ->
                DynamicTest.dynamicTest(
                    g.title(),
                    () -> {
                      var ctx =
                          new Context(
                              List.of(first.fixture(g.fixture()), second.fixture(g.fixture())),
                              cal,
                              null);
                      Decision actual = ctx.evaluate(g.input());
                      assertThat(g.exact(actual)).as("%s %s", g, actual).isTrue();
                      assertThat(g.agrees(actual)).as("%s %s", g, actual).isTrue();
                      assertThat(ctx.evaluate(g.input())).isEqualTo(actual);
                    }))
        .toList();
  }

  @Test
  void requiredCoverage() {
    for (Action a : Action.values())
      assertThat(cases.stream().filter(g -> g.input().action() == a).count())
          .isGreaterThanOrEqualTo(20);
  }

  @Test
  void architecture() throws Exception {
    try (var paths = Files.walk(Path.of("src/main/java"))) {
      for (Path p : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
        assertThat(Files.readString(p))
            .doesNotContainPattern("\\b(float|double|Float|Double)\\b|org\\.springframework");
      }
    }
  }

  @Test
  void invalidPolicies() {
    for (String f : List.of("conflict", "gap"))
      assertThatThrownBy(() -> second.fixture(f).validate())
          .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Money("1.00", "USD").subtract(new Money("1.00", "EUR")))
        .hasMessage("currency");
  }

  @Test
  void sixStories() {
    var a = normal.evaluate(cases.getFirst().input());
    assertThat(a.trace().getFirst().text()).contains("Grandfathering");
    assertThat(a.amount().value()).isEqualTo("4.50");
    assertThat(normal.evaluate(cases.get(1).input()).trace().toString())
        .contains("42.000", "cap applies");
    assertThat(normal.evaluate(cases.get(4).input()).trace().toString()).contains("29 days", "365");
    assertThat(normal.evaluate(cases.get(6).input()).trace().toString()).contains("closed day");
    assertThat(new Context(List.of(first), cal, "v1").evaluate(cases.get(8).input()).outcome())
        .isEqualTo("Eligible");
    assertThat(
            new Context(List.of(second.fixture("conflict")), cal, null)
                .evaluate(cases.get(9).input())
                .answer())
        .contains("§1.1", "§1.9");
  }

  @Test
  void independentShadowTotals() {
    var report = Study.run(first, second, cal, cases);
    assertThat(report.total().lost()).isEqualTo(1200);
    assertThat(report.segments().values()).allMatch(s -> s.lost() == 300 && s.accounts() == 1250);
    assertThat(report.total().gained()).isZero();
    assertThat(report.segments().values().stream().mapToInt(Study.Segment::higher).sum())
        .isEqualTo(report.total().higher());
    assertThat(report.changes()).hasSize(report.changed());
    assertThat(
            report.changes().stream()
                .map(c -> new java.math.BigDecimal(c.delta()))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add))
        .isEqualByComparingTo(report.total().delta());
  }
}
