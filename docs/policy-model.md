# Policy and API guide

All examples are synthetic. The handbook in backend/seeds defines the two policies. The originating version and any ordered, dated migrations travel with the snapshot. A date outside the activated timeline requires review. Every monetary input inherits the single snapshot currency. Only USD is supported.

## Reader walkthrough

Open the console and select **New evaluation**. The JSON editor starts with the selected snapshot. Change the balance to "1500.00" and submit. The fee for the checking fixture should be zero. Use a label like CW-3000 and an invented actor name. Never submit personal data. A new evaluation is a stored event.

The following command works against the local service.

```sh
curl -s http://localhost:8080/decisions/evaluate \
  -H 'X-API-Key: demo-reader' -H 'Content-Type: application/json' \
  -d '{"actor":"Reader","input":{"label":"CW-3000","action":"Fee","type":"Checking","currency":"USD","balance":"812.40","opening":"v1","migrations":[],"asOf":"2026-06-15"}}'
```

Keep decimal values quoted. Invalid JSON and incompatible field types are transport errors. Missing policy inputs within a valid synthetic envelope yield a review decision. The label and actor are required envelope metadata. The context endpoint returns the stored policy timeline and pinned calendar. The decision export includes both. The OpenAPI schema is served at /openapi.json.

## Writer walkthrough

1. Use **Rule registry** and **New draft**. The proposed v3 covers 2028. Change a parameter and explain the reason. Submit with the private writer key from the local .env file. The form keeps the key only for this request.
2. Run the shadow study. Inspect the latest result in **Shadow reports**. Compare changes by segment, search the detailed list, and inspect the largest examples.
3. Submit the version for review and approve it under a different label. Provide a reason for each transition. The simulation uses labels, so separation is demonstrative.
4. Activate the approved version. An absent or stale report, overlapping dates or a change that would backdate a stored case blocks activation. Refresh the registry to use the latest report. To correct a draft, retire it and author a fresh ID.
5. To exercise rollback on the initial seed, run a shadow study on superseded v1 using 2027-01-01. Use the same date when reactivating it with a reason. The original effective dates and saved decisions remain intact.

The initial v1 is the declared baseline. The seed runs the v2 study while v2 is a draft, then reviews and activates it. The report remains available after activation. A new report compares a non-active candidate with the current active version. A correction request requires a writer key, the same synthetic account label, a supersedes ID and a reason.

## Study design

The fixed grid contains 50 repetitions of every combination of four account types and 25 tenure values. In each block of 100, all applicants meet age and verification criteria. Tenure 6 through 11 explains 6 × 4 × 50 lost eligibility decisions. The retention cohort alternates by block. Fee opening terms are paired with the incumbent schedule when simulating a world without the change. The other four families use the date in force. These independent scenario attributes do not model demographic correlations.

The report counts a change when the outcome or monetary result differs. A changed explanation alone does not count. The net amount is the arithmetic sum of differences on comparable fee and interest results. In this pair only fees change. Newly released counts include transaction limits and review holds. Comparing the golden inputs under forced versions is a separate diagnostic, distinct from the normal effective-date regression gate.

Calendar US-01 pins observed holidays from 2024 through 2028 for this invented service. Time means policy-local clock time with no conversion. Interest assumes a constant balance, including closed days. A snapshot carries one aggregated prior business window, not a transaction history. Input validation expects nonnegative USD values up to 1,000,000.00. The source of truth is the frozen snapshot. A caller cannot infer real financial terms from these rules.
