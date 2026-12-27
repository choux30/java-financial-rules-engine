package dev.clausework;

import static dev.clausework.Policy.*;
import static dev.clausework.Registry.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(properties = "WRITER_KEY=integration-only")
@AutoConfigureMockMvc
@Transactional
class ServiceTest {
  @Autowired Registry r;
  @Autowired MockMvc mvc;

  @DynamicPropertySource
  static void db(DynamicPropertyRegistry props) {
    if (System.getenv("TEST_DB") != null) {
      props.add("spring.datasource.url", () -> System.getenv("TEST_DB"));
      props.add("spring.datasource.username", () -> "postgres");
      return;
    }
    var pg = new PostgreSQLContainer<>("postgres:16-alpine");
    pg.start();
    props.add("spring.datasource.url", pg::getJdbcUrl);
    props.add("spring.datasource.username", pg::getUsername);
    props.add("spring.datasource.password", pg::getPassword);
  }

  @Test
  void seedIsIdempotent() {
    r.seed();
    assertThat(r.versions()).hasSize(2);
    assertThat(r.decisions()).hasSize(155);
    assertThat(r.audit().verified()).isTrue();
    assertThat(
            r.jdbc()
                .queryForObject(
                    "select count(*) from accounts where id like 'SIM-%'", Integer.class))
        .isEqualTo(5000);
    assertThat(r.measure().get("pass")).isEqualTo(true);
  }

  @Test
  void databaseEnforcesAppendOnly() {
    assertThatThrownBy(() -> r.jdbc().update("delete from decisions"))
        .hasMessageContaining("Append-only");
  }

  @Test
  void correctionPreservesReplay() {
    var old = r.decisions().getFirst();
    var newer = r.evaluate(old.input(), "Avery", old.id(), "Recheck");
    assertThat(newer.id()).isNotEqualTo(old.id());
    assertThat(r.replay(old).identical()).isTrue();
    assertThat(r.audit().verified()).isTrue();
  }

  @Test
  void permissionsAndWire() throws Exception {
    mvc.perform(get("/metrics")).andExpect(status().isUnauthorized());
    for (String path :
        List.of("/shadow-runs", "/rule-versions", "/rule-versions/v2/transition", "/metrics"))
      mvc.perform(post(path).header("X-API-Key", "demo-reader")).andExpect(status().isForbidden());
    var s = r.decisions().getFirst();
    String payload = r.json(new Api.Evaluation(s.input(), "Avery", null, null));
    mvc.perform(
            post("/decisions/evaluate")
                .header("X-API-Key", "demo-reader")
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.result.amount.value").isString())
        .andExpect(jsonPath("$.result.amount.currency").value("USD"));
    mvc.perform(
            post("/decisions/evaluate")
                .header("X-API-Key", "demo-reader")
                .contentType("application/json")
                .content(payload.replace("\"812.40\"", "812.40")))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/exports/decisions.json").header("X-API-Key", "demo-reader"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.notice").value("Synthetic data and invented policy only"));
  }

  @Test
  void boundary() throws Exception {
    String cols =
        r.jdbc()
            .queryForList(
                "select column_name from information_schema.columns where table_schema='public'",
                String.class)
            .toString();
    assertThat(cols)
        .doesNotContain("tax_id", "ssn", "account_number", "email", "phone", "credit_score");
    var api = r.file("static/openapi", Map.class);
    assertThat(api.get("paths").toString().toLowerCase())
        .doesNotContain("/transfer", "/approve-credit", "/open-account", "/payments");
  }

  @Test
  void invalidParameter() {
    var v = r.get("v2").spec();
    var broken = r.read(r.json(v).replace("\"low\"", "\"unexpected\""), Policy.class);
    assertThatThrownBy(() -> r.author(broken)).hasMessageContaining("parameters");
  }

  @Test
  void workflow() {
    var p = r.active();
    var v =
        new Policy(
            "v3",
            LocalDate.of(2028, 1, 1),
            LocalDate.of(2028, 12, 31),
            "Quinn",
            "Annual review",
            p.rules());
    r.author(v);
    r.transition("v3", new Transition("in_review", "Quinn", "Review", null));
    assertThatThrownBy(
            () -> r.transition("v3", new Transition("approved", "quinn", "Approve", null)))
        .hasMessageContaining("author");
    r.transition("v3", new Transition("approved", "Morgan", "Approved", null));
    assertThatThrownBy(() -> r.transition("v3", new Transition("active", "Morgan", "", null)))
        .hasMessageContaining("reason");
    assertThatThrownBy(() -> r.transition("v3", new Transition("active", "Morgan", "Launch", null)))
        .hasMessageContaining("shadow");
    r.shadow("v3", "Morgan", null);
    r.transition("v3", new Transition("active", "Morgan", "Launch", null));
    assertThat(r.active().id()).isEqualTo("v3");
  }

  @Test
  void overlap() {
    var p = r.active();
    r.author(new Policy("v4", p.start(), p.end(), "Quinn", "Overlapping", p.rules()));
    r.transition("v4", new Transition("in_review", "Quinn", "Review", null));
    assertThatThrownBy(
            () -> r.transition("v4", new Transition("approved", "Morgan", "Review", null)))
        .hasMessageContaining("overlap");
  }

  @Test
  void rollbackIsForwardOnly() {
    var old = r.decisions().getFirst();
    r.shadow("v1", "Avery", LocalDate.of(2027, 1, 1));
    assertThatThrownBy(
            () ->
                r.transition(
                    "v1",
                    new Transition("active", "Avery", "Other date", LocalDate.of(2027, 1, 2))))
        .hasMessageContaining("shadow");
    r.transition(
        "v1", new Transition("active", "Avery", "Restore schedule", LocalDate.of(2027, 1, 1)));
    assertThat(r.active().id()).isEqualTo("v1");
    assertThat(r.history()).hasSize(3);
    assertThat(r.replay(old).identical()).isTrue();
  }

  @Test
  void comparePredictionToActivatedTimeline() {
    var cal = r.calendar();
    var before = r.get("v1").spec();
    var active = r.active();
    var timeline = new Evaluator.Context(r.timeline(), cal, null);
    var expected =
        r.report(r.jdbc().queryForObject("select min(id) from shadow_runs", Long.class)).report();
    var observed = new ArrayList<Study.Change>();
    var old = new Evaluator.Context(List.of(before), cal, before.id());
    for (int i = 0; i < Study.SIZE; i++)
      for (Action a : Action.values()) {
        var x = Study.sample(i, a, before, active, cal);
        var left = old.evaluate(x);
        var right = timeline.evaluate(x);
        if (Study.differs(left, right))
          observed.add(
              new Study.Change(
                  x.label(),
                  x.type(),
                  a,
                  left.outcome(),
                  right.outcome(),
                  Study.delta(left, right).toPlainString(),
                  right.answer()));
      }
    assertThat(observed).containsExactlyElementsOf(expected.changes());
  }
}
