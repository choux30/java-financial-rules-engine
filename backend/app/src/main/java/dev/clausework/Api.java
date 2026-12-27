package dev.clausework;

import static dev.clausework.Policy.*;
import static dev.clausework.Registry.*;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

@Component
class Access extends OncePerRequestFilter {
  @Value("${WRITER_KEY:}")
  String writer;

  @Override
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws IOException, ServletException {
    String path = req.getRequestURI();
    String key = req.getHeader("X-API-Key");
    res.setHeader("X-Engine", ENGINE);
    res.setHeader("X-Calendar", "US-01");
    res.setHeader("X-Seed", Study.SEED);
    res.setHeader("X-Corpus", Study.CORPUS);
    res.setHeader("X-Data", "Synthetic");
    res.setHeader("X-Content-Type-Options", "nosniff");
    if (!Set.of(
            "/",
            "/index.html",
            "/console.js",
            "/style.css",
            "/openapi.json",
            "/favicon.ico",
            "/error")
        .contains(path)) {
      boolean admin = !writer.isBlank() && !writer.equals("demo-reader") && writer.equals(key);
      if (!admin && !"demo-reader".equals(key)) {
        deny(res, 401, "Supply X-API-Key");
        return;
      }
      boolean safe =
          req.getMethod().equals("GET")
              || req.getMethod().equals("POST")
                  && path.matches("/decisions/(evaluate|compare|[0-9]+/replay)");
      if (!admin && !safe) {
        deny(res, 403, "Writer key required");
        return;
      }
      req.setAttribute("admin", admin);
    }
    chain.doFilter(req, res);
  }

  void deny(HttpServletResponse res, int code, String msg) throws IOException {
    res.setStatus(code);
    res.setContentType("application/json");
    res.getWriter().write("{\"error\":\"" + msg + "\"}");
  }
}

@RestController
public class Api {
  final Registry store;

  Api(Registry r) {
    store = r;
  }

  record Evaluation(Input input, String actor, Long supersedes, String reason) {}

  record Comparison(long id, String version) {}

  record Shadow(String candidate, String actor, java.time.LocalDate effective) {}

  @GetMapping("/rule-sets")
  public Object rules() {
    return Map.of(
        "name", "Everyday accounts", "versions", store.versions(), "history", store.history());
  }

  @GetMapping("/rule-versions/{id}")
  public Version version(@PathVariable String id) {
    return store.get(id);
  }

  @PostMapping("/rule-versions")
  public Version create(@RequestBody Policy spec) {
    return store.author(spec);
  }

  @PostMapping("/rule-versions/{id}/transition")
  public Version transition(@PathVariable String id, @RequestBody Transition t) {
    return store.transition(id, t);
  }

  @GetMapping("/decisions")
  public List<Stored> list() {
    return store.decisions();
  }

  @PostMapping("/decisions/evaluate")
  public Stored evaluate(@RequestBody Evaluation request, HttpServletRequest http) {
    if (request.supersedes != null && !Boolean.TRUE.equals(http.getAttribute("admin")))
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "Only writers can correct a decision");
    return store.evaluate(request.input, request.actor, request.supersedes, request.reason);
  }

  @GetMapping("/decisions/{id}")
  public Stored decision(@PathVariable long id) {
    return store.decision(id);
  }

  @PostMapping("/decisions/{id}/replay")
  public Replay replay(@PathVariable long id) {
    return store.replay(store.decision(id));
  }

  @PostMapping("/decisions/compare")
  public Decision compare(@RequestBody Comparison c) {
    return store.compare(store.decision(c.id), c.version);
  }

  @PostMapping("/shadow-runs")
  public ReportRow run(@RequestBody Shadow body) {
    return store.shadow(body.candidate, body.actor, body.effective);
  }

  @GetMapping("/shadow-runs")
  public List<Long> reports() {
    return store.jdbc().queryForList("select id from shadow_runs order by id desc", Long.class);
  }

  @GetMapping("/shadow-runs/{id}")
  public ReportRow report(@PathVariable long id) {
    return store.report(id);
  }

  @GetMapping("/metrics")
  public Object metrics() {
    return store
        .jdbc()
        .query(
            "select metrics::text from eval_runs order by id desc",
            (r, i) -> store.read(r.getString(1), Map.class));
  }

  @PostMapping("/metrics")
  public Object score() {
    return store.measure();
  }

  @GetMapping("/audit")
  public Audit events() {
    return store.audit();
  }

  @GetMapping("/decisions/{id}/context")
  public Evaluator.Context context(@PathVariable long id) {
    return store.context(id);
  }

  @GetMapping("/exports/decisions.json")
  public Object export() {
    return Map.of(
        "notice",
        "Synthetic data and invented policy only",
        "engine",
        ENGINE,
        "corpus",
        Study.CORPUS,
        "seed",
        Study.SEED,
        "decisions",
        store.decisions().stream()
            .map(s -> Map.of("decision", s, "context", store.context(s.id())))
            .toList());
  }

  @ExceptionHandler({
    IllegalArgumentException.class,
    NullPointerException.class,
    DataAccessException.class
  })
  @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
  public Object invalid(Exception ex) {
    return Map.of(
        "error",
        ex instanceof IllegalArgumentException && ex.getMessage() != null
            ? ex.getMessage()
            : "Missing, duplicate or invalid record");
  }
}
