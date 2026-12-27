# Scope and trust boundaries

This local demonstration uses only invented policies and synthetic snapshots. A policy author can describe numbers and conditions for closed templates. No request supplies an executable expression. Actor labels simulate separation of duties and are not verified human identities.

| Risk | Implemented control | Remaining limitation |
| --- | --- | --- |
| Reader changes policy | API filter requires a private writer key for authoring, transitions, shadow runs, corrections and corpus reruns | A shared key cannot prove who acted. Use authenticated roles and independent approval for a real service. |
| Silent policy mutation | Database rejects rewrites to version content. Changes need new IDs. Transition and audit paths serialize on a transaction lock. | A database administrator remains trusted. No external audit anchor is present. |
| Rewritten history | Append-only tables, input hashes, replay checks, ordered audit hashes and explicit corrections | Same-version replay requires keeping the matching engine artifact. Audit verification covers event contents and payload time, not the database-generated row metadata. |
| Unreviewed policy reaches a decision | Typed parameter checks, approval and a report fingerprint covering policy, baseline, activation history, date, engine, calendar and study labels | Policy quality remains a human responsibility. A report can be reviewed incorrectly. |
| Personal data in a demo | Synthetic ID pattern, narrow schema and strict JSON binding | Free-text reasons, labels and malformed values could still contain private data. Never enter it. |
| Resource exhaustion | Compose binds the console to loopback and does not expose PostgreSQL on a host port | Reader evaluations persist. Large requests, long decision lists and exports need quotas, pagination and retention controls before public access. |

## Hosting checklist

Keep the deployment private until reviewed. Serve the console and API from one origin. Configure DATABASE_URL as a PostgreSQL JDBC address, DB_USER, DB_PASSWORD and a newly generated WRITER_KEY. Never publish .env, local credentials or a test key. The browser sends demo-reader for regular requests. The writer must enter the private key for each administrative call.

Before public deployment, restrict writer routes to trusted operators, require TLS, isolate the demo database, bound payload sizes and request rates, and add a reset plan. Check the reader path from a signed-out browser. Record first-load and warm-load timing there. No hosted result is claimed here.
