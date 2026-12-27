# Local verification record

Release 1.0.0 · v1 and v2 · calendar US-01 · corpus gold-01 · population grid-01

## Executed

| Check | Result |
| --- | --- |
| Java 21 / Maven 3.9.11 | 175 passed, zero skipped. The local compiler used source and target 21 because the runtime omitted the Java release symbols. The project uses release 21 with a full JDK. |
| Golden gate | 155/155 exact decisions and 155/155 deciding-step sequences. The gate checks citation and ordered non-skip codes. Full trace text is compared on replay. |
| Additional domain tests | 5/5 covering coverage, source architecture, invalid policy, six stories and study totals |
| jqwik | 5/5 properties, 1,000 accepted trials each. Fee bounds, interest sign, larger limits, deterministic selection and effective ordering. |
| Spring and PostgreSQL | 10/10 tests against a fresh local PostgreSQL 16.4 cluster. Both Flyway migrations applied. Idempotent seed, restricted writes, immutable decisions, rollback date, approval, correction, exports and replay checked. |
| Forecast | All 2,069 changed records matched by account, family, outcomes, money delta and reason after v2 activation. The other 22,931 decisions did not change. |
| Browser | Playwright ran the live service in headless Chromium. Keyboard activation, trace text, comparison, replay, conflict search, impact, navigation, new evaluation and viewport checks passed. The offline copy also opened on five views. |
| Automated accessibility | axe-core 4.10.3 found zero violations across the five main views in the tested state. No document-level horizontal overflow at widths of 390 and 720 CSS pixels in the live console. |

[Full decision](decision.png) · [Impact by segment](shadow.png) · [Run data](evidence.json)

The baseline and candidate studies are scenario tests. Agreement with an invented policy is not evidence of regulatory compliance, fairness or suitability for real accounts. Reference values come from explicit boundary expectations and a separate Python Decimal worksheet. The engine does not generate expected values. The seeded invalid policies are isolated copies and cannot enter the active registry.

## Reproduce

1. With JDK 21, Maven and Docker, run `mvn -B -ntp -f backend/pom.xml verify`. With no TEST_DB configured, Testcontainers starts PostgreSQL. For the direct path, set TEST_DB to a JDBC URL for a fresh disposable PostgreSQL database with user postgres. Set DB_PASSWORD if needed. Never point tests at user data.
2. Run `python3 backend/seeds/fixtures.py` and check for differences in backend/golden and backend/seeds. Document the policy reason for any intentional difference. Run `python3 frontend/tests/check_source.py` and `node --check backend/app/src/main/resources/static/console.js`.
3. Start a freshly seeded service following the README. Install Playwright for Python and its Chromium browser. Install axe-core 4.10.3 with npm in the repository root. Run `python3 frontend/tests/demo.py`. This test creates one synthetic evaluation after checking the initial seed.
4. The console displays the latest completed metrics run. After creating decisions, use the writer-only **Run checks** action to refresh replay totals. Stored shadow timings vary between runs.

## Still pending

Docker Compose, the default Testcontainers launch and remote GitHub Actions were not run in the build workspace. A direct PostgreSQL instance provided the database tests instead. Manual VoiceOver, physical iPhone and browser zoom checks are pending. The service has no public URL, hosted cold-start measurement, personal sign-off, profile change or résumé update.
