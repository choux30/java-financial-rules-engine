This is a decision and explanation aid built on synthetic accounts and invented policy. It never moves money, never opens or closes an account, never approves credit, never sets a real price, and never gives financial, tax, or legal advice. A human owns every policy change and every customer-facing decision.

# Clausework

Demo: full service runs locally (see Quick start). No hosted demo.

A reviewer sees a USD 4.50 fee on an account with an average balance of USD 812.40. The current schedule says USD 6.00. Both calculations are correct. The account kept its opening terms, and the version history explains why.

The same policy change makes 1,200 of 5,000 synthetic applicants ineligible. Clausework counts them before activation, then checks the forecast against the activated version. Each change links the decision to the specific terms, inputs and calculation.

[Decision trace](docs/decision.png) · [Impact report](docs/shadow.png) · [Policy handbook](backend/seeds/policy.md) · [Verification](docs/verification.md) · [API contract](backend/app/src/main/resources/static/openapi.json)

## Run locally on a Mac

With Docker Desktop running, open Terminal in the folder containing this README. The first run downloads the images and Maven dependencies.

```sh
sh setup.sh
docker compose up --build -d
open http://localhost:8080
```

Allow the service to seed PostgreSQL. If the browser opens before the service starts, reload after the startup message in `docker compose logs -f console`. Use `docker compose down` to stop while retaining the local data. Keep the generated .env file private. No model key, cloud account or paid API is required.

## Two-minute walkthrough

1. In **Decisions**, open **Grandfathered monthly fee**. Follow §0.1 to §1.1. **Compare** forces v2 to show USD 6.00. **Replay** uses the stored inputs and terms.
2. Open **Percentage fee capped**. USD 8,400 × 0.005 produces USD 42.00 before the USD 12.00 cap. The next two records show the floor and equality at the cap.
3. Open **Shadow reports**. Under v2, 300 applicants in each segment lose eligibility. Search the changes for Eligibility to inspect the deciding criterion.
4. Return to **Decisions** and search for *conflicting*. The checker names §1.1 and §1.9 and asks for human review. Search for *No matching* to see an uncovered case.

The offline HTML copy contains saved Java results, frozen contexts and forced comparisons. Live authoring, new evaluations, new reports and fresh replay require the Java service. Public hosting awaits review.

## Design

Java 21 and Spring Boot demonstrate a backend stack used in enterprise engineering. The Maven domain module depends only on the JDK at runtime. The app module provides Spring MVC, a same-origin HTML/CSS/JavaScript console, JDBC, Flyway and PostgreSQL. Keeping browser code small makes it easier to check that the text comes directly from stored traces. The browser performs no policy arithmetic.

* **Versioned rules.** Immutable records bind a template, segment, priority, parameters, citation and review date. A change needs a reason, a separate approver label and a shadow report bound to its effective date, baseline and activation history. The founding baseline is the only bootstrap exception.
* **Readable evidence.** Every decision starts with a plain-language answer. Expand skipped clauses to see why they did not match. Amounts use USD decimal strings and BigDecimal. HALF_EVEN rounds a tie to the nearest even cent.
* **Stable history.** The snapshot, input hash, selected policy timeline, calendar and output are stored together. A correction appends a new row. A rollback appends a forward activation. Replay checks the canonical serialized result using the same engine release.
* **Measured change.** Paired evaluations compare the same population under a continued baseline and a proposed schedule. The report includes every changed decision, segment totals and both traces for the largest changes.
* **Human review.** Conflicts, uncovered cases, unsupported currency, missing inputs and out-of-range values produce a named review trigger. The two deliberately broken policy fixtures only run in isolation.

## Rule contracts

| Family | Inputs and parameters | Boundary and review behavior |
| --- | --- | --- |
| Fee | Opening terms, migrations, type, average balance. Tier, percentage with floor and cap, or flat rate | Lower tier bounds inclusive. Clamp before rounding. Unknown opening terms require review. |
| Interest | Constant daily balance, start and end date, annual rate | Count both dates under actual/365 fixed. Round only at posting. Split a period if rates differ. |
| Limit | Segment, tenure, amount, previous business window, daily and monthly totals | Equality passes. Closed dates retain the preceding business window. Open days advance at 17:00. Invalid totals require review. |
| Eligibility | Opening or product criteria, age, verification, product tenure | Minimum thresholds inclusive. Missing tenure for a product requires review. |
| Hold | Proposed amount, flag, local time, calendar | A flag or reaching the threshold requests human review. The next review date is a business day. Missing flags require review. |

The [policy model](docs/policy-model.md) covers scope, assumptions and example requests.

## Failure modes

| Failure | Guardrail | Evidence |
| --- | --- | --- |
| New fees reach old accounts | Select dates, opening terms and migrations before evaluation | Grandfathered and migration cases, effectiveOrdering |
| Percentage exceeds cap | Clamp raw decimal amount | Fee cases, boundedFee |
| Daily rounding loses cents | Carry the numerator to posting | Month-length and leap-year cases |
| A closed day resets usage | Pinned calendar, cutoff and prior window | Weekend carryover, Monday reset, June holiday cases |
| An eligibility change goes unnoticed | Require a matching report before activation | workflow, independentShadowTotals, comparePredictionToActivatedTimeline |
| Equal priorities select by row order | Reject duplicate priority and abstain on ties | invalidPolicies, conflicting clauses fixture |
| Binary arithmetic or numeric JSON changes cents | Domain source check, typed string inputs and output amounts | architecture, permissionsAndWire |
| A correction overwrites history | Database triggers and linked supersession | databaseEnforcesAppendOnly, correctionPreservesReplay |
| A report is reused for a different rollback date | Include the proposed date in the activation check | rollbackIsForwardOnly |

## Measurements

Local verification ran 175 JVM tests, including 155 reference decisions and five properties with 1,000 trials each. All 155 outcomes and deciding-step sequences matched. All 155 stored records replayed identically. Eleven of 155 cases required review and all 11 had the intended trigger. For 25,000 simulated decisions, every one of the 2,069 predicted changes matched the activated timeline. These figures measure only this invented policy and population. A real deployment would require compliance and legal review, disclosure review, operational controls and representative shadow traffic.

| Family | Exact outcome and amount | Decision steps | Population changes |
| --- | ---: | ---: | ---: |
| Fee | 40/40 | 40/40 | 363/5,000 |
| Interest | 32/32 | 32/32 | 0/5,000 |
| Limit | 32/32 | 32/32 | 506/5,000 |
| Eligibility | 26/26 | 26/26 | 1,200/5,000 |
| Hold | 25/25 | 25/25 | 0/5,000 |

In one seed run, median, p95 and p99 evaluation times were 14, 80 and 203 microseconds across 25,000 candidate evaluations. These timings exclude network and database work. They vary by machine, workload and JVM warmup.

## Build or adopt

The five templates keep the amount, date and review semantics small enough to audit directly. A team with large interdependent rule sets or extensive decision tables should evaluate Drools. A team managing long-running business processes and human tasks should also assess Camunda or a supported decision platform. This project has no general rule language, inference network, visual rule editor or benchmark against those products.

The project reuses patterns from the ledger audit trail, evaluation harness, compliance replay, accessibility review and Daymark calendar. Relay contributes decimal measurement, Dispatch contributes explicit abstention and Proofsheet contributes evidence tied to inputs. The new work combines effective dates, retained terms and a measured rollout in Java.

## Verification and boundaries

Run `mvn -f backend/pom.xml verify` with a JDK 21, Maven and Docker. The integration tests start an isolated PostgreSQL container by default. See [test evidence](docs/verification.md) for the local test path and pending checks. Read the [threat model](docs/threat-model.md) before hosting. Do not enable arbitrary code, silent tie-breaking, automatic rollout, backdated changes or decisions without a trace.
