# SUBMISSION: Problem 1 – High-Precision Bond Pricing Engine

- **Candidate Name:** Shoyuj Sharma
- **Institution & Roll Identifier:** VIT Bhopal University | 23BCE10955
- **GitHub Repository Link:** https://github.com/Shoyuj/yubi-challenge-bond-pricing
- **Target Commit Hash:** 2aaeebdfdc435e683a78fb3fc2e2ed839da5041d

## 1. Problem Definition

Deterministic, high-throughput bond pricing engine handling term-sheet conventions (day-counts, frequencies, stubs, EOM, business-day adjustments), cash-flow schedules, clean/dirty pricing, accrued interest, risk, and yield solving.

## 2. Solution Approach with Use Case

**User flow:** Submit terms and yield (or target price) via `make run` (CSV) or `POST /price`, `/price/batch`, `/yield`. The engine resolves cached schedules and returns prices, accrued interest, durations, convexity, DV01, and elasticity (400 on bad inputs; per-row batch errors).

**Decisions:**
- **Pure core, thin shell:** Spring-free immutable core wrapped by thin Spring Boot 3.2.5 API; statelessness guarantees thread safety.
- **Dual numeric paths:** `double` fast path and `BigDecimal` (DECIMAL128) reference tied by parity tests.
- **Street convention:** discounting uses unadjusted accrual periods; holiday payment shifts leave price unchanged.

## 3. User Interface Design

Single-page form at `/` offering Price-from-Yield and Yield-from-Price modes with validation and result cards.

## 4. System Architecture & Technical Approach

**Formulation** (settlement S, yield y, f periods/year):
- `P_dirty = Σ CF_i · (1 + y/f)^-(w + i)`, `w` = remaining current-period fraction; `P_clean = P_dirty − AI`.
- `D_mod = D_mac / (1 + y/f)`; DV01 `D_mod · P · 1e-4`; yield elasticity `−D_mod · y`; demand elasticity via log-log OLS.

**Components**
- **Day-counts:** 30/360 US (SIA Feb rule), 30E/360, ACT/360, ACT/365F, ACT/ACT ISDA, stub-aware ACT/ACT ICMA.
- **Schedules:** backward from maturity, EOM preserving, short first stubs; unadjusted accrual vs adjusted payment dates. IN/US calendars cover 2000–2060 and reject out-of-range dates. Bullet, zero-coupon, amortizing bonds.
- **Yield solver:** Newton-Raphson (`−P_dirty · D_mod`), bracket [-0.5, 5.0], bisection fallback, 1e-12 tolerance.
- **Hot path & cache:** primitive-array schedules, one `Math.pow` + reciprocal recurrence, bounded Caffeine W-TinyLFU (16,384 entries), O(1) precomputed calendar hashes.

## 5. Invariants, Concurrency & Edge Conditions

**Invariants (35 tests, 8 classes):** 500 golden bonds match street oracle ≤1e-9 (QuantLib ≤1e-7 where conventions coincide); jqwik verifies DECIMAL128 parity ≤1e-9, monotonicity, positive convexity, par when y = coupon on coupon dates, `dirty − accrued = clean`, round-trip ≤1e-10; deterministic across 100 runs on 1 and 16 threads.

**Edge cases:** Feb 29, month-ends, stubs, negative yields, 100y maturity, 50% coupon, coupon/holiday settlement, maturity settlement rejected, zero-coupon with coupon rejected, out-of-range dates, `tr-TR` locale, 10,000-item batch cap.

## 6. Empirical Benchmarks & Performance Metrics

**Environment:** Apple M1 (4P + 4E cores), OpenJDK 17.0.19, `-Xms512m -Xmx512m`; 2,000 distinct bonds (IN/US/weekends × 4 freqs × 6 day-counts × 2–30y); 1M valuations; JMH SampleTime.
- DECIMAL128 baseline: 4,478 bonds/s.
- `double`, uncached: 234,365 bonds/s (52×).
- `double`, cached (1 / 4 / 8 threads): 2,978,007 (665×) / 10,339,676 (2,309×) / 8,410,226 bonds/s (M1 4 P-cores).
- JMH latency: India p50 167 / p99 209 ns; weekends-only 208 / 542 ns; yield solver 1,000 / 1,208 ns.
- Cache overflow: 16k distinct 4,148 ns/call, 20k distinct 6,076 ns/call (1.46× gradual slope vs `clear()` cliff).
- QuantLib on 4,000 random bonds: accrued ~5e-13; ACT/ACT ICMA price 2e-14.

## 7. Trade-Off Analysis & Scalability Limits

**Trade-offs:** Dual numeric paths trade small duplication for ~665× throughput; street yield differs from QuantLib continuous yield up to 3.4% (ACT/360), 0.10% (ACT/365F), 0.05% (ISDA), 0.56% (30/360 US), matching ICMA exactly.

**10× scale (>16,384 active bonds):** cache misses trigger schedule regeneration (~917 ns/call, `LocalDate` allocation, GC). Remediation: off-heap epoch-day schedule slabs, heap-sized cache, instrument-ID sharding.

## 8. AI Assistance Audit Log

**Tools and roles:** Claude for build planning and an independent review of the finished code; Antigravity for scaffolding, test generation, and the QuantLib oracle script. QuantLib is an offline test oracle only.

**Decisions I made myself:** the problem and Java stack; the pure-core design; street-convention yield; the dual double/BigDecimal paths; and which review findings to fix.

**How I checked AI output:** nothing was accepted on trust. It had to pass 500 golden bonds, jqwik properties, double/BigDecimal parity, and a second review that re-priced 4,000 fresh random bonds against QuantLib.

**Flaws found and fixed:**
1. **Wrong ICMA reference period:** generated zero-coupon pricing passed (issue, maturity) as the reference period, inflating multi-year denominators (56.04896 vs 56.04493, golden row 37). I traced the mismatch to that argument and fixed it with [maturity − 1y, maturity].
2. **Cache cliff:** generated ConcurrentHashMap.clear() eviction caused a ~12× slowdown at 20k bonds, and every lookup re-hashed the holiday set. Benchmarking exposed it; I replaced it with Caffeine and precomputed hashes, accepting slower lookups near capacity.
3. **Weak test:** the generated golden test allowed 2% error on four conventions, so it proved little (lesson: check what a passing test compares). I tightened it to 1e-9 against a street-convention oracle.
