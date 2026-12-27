package dev.clausework;

import static dev.clausework.Policy.*;

import com.fasterxml.jackson.databind.*;
import dev.clausework.Evaluator.Context;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Registry {
  final JdbcTemplate db;
  final ObjectMapper mapper;

  JdbcTemplate jdbc() {
    return db;
  }

  public Registry(JdbcTemplate db, ObjectMapper mapper) {
    this.db = db;
    this.mapper = mapper;
  }

  String json(Object v) {
    try {
      return mapper.writeValueAsString(v);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T read(String content, Class<T> type) {
    try {
      return mapper.readValue(content, type);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T file(String path, Class<T> type) {
    try (var in = getClass().getResourceAsStream("/" + path + ".json")) {
      return mapper.readValue(in, type);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  String hash(Object v) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(json(v).getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  void lock() {
    db.queryForList("select pg_advisory_xact_lock(14181)");
  }

  record Version(Policy spec, String state, String approver, boolean shadowReady) {}

  record Event(
      long id,
      String type,
      String entity,
      String actor,
      JsonNode payload,
      String previous,
      String hash,
      String created) {}

  record Transition(String state, String actor, String reason, LocalDate effective) {}

  record Stored(
      long id,
      String title,
      Input input,
      Decision result,
      String inputHash,
      String actor,
      Long supersedes,
      String reason) {}

  record Replay(boolean identical, Decision result) {}

  record ReportRow(long id, Study.Report report, String actor) {}

  record Audit(List<Event> events, boolean verified) {}

  static void label(String name) {
    check(
        name != null && name.matches("[A-Za-z][A-Za-z0-9_-]{1,31}"), "Use a synthetic actor label");
  }

  void log(String type, String entity, String actor, String reason, Object details) {
    lock();
    String prev =
        db.queryForObject(
            "select coalesce((select entry_hash from audit_log order by id desc limit"
                + " 1),'genesis')",
            String.class);
    String payload =
        json(Map.of("reason", reason, "details", details, "at", Instant.now().toString()));
    db.update(
        "insert into audit_log(event_type,entity,actor,payload,previous_hash,entry_hash)"
            + " values(?,?,?,?,?,?)",
        type,
        entity,
        actor,
        payload,
        prev,
        hash(List.of(prev, type, entity, actor, payload)));
  }

  Audit audit() {
    var rows = db.queryForList("select * from audit_log order by id");
    List<Event> out = new ArrayList<>();
    boolean valid = true;
    String prev = "genesis";
    for (var r : rows) {
      String actor = (String) r.get("actor"),
          entity = (String) r.get("entity"),
          type = (String) r.get("event_type"),
          payload = (String) r.get("payload");
      valid &=
          prev.equals(r.get("previous_hash"))
              && hash(List.of(prev, type, entity, actor, payload)).equals(r.get("entry_hash"));
      out.add(
          new Event(
              (long) r.get("id"),
              type,
              entity,
              actor,
              read(payload, JsonNode.class),
              prev,
              (String) r.get("entry_hash"),
              r.get("created_at").toString()));
      prev = (String) r.get("entry_hash");
    }
    return new Audit(out.reversed(), valid);
  }

  CalendarData calendar() {
    return read(
        db.queryForObject("select spec::text from calendars where id='US-01'", String.class),
        CalendarData.class);
  }

  List<Golden> corpus() {
    return db.query(
        "select fixture::text from golden_cases order by id",
        (rs, i) -> read(rs.getString(1), Golden.class));
  }

  List<Version> versions() {
    return db.query(
        "select spec::text,state,approver,exists(select 1 from shadow_runs s where"
            + " s.candidate=v.id) from rule_versions v order by created_at,id",
        (r, i) ->
            new Version(
                read(r.getString(1), Policy.class),
                r.getString(2),
                r.getString(3),
                r.getBoolean(4)));
  }

  Version get(String id) {
    return versions().stream()
        .filter(v -> v.spec.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown version"));
  }

  Policy active() {
    return versions().stream().filter(v -> v.state.equals("active")).findFirst().orElseThrow().spec;
  }

  @Transactional
  public Version author(Policy p) {
    lock();
    p.validate();
    label(p.author());
    db.update(
        "insert into rule_versions(id,rule_set_id,state,spec)"
            + " values(?,'everyday','draft',?::jsonb)",
        p.id(),
        json(p));
    log("draft", p.id(), p.author(), p.reason(), p);
    return get(p.id());
  }

  record Activation(String version, LocalDate effective) {}

  List<Activation> history() {
    return db.query(
        "select version,effective from activations order by effective",
        (rs, i) -> new Activation(rs.getString(1), rs.getObject(2, LocalDate.class)));
  }

  List<Policy> timeline() {
    var result = new ArrayList<Policy>();
    var events = history();
    for (int i = 0; i < events.size(); i++) {
      var e = events.get(i);
      var p = get(e.version).spec;
      LocalDate end = e.effective.isAfter(p.end()) ? LocalDate.of(2028, 12, 31) : p.end();
      if (i + 1 < events.size() && events.get(i + 1).effective.isBefore(end.plusDays(1)))
        end = events.get(i + 1).effective.minusDays(1);
      result.add(new Policy(p.id(), e.effective, end, p.author(), p.reason(), p.rules()));
    }
    return result;
  }

  String fingerprint(Policy p, Policy base, LocalDate effective) {
    return hash(
        List.of(base, p, effective, history(), ENGINE, Study.CORPUS, Study.SEED, calendar()));
  }

  @Transactional
  public Version transition(String id, Transition t) {
    lock();
    label(t.actor);
    check(t.reason != null && !t.reason.isBlank(), "Give a change reason");
    var v = get(id);
    var p = v.spec;
    String state = t.state;
    check(state != null, "Specify a target state");
    switch (v.state + "->" + state) {
      case "draft->in_review":
        p.validate();
        break;
      case "in_review->approved":
        p.validate();
        check(!p.author().equalsIgnoreCase(t.actor), "The author cannot approve this version");
        for (Version other : versions())
          if (Set.of("active", "approved", "superseded").contains(other.state)) {
            Policy q = other.spec;
            check(
                p.start().isAfter(q.end()) || p.end().isBefore(q.start()),
                "Dates overlap " + q.id());
          }
        db.update("update rule_versions set approver=?,approved_at=now() where id=?", t.actor, id);
        break;
      case "approved->active":
      case "superseded->active":
        Policy base = active();
        boolean rollback = v.state.equals("superseded");
        LocalDate date = rollback ? t.effective : p.start();
        check(
            date != null && date.isAfter(history().getLast().effective) && date.getYear() <= 2028,
            "Choose a forward effective date");
        check(
            !Boolean.TRUE.equals(
                db.queryForObject(
                    "select exists(select 1 from decisions where"
                        + " (input_snapshot->>'asOf')::date>=?)",
                    Boolean.class,
                    date)),
            "Activation would backdate a stored decision");
        Long report =
            db.queryForObject(
                "select max(id) from shadow_runs where candidate=? and baseline=? and"
                    + " fingerprint=?",
                Long.class,
                id,
                base.id(),
                fingerprint(p, base, date));
        check(report != null, "Run a shadow report for this version and baseline first");
        db.update("update rule_versions set state='superseded' where id=?", base.id());
        db.update("update rule_versions set activated_at=now() where id=?", id);
        db.update(
            "insert into activations(version,effective,shadow_id,actor,reason) values(?,?,?,?,?)",
            id,
            date,
            report,
            t.actor,
            t.reason);
        log(
            rollback ? "rollback" : "activation",
            id,
            t.actor,
            t.reason,
            Map.of("effective", date, "report", report, "supersedes", base.id()));
        break;
      case "superseded->retired":
      case "draft->retired":
        break;
      default:
        throw new IllegalArgumentException("Invalid transition from " + v.state + " to " + state);
    }
    db.update("update rule_versions set state=? where id=?", state, id);
    log(state, id, t.actor, t.reason, Map.of("from", v.state));
    return get(id);
  }

  @Transactional
  public ReportRow shadow(String id, String actor, LocalDate effective) {
    lock();
    label(actor);
    var candidate = get(id);
    Policy base = active(), p = candidate.spec;
    check(
        !Set.of("active", "retired").contains(candidate.state),
        "Select a different, non-retired candidate");
    p.validate();
    Policy proposed = p;
    if (candidate.state.equals("superseded")) {
      LocalDate start = effective;
      check(
          start != null && start.isAfter(history().getLast().effective) && start.getYear() <= 2028,
          "Set the forward rollback date for this report");
      proposed =
          new Policy(id, start, LocalDate.of(2028, 12, 31), p.author(), p.reason(), p.rules());
      base =
          new Policy(
              base.id(),
              base.start(),
              start.minusDays(1),
              base.author(),
              base.reason(),
              base.rules());
    } else check(p.start().isAfter(base.end()), "Dates overlap or precede " + base.id());
    var report = Study.run(base, proposed, calendar(), corpus());
    long key =
        db.queryForObject(
            "insert into shadow_runs(candidate,baseline,fingerprint,report,actor)"
                + " values(?,?,?,?::jsonb,?) returning id",
            Long.class,
            id,
            base.id(),
            fingerprint(p, active(), proposed.start()),
            json(report),
            actor);
    log(
        "shadow",
        id,
        actor,
        "Compare proposed terms",
        Map.of(
            "run",
            key,
            "changes",
            report.changed(),
            "baseline",
            base.id(),
            "effective",
            proposed.start()));
    return new ReportRow(key, report, actor);
  }

  ReportRow report(long id) {
    return db.queryForObject(
        "select id,report::text,actor from shadow_runs where id=?",
        (r, i) ->
            new ReportRow(r.getLong(1), read(r.getString(2), Study.Report.class), r.getString(3)),
        id);
  }

  static final String SELECT =
      "select id,title,input_snapshot::text,result::text,input_hash,actor,supersedes,reason from"
          + " decisions ";

  List<Stored> decisions() {
    return rows("order by id");
  }

  List<Stored> rows(String clause) {
    return db.query(
        SELECT + clause,
        (r, i) ->
            new Stored(
                r.getLong(1),
                r.getString(2),
                read(r.getString(3), Input.class),
                read(r.getString(4), Decision.class),
                r.getString(5),
                r.getString(6),
                r.getObject(7, Long.class),
                r.getString(8)));
  }

  Stored decision(long id) {
    return rows("where id=" + id).stream()
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown decision"));
  }

  Context context(long id) {
    return read(
        db.queryForObject("select context::text from decisions where id=?", String.class, id),
        Context.class);
  }

  Stored store(String title, Input x, Context c, String actor, Long supersedes, String reason) {
    Decision d = c.evaluate(x);
    String h = hash(x);
    long key =
        db.queryForObject(
            "insert into"
                + " decisions(title,input_snapshot,input_hash,context,result,actor,supersedes,reason)"
                + " values(?,?::jsonb,?,?::jsonb,?::jsonb,?,?,?) returning id",
            Long.class,
            title,
            json(x),
            h,
            json(c),
            json(d),
            actor,
            supersedes,
            reason);
    if (supersedes != null)
      log("correction", "D" + key, actor, reason, Map.of("supersedes", supersedes));
    return new Stored(key, title, x, d, h, actor, supersedes, reason);
  }

  @Transactional
  public Stored evaluate(Input x, String actor, Long supersedes, String reason) {
    label(actor);
    lock();
    check(
        x.label() != null && x.label().matches("(CW|SIM)-[0-9]{4,6}"),
        "Use a synthetic label such as CW-3000");
    if (supersedes != null) {
      check(reason != null && !reason.isBlank(), "Correction reason required");
      check(x.label().equals(decision(supersedes).input.label()), "Use the same account");
    }
    return store(
        "Synthetic evaluation",
        x,
        new Context(timeline(), calendar(), null),
        actor,
        supersedes,
        reason);
  }

  Replay replay(Stored s) {
    Decision d = context(s.id).evaluate(s.input);
    return new Replay(hash(s.input).equals(s.inputHash) && json(d).equals(json(s.result)), d);
  }

  Decision compare(Stored s, String version) {
    return new Context(List.of(get(version).spec), calendar(), version).evaluate(s.input);
  }

  Context fixture(Golden g) {
    return new Context(
        timeline().stream().map(p -> p.fixture(g.fixture())).toList(), calendar(), null);
  }

  @Transactional
  public Map<String, Object> measure() {
    var cases = corpus();
    Map<String, int[]> family = new TreeMap<>();
    int abstain = 0, correct = 0;
    var context = new Context(List.of(get("v1").spec, get("v2").spec), calendar(), null);
    for (var g : cases) {
      Decision d =
          g.fixture().equals("normal")
              ? context.evaluate(g.input())
              : new Context(
                      context.policies().stream().map(p -> p.fixture(g.fixture())).toList(),
                      context.calendar(),
                      null)
                  .evaluate(g.input());
      int[] counts = family.computeIfAbsent(g.input().action().name(), k -> new int[3]);
      counts[0]++;
      if (g.exact(d)) counts[1]++;
      if (g.agrees(d)) counts[2]++;
      if (d.trigger() != null) {
        abstain++;
        if (g.exact(d)) correct++;
      }
    }
    var rows = decisions();
    long exact = rows.stream().filter(s -> replay(s).identical).count();
    var m =
        Map.<String, Object>of(
            "family",
            family,
            "cases",
            cases.size(),
            "abstain",
            abstain,
            "correct",
            correct,
            "stored",
            rows.size(),
            "replayed",
            exact,
            "corpus",
            Study.CORPUS,
            "engine",
            ENGINE,
            "pass",
            exact == rows.size()
                && family.values().stream().allMatch(a -> a[0] == a[1] && a[0] == a[2]));
    db.update("insert into eval_runs(metrics) values(?::jsonb)", json(m));
    return m;
  }

  @Transactional
  public void seed() {
    lock();
    if (!versions().isEmpty()) return;
    var cal = file("calendar", CalendarData.class);
    db.update("insert into calendars values(?,?::jsonb)", cal.id(), json(cal));
    Policy v1 = file("v1", Policy.class), v2 = file("v2", Policy.class);
    var cases = List.of(file("cases", Golden[].class));
    int idx = 0;
    for (var g : cases) db.update("insert into golden_cases values(?,?::jsonb)", ++idx, json(g));
    for (Policy p : List.of(v1, v2)) {
      author(p);
      transition(p.id(), new Transition("in_review", "Rowan", "Request policy review", null));
      if (p == v2) shadow("v2", "Quinn", null);
      transition(p.id(), new Transition("approved", "Morgan", "Confirm handbook boundaries", null));
      if (p == v1) {
        db.update("update rule_versions set state='active',activated_at=now() where id='v1'");
        db.update(
            "insert into activations(version,effective,actor,reason)"
                + " values('v1',?,'Morgan','Founding baseline')",
            p.start());
        log("activation", "v1", "Morgan", "Founding baseline", p.start());
      } else transition("v2", new Transition("active", "Morgan", "Adopt reviewed terms", null));
    }
    var snapshots = new ArrayList<Input>();
    for (int i = 0; i < Study.SIZE; i++) snapshots.add(Study.sample(i, Action.Fee, v1, v2, cal));
    db.batchUpdate(
        "insert into accounts values(?,?::jsonb)",
        snapshots,
        500,
        (ps, s) -> {
          ps.setString(1, s.label());
          ps.setString(2, json(s));
        });
    for (Golden g : cases) {
      var x = g.input();
      db.update("insert into accounts values(?,?::jsonb)", x.label(), json(x));
      for (Migration m : x.migrations())
        db.update(
            "insert into account_migrations(account_id,migrated_on,version,reason,actor)"
                + " values(?,?,?,'Fixture migration','Rowan')",
            x.label(),
            m.on(),
            m.version());
      store(g.title(), x, fixture(g), "Fixture", null, null);
    }
    measure();
  }
}
