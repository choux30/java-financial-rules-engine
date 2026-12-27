"use strict";
const $ = (s) => document.querySelector(s);
const esc = (v) =>
  String(v ?? "").replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ],
  );
const fmt = (x) => x.toLocaleString("en-US");
const paths = {
  decisions: "M5 3h14v18H5z M9 8h6M9 12h6M9 16h4",
  registry: "M3 5h7l2 2h9v13H3z M3 10h18",
  shadow: "M4 20V10M11 20V4M18 20v-7",
  metrics: "M2 12h5l3-8 4 16 3-8h5",
  audit: "M3 12a9 9 0 1 0 2-6L3 9m0-6v6h6m3-2v6l3 2",
  Fee: "M6 3h12v18l-3-2-3 2-3-2-3 2z M9 8h6 M9 12h5",
  Interest: "M3 17l7-7 4 4 7-9 M15 5h6v6",
  Limit: "M3 18a10 10 0 1 1 18 0H3ZM12 14l5-5 M6 14h1 M12 7v1",
  Eligibility:
    "M15 21v-2a6 5 0 0 0-12 0v2M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0M16 11l2 2 4-5",
  Hold: "M12 2l9 4v6q0 6-9 10-9-4-9-10V6zM10 9v6m4-6v6",
  check: "M5 12l4 4L19 6",
  alert: "M12 8v5m0 3v.2M12 3 2 21h20z",
  download: "M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5",
  compare: "M3 7h17l-4-4m5 14H4l4 4",
  search: "M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0ZM15 15l6 6",
  filter: "M3 7h5m4 0h9M3 17h10m4 0h4M8 5h4v4H8zM13 15h4v4h-4z",
  close: "M5 5l14 14M19 5 5 19",
  plus: "M12 4v16M4 12h16",
  replay: "M4 11a8 8 0 1 1 2 7M4 4v7h7",
  trace: "M5 4h4v4H5zM5 16h4v4H5zM7 8v8M13 6h7M13 18h7",
  code: "M8 5l-6 7 6 7M16 5l6 7-6 7",
};
const icon = (name, size = 17) =>
  '<svg aria-hidden="true" width="' +
  size +
  '" height="' +
  size +
  '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="' +
  paths[name] +
  '"/></svg>';
const nav = {
  decisions: "Decisions",
  registry: "Rule registry",
  shadow: "Shadow reports",
  metrics: "Metrics",
  audit: "Audit log",
};
const money = (r) => (r.amount ? "$" + r.amount.value : esc(r.outcome));
const badge = (v, warn = false) =>
  '<span class="chip ' +
  (warn ? "review" : "") +
  '">' +
  icon(warn ? "alert" : "check", 14) +
  esc(v) +
  "</span>";
const btn = (id, name, ic, cls = "") =>
  '<button class="btn ' +
  cls +
  '" id="' +
  id +
  '">' +
  (ic ? icon(ic) : "") +
  name +
  "</button>";
const heading = (name, desc, tools = "") =>
  '<div class="title"><div><h1>' +
  name +
  "</h1><p>" +
  desc +
  '</p></div><div class="tools">' +
  tools +
  "</div></div>";
const table = (headers, rows) =>
  '<div class="scroll" tabindex="0" role="region" aria-label="' +
  esc(headers[0]) +
  ' table"><table><thead><tr>' +
  headers.map((h) => '<th scope="col">' + h + "</th>").join("") +
  "</tr></thead><tbody>" +
  rows
    .map((r) => "<tr>" + r.map((x) => "<td>" + x + "</td>").join("") + "</tr>")
    .join("") +
  "</tbody></table></div>";
const panel = (name, text, content) =>
  '<section class="panel"><div class="pad"><h2>' +
  name +
  "</h2><p>" +
  text +
  "</p></div>" +
  content +
  "</section>";
const cards = (items) =>
  '<div class="cards">' +
  items
    .map(
      ([name, val, s]) =>
        '<div class="panel"><p>' +
        name +
        "</p><h2>" +
        val +
        "</h2><small>" +
        s +
        "</small></div>",
    )
    .join("") +
  "</div>";
const json = (x) => "<pre>" + esc(JSON.stringify(x, null, 2)) + "</pre>";
const date = (s) =>
  s
    ? new Date(s + "T00:00:00").toLocaleDateString("en-US", {
        month: "short",
        day: "numeric",
        year: "numeric",
      })
    : "Missing date";
const offline = !!window.snapshot;
let data = window.snapshot,
  selected,
  page,
  params,
  timer,
  tab = "trace";
function say(msg) {
  $("#notice").textContent = msg;
  clearTimeout(timer);
  timer = setTimeout(() => ($("#notice").textContent = ""), 5000);
}
function modal(title, html) {
  $("dialog").innerHTML =
    '<div class="spread"><h2 id="dialogtitle">' +
    title +
    '</h2><button id="close" class="btn iconbtn" aria-label="Close">' +
    icon("close") +
    "</button></div>" +
    html;
  $("#close").onclick = () => $("dialog").close();
  $("dialog").showModal();
}
function download(filename, item) {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(
    new Blob(
      [
        JSON.stringify(
          {
            notice: "Synthetic data and invented policy",
            engine: "1.0.0",
            calendar: "US-01",
            corpus: "gold-01",
            seed: "grid-01",
            item,
          },
          null,
          2,
        ),
      ],
      { type: "application/json" },
    ),
  );
  a.download = filename + ".json";
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
}
async function api(path, body, key = "demo-reader") {
  const response = await fetch("/" + path, {
    method: body ? "POST" : "GET",
    headers: { "X-API-Key": key, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
  const payload = await response.json();
  if (!response.ok) throw Error(payload.error || "Request failed");
  return payload;
}
async function load() {
  if (!offline) {
    const [rows, registry, audit, metrics, ids] = await Promise.all(
      ["decisions", "rule-sets", "audit", "metrics", "shadow-runs"].map((x) =>
        api(x),
      ),
    );
    if (!rows.length || !ids.length) {
      setTimeout(load, 1200);
      return;
    }
    data = {
      rows,
      registry,
      audit,
      metrics,
      ids,
      run: await api("shadow-runs/" + ids[0]),
    };
  }
  render();
}
const waves =
  '<svg aria-hidden="true" class="waves" viewBox="0 0 460 220" preserveAspectRatio="none"><defs><linearGradient id="ink"><stop stop-color="#729aff" stop-opacity="0"/><stop offset="1" stop-color="#739cff" stop-opacity=".63"/></linearGradient></defs><g stroke="url(#ink)" fill="none" stroke-width=".85">' +
  Array.from(
    { length: 38 },
    (_, i) =>
      '<path d="M0 ' +
      (28 + i * 4) +
      " C 145 " +
      (205 + i * 4) +
      " 204 " +
      (-50 + i * 9) +
      " 332 " +
      (42 + i * 4) +
      " S 455 " +
      (22 + i * 5) +
      " 530 " +
      (-135 + i * 9) +
      '"/>',
  ).join("") +
  "</g></svg>";
function steps(r) {
  const skip = r.trace.filter((s) => s.code === "skip");
  return (
    '<div class="steps">' +
    r.trace
      .filter((s) => s.code !== "skip")
      .map((s, i) => {
        const ok = s.status === "Matched";
        return (
          '<div class="step"><div class="circle ' +
          (ok ? "" : "amber") +
          '">' +
          icon(ok ? "check" : "alert", 16) +
          '</div><div class="body"><div class="heading"><h3>' +
          esc(s.title) +
          "</h3>" +
          (s.citation === "none"
            ? ""
            : '<span class="ref">' + esc(s.citation) + "</span>") +
          '<span class="' +
          (ok ? "pass" : "review") +
          '">' +
          esc(s.status) +
          "</span></div><p>" +
          esc(s.text) +
          "</p>" +
          (i === 0 && skip.length
            ? "<details><summary>" +
              skip.length +
              " clauses not matched</summary>" +
              skip
                .map(
                  (t) => "<p>" + esc(t.citation) + " · " + esc(t.text) + "</p>",
                )
                .join("") +
              "</details>"
            : "") +
          "</div></div>"
        );
      })
      .join("") +
    "</div>"
  );
}
function sync() {
  const hash = "#" + page + (params.size ? "?" + params : "");
  try {
    history.replaceState(null, "", hash);
  } catch {}
}
function selectOptions(key, name, options) {
  return (
    '<select id="' +
    key +
    '" aria-label="' +
    name +
    '"><option value="">All ' +
    name +
    "</option>" +
    [...new Set(options.filter(Boolean))]
      .map(
        (v) =>
          "<option " +
          (params.get(key) === String(v) ? "selected" : "") +
          ">" +
          esc(v) +
          "</option>",
      )
      .join("") +
    "</select>"
  );
}
function explorer() {
  $("#main").innerHTML =
    heading(
      "Decision explorer",
      "Inspect the rules, inputs and calculations behind each decision.",
      btn("export", "Export JSON", "download") +
        (offline
          ? btn("compare", "Compare versions", "compare", "primary")
          : btn("evaluate", "New evaluation", "plus", "primary")),
    ) +
    '<div class="grid"><section class="panel" aria-label="Decision list"><div class="filters"><div class="spread"><div class="row"><h2>Decisions</h2><span class="tag" id="count"></span></div><button id="reset" hidden>Clear filters</button></div><div class="tools"><label class="search">' +
    icon("search", 18) +
    '<input type="search" aria-label="Search decisions" placeholder="Search decisions or accounts" value="' +
    esc(params.get("q")) +
    '"></label><button id="filter" class="btn iconbtn" aria-label="Filters" aria-expanded="false">' +
    icon("filter", 19) +
    '</button></div><div class="extra" hidden>' +
    selectOptions(
      "family",
      "families",
      data.rows.map((s) => s.input.action),
    ) +
    selectOptions(
      "outcome",
      "outcomes",
      data.rows.map((s) => s.result.outcome),
    ) +
    selectOptions(
      "version",
      "versions",
      data.rows.map((s) => s.result.version),
    ) +
    selectOptions(
      "trigger",
      "triggers",
      data.rows.map((s) => s.result.trigger),
    ) +
    '</div></div><div class="list" tabindex="0" aria-label="Matching decisions" role="region"></div></section><section class="panel" id="detail" aria-label="Selected decision" tabindex="-1"></section></div>';
  $("#filter").onclick = () => {
    $(".extra").hidden = !$(".extra").hidden;
    $("#filter").setAttribute("aria-expanded", !$(".extra").hidden);
  };
  if (["family", "version", "outcome", "trigger"].some((k) => params.has(k)))
    $("#filter").click();
  function update(key, v) {
    if (v) params.set(key, v);
    else params.delete(key);
    params.delete("id");
    list();
  }
  $(".search input").oninput = (e) => update("q", e.target.value);
  document
    .querySelectorAll(".extra select")
    .forEach((n) => (n.onchange = () => update(n.id, n.value)));
  $("#reset").onclick = () => {
    params = new URLSearchParams();
    explorer();
  };
  $("#export").onclick = async () => {
    const row = selected,
      { other, context, ...decision } = row;
    download("Clausework-D" + row.id, {
      decision,
      context: context || (await api("decisions/" + row.id + "/context")),
    });
  };
  if (!offline) $("#evaluate").onclick = evaluate;
  list();
}
function list() {
  const q = (params.get("q") || "").toLowerCase();
  const rows = data.rows.filter(
    (s) =>
      [
        s.title,
        s.input.label,
        s.input.action,
        s.input.type,
        s.result.outcome,
        s.result.trigger,
        s.input.asOf,
        "D-" + s.id,
      ]
        .join(" ")
        .toLowerCase()
        .includes(q) &&
      Object.entries({
        family: s.input.action,
        outcome: s.result.outcome,
        version: s.result.version,
        trigger: s.result.trigger,
      }).every(([k, v]) => !params.has(k) || params.get(k) === v),
  );
  selected = rows.find((s) => s.id === Number(params.get("id"))) || rows[0];
  $("#count").textContent = rows.length;
  $("#reset").hidden = rows.length === data.rows.length;
  $("#filter").classList.toggle("on", !$("#reset").hidden);
  $(".list").innerHTML =
    rows
      .map((s) => {
        const x = s.input,
          r = s.result;
        return (
          '<button class="item" data-key="' +
          s.id +
          '" aria-pressed="' +
          (s === selected) +
          '"><span class="icon ' +
          x.action +
          '">' +
          icon(x.action, 21) +
          "</span><span><strong>" +
          esc(s.title) +
          "</strong><small>" +
          esc(x.label) +
          " · " +
          esc(x.type) +
          '</small></span><span class="end">' +
          (r.amount
            ? "<b>" + money(r) + "</b>"
            : '<span class="chip ' +
              (r.trigger || ["Held", "Ineligible"].includes(r.outcome)
                ? "review"
                : "") +
              '">' +
              esc(r.outcome) +
              "</span>") +
          "<small>" +
          esc(r.version) +
          "</small></span></button>"
        );
      })
      .join("") ||
    '<p class="empty">No decisions match. Try another filter.</p>';
  if (params.has("id") && $(".item[aria-pressed=true]"))
    $(".list").scrollTop =
      $(".item[aria-pressed=true]").offsetTop - $(".item").offsetTop;
  for (const el of document.querySelectorAll(".item"))
    el.onclick = () => {
      $(".item[aria-pressed=true]")?.setAttribute("aria-pressed", "false");
      el.setAttribute("aria-pressed", "true");
      selected = rows.find((r) => r.id === +el.dataset.key);
      params.set("id", selected.id);
      sync();
      tab = "trace";
      detail();
      if (innerWidth <= 900) {
        $("#detail").focus({ preventScroll: true });
        $("#detail").scrollIntoView({ block: "start" });
      }
    };
  for (const k of ["export", "compare"])
    if ($("#" + k)) $("#" + k).disabled = !selected;
  sync();
  detail();
}
function detail() {
  const target = $("#detail");
  if (!selected) {
    target.innerHTML =
      '<p class="empty">Select another decision to inspect its trace.</p>';
    return;
  }
  const s = selected,
    r = s.result,
    x = s.input,
    warning = !!r.trigger || ["Held", "Ineligible"].includes(r.outcome);
  target.innerHTML =
    '<div class="hero">' +
    waves +
    '<div class="spread"><div class="label">' +
    icon(x.action, 19) +
    ({
      Fee: "Monthly fee",
      Interest: "Interest accrual",
      Limit: "Transaction limit",
      Eligibility: "Eligibility check",
      Hold: "Review hold",
    }[x.action] || "Review") +
    " <span> / </span> " +
    esc(x.label) +
    '</div><div class="label"><span>' +
    date(x.asOf) +
    '</span></div></div><div class="row amount"><h2>' +
    money(r) +
    (r.amount ? " <small>USD</small>" : "") +
    "</h2>" +
    (r.amount ? badge(r.outcome) : badge(r.trigger || x.action, warning)) +
    "</div><p>" +
    esc(r.answer) +
    "</p></div>" +
    '<div class="meta">' +
    [
      ["Account type", x.type],
      ["Policy version", r.version],
      ["Deciding clause", r.rule],
      ["Calendar", r.calendar],
    ]
      .map(
        ([k, v]) =>
          "<div><small>" +
          k +
          "</small><b>" +
          esc(v || "Unknown") +
          "</b></div>",
      )
      .join("") +
    "</div>" +
    '<div class="tabs">' +
    Object.entries({ trace: "Decision trace", snapshot: "Inputs", raw: "JSON" })
      .map(
        ([k, v]) =>
          '<button data-tab="' +
          k +
          '" aria-pressed="' +
          (tab === k) +
          '" class="' +
          (tab === k ? "active" : "") +
          '">' +
          icon({ trace: "trace", snapshot: "decisions", raw: "code" }[k]) +
          v +
          "</button>",
      )
      .join("") +
    "</div>" +
    (tab === "trace"
      ? steps(r)
      : tab === "raw"
        ? '<div class="pad">' + json({ input: x, result: r }) + "</div>"
        : table(
            ["Snapshot field", "Value"],
            Object.entries(x).map(([k, v]) => [
              k,
              esc(
                v == null
                  ? "Missing"
                  : typeof v === "object"
                    ? JSON.stringify(v)
                    : v,
              ),
            ]),
          )) +
    '<div class="spread bottom"><small>Decision D-' +
    String(s.id).padStart(4, "0") +
    " · Engine " +
    r.engine +
    '</small><div class="row">' +
    (offline ? "" : btn("compare", "Compare", "compare")) +
    btn("replay", offline ? "Replay result" : "Replay", "replay") +
    "</div></div>";
  document.querySelectorAll("[data-tab]").forEach(
    (b) =>
      (b.onclick = () => {
        tab = b.dataset.tab;
        detail();
        $(".tabs .active").focus({ preventScroll: true });
      }),
  );
  $("#compare").onclick = () => compare(s);
  $("#replay").onclick = async () => {
    if (offline) {
      const m = data.metrics[0];
      modal(
        "Recorded replay",
        badge(m.replayed + " of " + m.stored + " identical") +
          '<p class="pad">The Java service replayed this decision with its original inputs, clauses and calendar. This offline copy shows the saved result. Run the service to execute a fresh replay.</p><h3>Snapshot hash</h3><code>' +
          esc(s.inputHash) +
          "</code>",
      );
      return;
    }
    const result = await api("decisions/" + s.id + "/replay", {});
    modal(
      "Snapshot replay",
      badge(
        result.identical ? "Identical decision and trace" : "Mismatch",
        !result.identical,
      ) + steps(result.result),
    );
  };
}
function difference(left, right) {
  const l = left.trace.filter((s) => s.code !== "skip"),
    r = right.trace.filter((s) => s.code !== "skip");
  return (
    '<div class="compare">' +
    [left, right]
      .map(
        (x) =>
          "<div><small>" +
          esc(x.version) +
          "</small><h2>" +
          money(x) +
          "</h2><p>" +
          esc(x.answer) +
          "</p></div>",
      )
      .join("") +
    Array.from({ length: Math.max(l.length, r.length) }, (_, i) =>
      [l[i], r[i]]
        .map(
          (t) =>
            '<div class="' +
            (l[i]?.text === r[i]?.text ? "" : "changed") +
            '">' +
            (l[i]?.text === r[i]?.text ? "" : "<small>Changed</small><br>") +
            (t
              ? "<b>" +
                esc(t.title) +
                " · " +
                esc(t.citation) +
                "</b><p>" +
                esc(t.text) +
                "</p>"
              : "No step") +
            "</div>",
        )
        .join(""),
    ).join("") +
    "</div>"
  );
}
async function compare(s) {
  let version = s.result.version === "v2" ? "v1" : "v2";
  const result =
    s.other || (await api("decisions/compare", { id: s.id, version }));
  modal(
    "Compare versions",
    "<p>Same inputs with the second policy forced. Changed steps are marked below.</p><br>" +
      (offline
        ? ""
        : selectOptions(
            "compareTo",
            "versions",
            data.registry.versions.map((v) => v.spec.id),
          )) +
      '<div id="diff">' +
      difference(s.result, result) +
      "</div>",
  );
  if (!offline) {
    $("#compareTo").value = version;
    $("#compareTo").onchange = async (e) => {
      if (e.target.value)
        $("#diff").innerHTML = difference(
          s.result,
          await api("decisions/compare", { id: s.id, version: e.target.value }),
        );
    };
  }
}
function actionForm(title, fields, path, writer) {
  modal(
    title,
    '<form class="stack"><p>Use invented data only. Review the JSON before submitting.</p><textarea aria-label="Request JSON" required>' +
      esc(JSON.stringify(fields, null, 2)) +
      "</textarea>" +
      (writer
        ? '<input required type="password" aria-label="Writer key" placeholder="Private writer key" autocomplete="off">'
        : "") +
      '<p role="alert"></p><button class="btn primary">Submit</button></form>',
  );
  $("dialog form").onsubmit = async (e) => {
    e.preventDefault();
    try {
      const body = JSON.parse($("textarea").value);
      const res = await api(path, body, $("dialog input")?.value);
      $("dialog").close();
      if (path === "decisions/evaluate")
        location.hash = "decisions?id=" + res.id;
      await load();
      say("Saved successfully");
    } catch (err) {
      $("dialog [role=alert]").textContent = err.message;
    }
  };
}
function evaluate() {
  actionForm(
    "New synthetic evaluation",
    {
      input: { ...(selected || data.rows[0]).input, label: "CW-3000" },
      actor: "Reader",
    },
    "decisions/evaluate",
    false,
  );
}
function registry() {
  const versions = data.registry.versions;
  $("#main").innerHTML =
    heading(
      "Rule registry",
      "Everyday accounts · All citations refer to the invented policy handbook.",
      offline ? "" : btn("draft", "New draft", "plus", "primary"),
    ) +
    '<div class="stack">' +
    versions
      .slice()
      .reverse()
      .map((v) => {
        const p = v.spec,
          run = data.run.report;
        const validRun =
          run.candidate === p.id &&
          run.baseline === versions.find((x) => x.state === "active")?.spec.id;
        const next = {
          draft: "in_review",
          in_review: "approved",
          approved: "active",
          superseded: "active",
        }[v.state];
        const tools = offline
          ? ""
          : (v.state === "active" || v.state === "retired"
              ? ""
              : btn("run" + p.id, "Run shadow", "shadow")) +
            (next && (next !== "active" || validRun)
              ? btn(
                  "next" + p.id,
                  v.state === "superseded"
                    ? "Roll back"
                    : "Move to " + next.replace("_", " "),
                  "check",
                )
              : "");
        return (
          '<section class="panel"><div class="pad stack"><div class="spread"><div class="heading"><h2>Everyday accounts · ' +
          esc(p.id) +
          '</h2><span class="tag blue">' +
          esc(v.state.replace("_", " ")) +
          '</span></div><div class="tools">' +
          tools +
          "</div></div><p>" +
          esc(p.reason) +
          "<br>" +
          date(p.start) +
          " to " +
          date(p.end) +
          " · Author " +
          esc(p.author) +
          " · Approver " +
          esc(v.approver || "pending") +
          '</p><div class="row wrap"><a href="#audit?entity=' +
          p.id +
          '">Transition history ↗</a>' +
          (v.shadowReady ? '<a href="#shadow">Shadow reports ↗</a>' : "") +
          "</div><details " +
          (v.state === "active" ? "open" : "") +
          "><summary>" +
          p.rules.length +
          " clauses</summary>" +
          table(
            [
              "Clause",
              "Template",
              "Applies to",
              "Parameters",
              "Priority",
              "Review by",
            ],
            p.rules.map((r) => [
              esc(r.citation),
              esc(r.kind),
              esc(r.type),
              Object.entries(r.params)
                .map(([k, val]) => esc(k) + " = " + esc(val))
                .join(" · "),
              r.priority,
              esc(r.reviewBy),
            ]),
          ) +
          "</details></div></section>"
        );
      })
      .join("") +
    "</div>";
  if (offline) return;
  $("#draft").onclick = () =>
    actionForm(
      "Author a policy version",
      {
        ...versions.find((x) => x.state === "active").spec,
        id: "v3",
        author: "Avery",
        reason: "Annual policy review",
        start: "2028-01-01",
        end: "2028-12-31",
      },
      "rule-versions",
      true,
    );
  versions.forEach(({ state, spec: p }) => {
    if ($("#run" + p.id))
      $("#run" + p.id).onclick = () =>
        actionForm(
          "Run shadow study",
          {
            candidate: p.id,
            actor: "Avery",
            effective: state === "superseded" ? "2027-01-01" : p.start,
          },
          "shadow-runs",
          true,
        );
    if ($("#next" + p.id))
      $("#next" + p.id).onclick = () =>
        actionForm(
          "Transition " + p.id,
          {
            state: {
              draft: "in_review",
              in_review: "approved",
              approved: "active",
              superseded: "active",
            }[state],
            actor: "Morgan",
            reason: "",
            effective:
              state === "superseded" ? data.run.report.effective : null,
          },
          "rule-versions/" + p.id + "/transition",
          true,
        );
  });
}
function shadow() {
  const { report: r, id } = data.run,
    t = r.total,
    n = fmt(r.population);
  const original = data.registry.history.find(
    (e) => e.version === r.candidate && e.effective === r.effective,
  );
  $("#main").innerHTML =
    heading(
      "Shadow reports",
      "Run " +
        id +
        " · " +
        r.baseline +
        " → " +
        r.candidate +
        " · " +
        n +
        " synthetic accounts · Effective " +
        date(r.effective),
      (offline ? "" : selectOptions("runs", "runs", data.ids)) +
        btn("report", "Export report", "download"),
    ) +
    '<div class="stack">' +
    cards([
      [
        "Lost eligibility",
        fmt(t.lost),
        "of " + n + " applicants · " + t.gained + " gained",
      ],
      [
        "Higher fees",
        fmt(t.higher),
        "of " + n + " accounts · " + t.lower + " lower",
      ],
      [
        "Newly released",
        fmt(t.released),
        t.held + " newly held · " + fmt(r.population * 2) + " checks",
      ],
      [
        "Net amount change",
        (t.delta.startsWith("-") ? "−" : "+") + "$" + t.delta.replace("-", ""),
        "USD across " + n + " accounts",
      ],
    ]) +
    panel(
      "Impact by account type",
      "Each row includes every account in the segment, including unchanged outcomes.",
      table(
        [
          "Segment",
          "Accounts",
          "Higher fees",
          "Lower fees",
          "Lost eligibility",
          "Gained",
          "New holds",
          "Released",
          "Net USD",
        ],
        Object.entries(r.segments).map(([name, v]) => [
          name,
          fmt(v.accounts),
          v.higher,
          v.lower,
          v.lost,
          v.gained,
          v.held,
          v.released,
          v.delta,
        ]),
      ),
    ) +
    panel(
      "Changed decisions",
      fmt(r.changed) +
        " of " +
        fmt(r.evaluations) +
        " population decisions changed. Forcing both policies also changed " +
        r.goldenChanged +
        " of " +
        r.goldenCompared +
        " reference cases.",
      table(
        ["Family", "Changed", "Evaluated"],
        Object.entries(r.families).map(([k, v]) => [k, fmt(v), n]),
      ),
    ) +
    '<div class="panel pad stack"><h2>Largest individual changes</h2>' +
    r.largest
      .map(
        (p, i) =>
          '<div class="spread"><span>' +
          esc(p.input.label) +
          " · " +
          p.input.type +
          " · " +
          money(p.before) +
          " → " +
          money(p.after) +
          '</span><button class="openPair" data-i="' +
          i +
          '">Compare traces ↗</button></div>',
      )
      .join("") +
    "<p>Activation gate · " +
    (original
      ? "Version " +
        r.candidate +
        " activated on " +
        date(original.effective) +
        "."
      : "Report saved. Approval and a matching baseline are required before activation.") +
    "</p></div>" +
    '<div class="panel pad stack"><h2>All changes</h2><label class="search">' +
    icon("search") +
    '<input type="search" aria-label="Search changes" placeholder="Search by account, family or outcome"></label><div id="results"></div></div></div>';
  $("#report").onclick = () => download("Clausework-shadow-" + id, data.run);
  if (!offline) {
    $("#runs").value = id;
    $("#runs").onchange = async (e) => {
      if (e.target.value) {
        data.run = await api("shadow-runs/" + e.target.value);
        shadow();
      }
    };
  }
  document.querySelectorAll(".openPair").forEach(
    (el) =>
      (el.onclick = () => {
        const p = r.largest[el.dataset.i];
        modal(p.input.label, difference(p.before, p.after));
      }),
  );
  function changes(q = "", start = 0) {
    const rows = r.changes.filter((x) =>
      Object.values(x).join(" ").toLowerCase().includes(q.toLowerCase()),
    );
    $("#results").innerHTML =
      '<div class="spread"><p>' +
      fmt(rows.length) +
      " matches · Page " +
      (1 + start / 25) +
      " of " +
      Math.max(1, Math.ceil(rows.length / 25)) +
      '</p><div class="row">' +
      (start ? btn("prev", "Previous") : "") +
      (start + 25 < rows.length ? btn("next", "Next") : "") +
      "</div></div><div>" +
      table(
        ["Account", "Family", "Before", "After", "USD change", "Reason"],
        rows
          .slice(start, start + 25)
          .map((c) => [
            c.account,
            c.action,
            c.before,
            c.after,
            c.delta,
            esc(c.why),
          ]),
      ) +
      "</div>";
    if ($("#prev")) $("#prev").onclick = () => changes(q, start - 25);
    if ($("#next")) $("#next").onclick = () => changes(q, start + 25);
  }
  $(".search input").oninput = (e) => changes(e.target.value);
  changes();
}
function metrics() {
  const m = data.metrics[0],
    r = data.run.report;
  $("#main").innerHTML =
    heading(
      "Corpus & metrics",
      "Reference cases · " + m.corpus + " · Engine " + m.engine,
      offline ? "" : btn("score", "Run checks", "replay"),
    ) +
    '<div class="stack">' +
    cards([
      [
        "Regression gate",
        m.pass ? "Passed" : "Failed",
        m.cases + " reference cases",
      ],
      [
        "Exact replay",
        m.replayed + " / " + m.stored,
        "Stored snapshots at last run",
      ],
      ["Needs review", m.abstain + " / " + m.cases, "Cases routed to a human"],
      [
        "Review precision",
        m.abstain ? m.correct + " / " + m.abstain : "Unavailable",
        m.abstain ? "Correct review triggers" : "No cases routed to review",
      ],
    ]) +
    panel(
      "Reference results",
      "Exact match checks the outcome, version, trigger and cents. Trace agreement checks the deciding citation and ordered decision steps.",
      table(
        ["Family", "Exact match", "Trace agreement"],
        Object.entries(m.family).map(([name, [n, a, b]]) => [
          name,
          a + " / " + n,
          b + " / " + n,
        ]),
      ),
    ) +
    panel(
      "Evaluation latency",
      "Shadow run " +
        data.run.id +
        " · " +
        fmt(r.evaluations) +
        " single evaluations, excluding database and network time.",
      table(
        ["Median", "95th percentile", "99th percentile"],
        [[r.p50Micros + " µs", r.p95Micros + " µs", r.p99Micros + " µs"]],
      ),
    ) +
    panel(
      "Evaluation history",
      "Generated properties run in Maven. This console does not receive CI results.",
      table(
        ["Run", "Corpus", "Engine", "Cases", "Replayed", "Gate"],
        data.metrics.map((x, i) => [
          data.metrics.length - i,
          x.corpus,
          x.engine,
          x.cases,
          x.replayed + " / " + x.stored,
          x.pass ? "Passed" : "Failed",
        ]),
      ),
    ) +
    "<p>These measurements describe invented policy and synthetic accounts only.</p></div>";
  if (!offline)
    $("#score").onclick = () =>
      actionForm("Recheck corpus and replay", {}, "metrics", true);
}
function audit() {
  const a = data.audit;
  $("#main").innerHTML =
    heading(
      "Audit log",
      "Each event carries the hash of the previous entry.",
      badge(a.verified ? "Chain verified" : "Chain mismatch", !a.verified),
    ) +
    '<div class="panel"><div class="pad tools wrap">' +
    selectOptions(
      "entity",
      "entities",
      a.events.map((e) => e.entity),
    ) +
    selectOptions(
      "event",
      "events",
      a.events.map((e) => e.type),
    ) +
    '</div><div id="events"></div></div>';
  function show() {
    const rows = a.events.filter(
      (x) =>
        (!$("#entity").value || x.entity === $("#entity").value) &&
        (!$("#event").value || x.type === $("#event").value),
    );
    $("#events").innerHTML = table(
      ["Event", "Entity", "Actor", "Reason", "Evidence"],
      rows.map((e) => [
        "<b>" +
          esc(e.type.replace("_", " ")) +
          "</b><br><small>" +
          esc(e.payload.at.slice(0, 19).replace("T", " ")) +
          " UTC</small>",
        esc(e.entity),
        esc(e.actor),
        esc(e.payload.reason),
        "<details><summary>View event</summary>" + json(e) + "</details>",
      ]),
    );
  }
  for (const el of document.querySelectorAll("select"))
    el.onchange = () => {
      if (el.value) params.set(el.id, el.value);
      else params.delete(el.id);
      sync();
      show();
    };
  show();
}
function render() {
  if (!data) return;
  let [view, query] = location.hash.slice(1).split("?");
  page = Object.hasOwn(nav, view) ? view : "decisions";
  params = new URLSearchParams(query);
  tab = "trace";
  $("nav").innerHTML = Object.entries(nav)
    .map(
      ([k, v]) =>
        '<a href="#' +
        k +
        '" ' +
        (page === k ? 'aria-current="page"' : "") +
        ">" +
        icon(k, 18) +
        '<span class="wide">' +
        v +
        '</span><span class="narrow">' +
        {
          decisions: "Decisions",
          registry: "Rules",
          shadow: "Impact",
          metrics: "Metrics",
          audit: "Audit",
        }[k] +
        "</span></a>",
    )
    .join("");
  document.title = "Clausework · " + nav[page];
  $("#stamp").textContent =
    (offline ? "Offline snapshot · " : "") +
    "Engine 1.0.0 · " +
    data.registry.versions.map((x) => x.spec.id).join(" / ") +
    " · US-01 · gold-01 · grid-01";
  ({ decisions: explorer, registry, shadow, metrics, audit })[page]();
  window.scrollTo(0, 0);
}
window.addEventListener("hashchange", () => {
  render();
  $("#main").focus({ preventScroll: true });
});
window.addEventListener("unhandledrejection", (e) => say(e.reason.message));
load().catch((e) => {
  $("#main").innerHTML =
    "<h1>Console unavailable</h1><p>" +
    esc(e.message) +
    '</p><button class="btn" onclick="location.reload()">Retry</button>';
});
