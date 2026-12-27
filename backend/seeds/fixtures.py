"""Rebuild static fixtures with an independent Decimal worksheet and literal boundary answers."""

from pathlib import Path
from decimal import Decimal as D
from datetime import date, timedelta
import json

base = Path(__file__).resolve().parent


def write(name, x):
    (base / name).write_text(json.dumps(x, indent=2) + "\n")


types = ["Checking", "Savings", "Youth", "Business"]
for v in [1, 2]:
    rules = []

    def rule(kind, typ, ref, **params):
        rules.append(
            dict(
                kind=kind,
                type=typ,
                priority=100 - len(rules),
                citation="§" + ref,
                reviewBy="2028-12-31",
                params={k: str(x) for k, x in params.items()},
            )
        )

    rule(
        "TIER",
        "Checking",
        "1.1",
        low=500,
        high=1500,
        first=7 if v == 1 else 8,
        second="4.50" if v == 1 else "6.00",
        third=0,
    )
    rule("PERCENT", "Savings", "1.2", rate="0.005", floor=2, cap=12)
    rule("FLAT", "Youth", "1.3", fee=0)
    rule("FLAT", "Business", "1.4", fee=10)
    rule("DAILY", "All", "2.1", rate="0.0365")
    for i, t in enumerate(types):
        rule(
            "WINDOW",
            t,
            "3." + str(i + 1),
            base=[1000, 500, 100, 2000][i] * (2 if v == 1 else 3) // 2,
            months=3,
        )
    rule("PRODUCT", "All", "4.1", age=18, months=6 * v)
    rule("OPENING", "All", "4.2", age=18)
    rule("REVIEW", "All", "5.1", threshold=3000)
    write(
        f"v{v}.json",
        dict(
            id=f"v{v}",
            start="2024-01-01" if v == 1 else "2026-03-01",
            end="2026-02-28" if v == 1 else "2027-12-31",
            author="Rowan",
            reason=(
                "Initial terms"
                if v == 1
                else "Revise checking fees, raise limits and extend product tenure"
            ),
            rules=rules,
        ),
    )
holidays = []
for year in range(2024, 2029):
    for m, d in [(1, 1), (6, 19), (7, 4), (11, 11), (12, 25)]:
        day = date(year, m, d)
        holidays.append(day + timedelta(days={5: -1, 6: 1}.get(day.weekday(), 0)))
    for m, weekday, n in [
        (1, 0, 3),
        (2, 0, 3),
        (5, 0, -1),
        (9, 0, 1),
        (10, 0, 2),
        (11, 3, 4),
    ]:
        days = (
            [date(year, m, d) for d in range(1, 32) if d <= 30 or m == 5]
            if m not in [2]
            else [date(year, m, d) for d in range(1, 29)]
        )
        holidays.append(
            [d for d in days if d.weekday() == weekday][n - 1 if n > 0 else n]
        )
write(
    "calendar.json",
    dict(id="US-01", cutoff="17:00", holidays=sorted(map(str, holidays))),
)
cases = []


def add(action, title, outcome, ref, value=None, version="v2", fixture="normal", **kw):
    s = dict(
        label=f"CW-{1042+len(cases)}",
        action=action,
        asOf="2026-06-15",
        type="Checking",
        currency="USD",
        opening=version,
        migrations=[],
        balance="812.40",
        amount="100",
        daily="0",
        monthly="0",
        window="2026-06-12",
        time="12:00",
        months=12,
        age=24,
        verified=True,
        flagged=False,
        since="2026-06-01",
        product="Product",
    )
    s.update(kw)
    if version == "v1" and "asOf" not in kw and action != "Fee":
        s.update(asOf="2026-02-15")
    reason = {
        "Fee": "Apply the retained or current fee schedule to this balance.",
        "Interest": "Count actual days and round only at posting.",
        "Limit": "Apply inclusive caps to the processing window.",
        "Eligibility": "Check age, verification and applicable tenure.",
        "Hold": "Check the flag and inclusive amount threshold.",
    }
    steps = {
        "Fee": "select match calculate round",
        "Interest": "select match days calculate round",
        "Limit": "select match window compare",
        "Eligibility": "select match criteria",
        "Hold": "select match review",
    }[action]
    if outcome == "Needs review":
        steps = "select abstain"
    cases.append(
        dict(
            title=title,
            input=s,
            fixture=fixture,
            version=version,
            outcome=outcome,
            expected=None if value == None else format(D(value), ".2f"),
            rule="§" + ref if outcome != "Needs review" else "none",
            trigger=ref if outcome == "Needs review" else None,
            steps=steps,
            reason=title + ". " + reason[action],
        )
    )


def fee(t, b, x, title, **kw):
    add(
        "Fee",
        title,
        "Assessed",
        "1." + str(types.index(t) + 1),
        x,
        type=t,
        balance=str(b),
        **kw,
    )


fee("Checking", "812.40", "4.50", "Grandfathered monthly fee", version="v1")
for b, x, title in [
    (8400, 12, "Percentage fee capped"),
    (100, 2, "Minimum fee applied"),
    (2400, 12, "Exactly at the cap"),
]:
    fee("Savings", b, x, title)
add(
    "Interest",
    "Leap February",
    "Accrued",
    "2.1",
    "0.29",
    "v1",
    type="Savings",
    since="2024-02-01",
    asOf="2024-02-29",
    balance="100",
)
for day, out in [(12, "Held"), (13, "Held"), (15, "Within limit")]:
    add(
        "Limit",
        ["Friday at the limit", "Weekend carryover", "Monday reset"][
            [12, 13, 15].index(day)
        ],
        out,
        "3.4",
        type="Business",
        amount="1",
        daily="6000",
        monthly="6000",
        asOf="2026-06-" + str(day),
    )
add("Eligibility", "Tenure threshold changed", "Ineligible", "4.1", months=8)
for f in ["conflict", "gap"]:
    add(
        "Fee",
        "Conflicting clauses" if f == "conflict" else "No matching clause",
        "Needs review",
        f,
        fixture=f,
    )
for v, a, b in [("v1", 7, "4.50"), ("v2", 8, 6)]:
    for bal, x in [
        ("0", a),
        ("499.99", a),
        ("500", b),
        ("500.01", b),
        ("1499.99", b),
        ("1500", 0),
        ("1500.01", 0),
        ("1000000", 0),
    ]:
        fee(
            "Checking",
            bal,
            x,
            f"{v} tier at {bal}",
            version=v,
            asOf="2026-02-28" if v == "v1" else "2026-03-01",
        )
for bal, x in [
    ("399.99", 2),
    ("400", 2),
    ("400.01", 2),
    ("2399.99", 12),
    ("2400.01", 12),
    ("401", 2),
    ("403", "2.02"),
]:
    fee("Savings", bal, x, "Savings at " + bal)
fee("Youth", 10, 0, "Youth flat rate")
fee("Business", 10, 10, "Business flat rate")
for day in ["2026-02-28", "2026-03-01", "2026-03-02"]:
    fee(
        "Checking",
        700,
        "4.50" if day < "2026-03" else "6",
        "Migration on " + day,
        asOf=day,
        version="v1" if day < "2026-03" else "v2",
        opening="v1",
        migrations=[dict(on="2026-03-01", version="v2")],
    )
for k, x, why in [
    ("balance", None, "balance"),
    ("balance", "-1", "balance"),
    ("balance", "1000000.01", "balance"),
    ("type", "Unknown", "type"),
    ("currency", "EUR", "currency"),
    ("opening", None, "opening"),
]:
    add("Fee", "Check " + k + " " + str(x), "Needs review", why, **{k: x})
for start, end, n in [
    ("2024-02-01", "2024-02-29", 29),
    ("2025-02-01", "2025-02-28", 28),
    ("2026-07-01", "2026-07-31", 31),
    ("2026-06-01", "2026-06-30", 30),
    ("2026-02-28", "2026-03-01", 2),
    ("2026-12-25", "2026-12-25", 1),
]:
    for b in ["0", "123.45", "10000", "50", "1000000"]:
        add(
            "Interest",
            f"{n} days on {b}",
            "Accrued",
            "2.1",
            (D(b) * n / 10000).quantize(D(".01")),
            version="v1" if end < "2026-03" else "v2",
            since=start,
            asOf=end,
            balance=b,
            type="Savings",
        )
add("Interest", "Reversed interval", "Needs review", "since", since="2026-06-16")
for t, cap in zip(types, [1500, 750, 150, 3000]):
    for amt, d, m, held in [
        (cap, 0, 0, 0),
        (D(cap) + D(".01"), 0, 0, 1),
        (1, 2 * cap - 1, 2 * cap - 1, 0),
        ("1.01", 2 * cap - 1, 2 * cap - 1, 1),
        (1, 0, 8 * cap - 1, 0),
        ("1.01", 0, 8 * cap - 1, 1),
    ]:
        add(
            "Limit",
            f"{t} • {amt} after {d} / {m}",
            "Held" if held else "Within limit",
            "3." + str(types.index(t) + 1),
            type=t,
            amount=str(amt),
            daily=str(d),
            monthly=str(m),
            window="2026-06-15",
        )
for day, time, held in [
    ("2026-06-18", "16:59", 1),
    ("2026-06-18", "17:00", 0),
    ("2026-06-19", "12:00", 1),
    ("2026-06-20", "12:00", 1),
    ("2026-06-22", "12:00", 0),
]:
    add(
        "Limit",
        day + " at " + time,
        "Held" if held else "Within limit",
        "3.1",
        daily="3000",
        monthly="3000",
        asOf=day,
        time=time,
        window="2026-06-18",
    )
for v, n in [("v1", 6), ("v2", 12)]:
    for age, months, verified, ok in [
        (17, n, True, 0),
        (18, n, True, 1),
        (19, n, True, 1),
        (20, n - 1, True, 0),
        (20, n + 1, True, 1),
        (20, n, False, 0),
    ]:
        for product in ["Opening", "Product"]:
            hit = ok or (product == "Opening" and age >= 18 and verified)
            add(
                "Eligibility",
                f"{v} {product} • age {age}, tenure {months}, verified {verified}",
                "Eligible" if hit else "Ineligible",
                "4.2" if product == "Opening" else "4.1",
                version=v,
                age=age,
                months=months,
                verified=verified,
                product=product,
            )
add("Eligibility", "Missing tenure", "Needs review", "months", months=None)
for t in types:
    for a, flag, h in [
        ("0", False, 0),
        ("2999.99", False, 0),
        ("3000", False, 1),
        ("3000.01", False, 1),
        ("1", True, 1),
        ("1000000", True, 1),
    ]:
        add(
            "Hold",
            f"{t} • {a}, flagged {flag}",
            "Held" if h else "Clear",
            "5.1",
            type=t,
            amount=a,
            flagged=flag,
        )
add("Hold", "Missing flag", "Needs review", "flagged", flagged=None)
write("../golden/cases.json", cases)
print(len(cases))
