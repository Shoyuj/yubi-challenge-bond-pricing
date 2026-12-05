#!/usr/bin/env python3
"""
Offline QuantLib test oracle generator for the High-Precision Bond Pricing Engine.
Generates 500 varied fixed-rate and zero-coupon bonds across day-count conventions,
frequencies, maturities, stubs, month-ends, leap dates, and yield regimes.

QuantLib is used ONLY as an offline test oracle to produce src/test/resources/golden_bonds.csv
and is NOT a runtime dependency of the Java engine.
"""

import csv
import datetime as dt
import os
import random
import QuantLib as ql


DAY_COUNTS = {
    "30/360_US": lambda: ql.Thirty360(ql.Thirty360.USA),
    "30E/360": lambda: ql.Thirty360(ql.Thirty360.EurobondBasis),
    "ACT/360": lambda: ql.Actual360(),
    "ACT/365F": lambda: ql.Actual365Fixed(),
    "ACT/ACT_ISDA": lambda: ql.ActualActual(ql.ActualActual.ISDA),
    "ACT/ACT_ICMA": lambda: ql.ActualActual(ql.ActualActual.ISMA),
}

FREQUENCIES = {
    "ANNUAL": (ql.Annual, 1, 12),
    "SEMI_ANNUAL": (ql.Semiannual, 2, 6),
    "QUARTERLY": (ql.Quarterly, 4, 3),
    "MONTHLY": (ql.Monthly, 12, 1),
}


def to_ql(d: dt.date) -> ql.Date:
    return ql.Date(d.day, d.month, d.year)


def generate_cases(seed: int = 42, count: int = 500):
    rng = random.Random(seed)
    rows = []

    dc_names = list(DAY_COUNTS.keys())
    freq_names = list(FREQUENCIES.keys())

    # Deterministic edge-case anchors first (20 cases), then 480 randomized varied bonds
    anchors = [
        # (issue, mat, settle, face, coupon, yld, freq, dc)
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "30/360_US"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "30E/360"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "ACT/ACT_ICMA"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "ACT/365F"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "ACT/360"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2024, 4, 15), 100.0, 0.06, 0.07, "SEMI_ANNUAL", "ACT/ACT_ISDA"),
        # On coupon date, par bond
        (dt.date(2024, 1, 15), dt.date(2034, 1, 15), dt.date(2024, 7, 15), 100.0, 0.065, 0.065, "SEMI_ANNUAL", "ACT/ACT_ICMA"),
        (dt.date(2024, 1, 15), dt.date(2034, 1, 15), dt.date(2024, 7, 15), 100.0, 0.065, 0.065, "SEMI_ANNUAL", "30/360_US"),
        # Feb 29 maturity
        (dt.date(2024, 2, 29), dt.date(2028, 2, 29), dt.date(2024, 5, 15), 1000.0, 0.055, 0.048, "SEMI_ANNUAL", "ACT/ACT_ICMA"),
        (dt.date(2024, 2, 29), dt.date(2028, 2, 29), dt.date(2024, 5, 15), 1000.0, 0.055, 0.048, "SEMI_ANNUAL", "30E/360"),
        # Month-end 30/31
        (dt.date(2023, 3, 31), dt.date(2028, 3, 31), dt.date(2024, 6, 15), 100.0, 0.07, 0.055, "QUARTERLY", "30/360_US"),
        (dt.date(2023, 3, 31), dt.date(2028, 3, 31), dt.date(2024, 6, 15), 100.0, 0.07, 0.055, "QUARTERLY", "ACT/ACT_ICMA"),
        # Short first stub
        (dt.date(2024, 3, 15), dt.date(2029, 1, 15), dt.date(2024, 5, 1), 100.0, 0.08, 0.06, "SEMI_ANNUAL", "ACT/ACT_ICMA"),
        (dt.date(2024, 3, 15), dt.date(2029, 1, 15), dt.date(2024, 5, 1), 100.0, 0.08, 0.06, "SEMI_ANNUAL", "30/360_US"),
        # Negative yield
        (dt.date(2022, 6, 15), dt.date(2027, 6, 15), dt.date(2024, 3, 10), 100.0, 0.02, -0.015, "ANNUAL", "ACT/ACT_ICMA"),
        # High coupon
        (dt.date(2023, 1, 1), dt.date(2028, 1, 1), dt.date(2024, 4, 10), 100.0, 0.18, 0.12, "SEMI_ANNUAL", "30/360_US"),
        # Long maturity (50y)
        (dt.date(2024, 1, 15), dt.date(2074, 1, 15), dt.date(2024, 10, 15), 100.0, 0.05, 0.055, "SEMI_ANNUAL", "ACT/ACT_ICMA"),
        # Zero-coupon bond
        (dt.date(2024, 1, 15), dt.date(2034, 1, 15), dt.date(2024, 7, 15), 100.0, 0.0, 0.06, "ZERO_COUPON", "ACT/365F"),
        (dt.date(2024, 1, 15), dt.date(2029, 1, 15), dt.date(2025, 1, 15), 1000.0, 0.0, -0.01, "ZERO_COUPON", "ACT/ACT_ISDA"),
        (dt.date(2024, 2, 29), dt.date(2029, 2, 28), dt.date(2024, 9, 1), 100.0, 0.04, 0.05, "MONTHLY", "30E/360"),
    ]

    for idx, item in enumerate(anchors, start=1):
        rows.append(price_case(idx, *item))

    while len(rows) < count:
        idx = len(rows) + 1
        dc_name = rng.choice(dc_names)
        if rng.random() < 0.08:
            freq_name = "ZERO_COUPON"
        else:
            freq_name = rng.choice(freq_names)

        year_start = rng.randint(2018, 2025)
        month_start = rng.randint(1, 12)
        day_start = rng.choice([1, 10, 15, 20, 28, 30, 31])
        # clamp day to valid month length
        while True:
            try:
                issue = dt.date(year_start, month_start, day_start)
                break
            except ValueError:
                day_start -= 1

        tenor_years = rng.choice([1, 2, 3, 5, 7, 10, 15, 20, 30])
        mat_year = issue.year + tenor_years
        mat_month = issue.month if rng.random() < 0.85 else rng.randint(1, 12)
        mat_day = issue.day if rng.random() < 0.90 else rng.choice([1, 15, 28, 30, 31])
        while True:
            try:
                mat = dt.date(mat_year, mat_month, mat_day)
                break
            except ValueError:
                mat_day -= 1
        if mat <= issue:
            continue

        span_days = (mat - issue).days
        if span_days < 45:
            continue
        settle_offset = rng.randint(0, span_days - 15)
        settle = issue + dt.timedelta(days=settle_offset)

        face = rng.choice([100.0, 1000.0])
        coupon = 0.0 if freq_name == "ZERO_COUPON" else round(rng.uniform(0.01, 0.14), 4)
        yld = round(rng.uniform(-0.02, 0.16), 4)

        rows.append(price_case(idx, issue, mat, settle, face, coupon, yld, freq_name, dc_name))

    return rows


def price_case(idx, issue, mat, settle, face, coupon, yld, freq_name, dc_name):
    dc = DAY_COUNTS[dc_name]()
    ql_issue = to_ql(issue)
    ql_mat = to_ql(mat)
    ql_settle = to_ql(settle)
    ql.Settings.instance().evaluationDate = ql_settle

    if freq_name == "ZERO_COUPON":
        bond = ql.ZeroCouponBond(0, ql.NullCalendar(), face, ql_mat)
        comp_freq = ql.Annual
        clean = bond.cleanPrice(yld, dc, ql.Compounded, comp_freq, ql_settle)
        dirty = bond.dirtyPrice(yld, dc, ql.Compounded, comp_freq, ql_settle)
        accrued = 0.0
        mac_dur = ql.BondFunctions.duration(bond, yld, dc, ql.Compounded, comp_freq, ql.Duration.Macaulay, ql_settle)
        mod_dur = ql.BondFunctions.duration(bond, yld, dc, ql.Compounded, comp_freq, ql.Duration.Modified, ql_settle)
        conv = ql.BondFunctions.convexity(bond, yld, dc, ql.Compounded, comp_freq, ql_settle)
    else:
        ql_freq, _, _ = FREQUENCIES[freq_name]
        eom = (mat + dt.timedelta(days=1)).day == 1
        sched = ql.Schedule(
            ql_issue,
            ql_mat,
            ql.Period(ql_freq),
            ql.NullCalendar(),
            ql.Unadjusted,
            ql.Unadjusted,
            ql.DateGeneration.Backward,
            eom,
        )
        bond = ql.FixedRateBond(0, face, sched, [coupon], dc, ql.Unadjusted)
        clean = bond.cleanPrice(yld, dc, ql.Compounded, ql_freq, ql_settle)
        dirty = bond.dirtyPrice(yld, dc, ql.Compounded, ql_freq, ql_settle)
        accrued = bond.accruedAmount(ql_settle)
        mac_dur = ql.BondFunctions.duration(bond, yld, dc, ql.Compounded, ql_freq, ql.Duration.Macaulay, ql_settle)
        mod_dur = ql.BondFunctions.duration(bond, yld, dc, ql.Compounded, ql_freq, ql.Duration.Modified, ql_settle)
        conv = ql.BondFunctions.convexity(bond, yld, dc, ql.Compounded, ql_freq, ql_settle)

    scale = face / 100.0
    return [
        idx,
        issue.isoformat(),
        mat.isoformat(),
        settle.isoformat(),
        f"{face:.2f}",
        f"{coupon:.6f}",
        f"{yld:.6f}",
        freq_name,
        dc_name,
        f"{clean * scale:.10f}",
        f"{dirty * scale:.10f}",
        f"{accrued * scale:.10f}",
        f"{mac_dur:.10f}",
        f"{mod_dur:.10f}",
        f"{conv:.10f}",
    ]


def main():
    out_path = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "src",
        "test",
        "resources",
        "golden_bonds.csv",
    )
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    rows = generate_cases()
    with open(out_path, "w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow([
            "id", "issueDate", "maturityDate", "settlementDate",
            "faceValue", "couponRate", "yield", "frequency", "dayCount",
            "cleanPrice", "dirtyPrice", "accruedInterest",
            "macaulayDuration", "modifiedDuration", "convexity",
        ])
        writer.writerows(rows)
    print(f"Generated {len(rows)} golden bond records to {out_path}")


if __name__ == "__main__":
    main()
