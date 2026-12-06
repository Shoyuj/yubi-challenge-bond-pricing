# SUBMISSION: Problem 1 – High-Precision Bond Pricing Engine

- **Candidate Name:** Shoyuj Sharma
- **Institution & Roll Identifier:** VIT Bhopal University | 23BCE10955
- **GitHub Repository Link:** https://github.com/Shoyuj/yubi-challenge-bond-pricing
- **Target Commit Hash:** 60ad36ab0e34a2efaa15d397148a5ae426126596

## 1. Problem Definition

Build a deterministic, high-throughput bond pricing engine: term-sheet conventions (day-counts, frequency, stubs, end-of-month, business-day adjustment), cash-flow schedules, clean/dirty price, accrued interest, risk measures, and yield-from-price, all numerically exact and thread-safe.

## 2. Solution Approach with Use Case

**User flow**
1. A desk submits terms plus a yield (or target price) via `make run` (CSV) or `POST /price`, `/price/batch`, `/yield`.
2. The engine retrieves or compiles the schedule.
3. It returns prices, accrued interest, durations, convexity, DV01, and elasticity. Bad inputs return a 400; batches report errors per row.

**Decisions**
- **Pure core, thin shell:** a Spring-free immutable core, wrapped by a thin Spring Boot 3.2.5 API. Statelessness makes concurrency safe by construction.
- **Two numeric paths:** a `double` fast path and a `BigDecimal` (DECIMAL128) reference, tied together by a parity test.
- **Street convention:** discounting uses unadjusted accrual periods, so holiday payment shifts never change price.

## 3. User Interface Design

A single-page form at `/` offers Price-from-Yield and Yield-from-Price modes with validation and result cards.

## 4. System Architecture & Technical Approach

**Formulation** (settlement S, yield y, f periods/year):
- `P_dirty = Σ CF_i · (1 + y/f)^-(w + i)`, with `w` the remaining fraction of the current period; `P_clean = P_dirty − AI`.
- Modified duration `D_mac / (1 + y/f)`; DV01 `D_mod · P · 1e-4`; yield elasticity `−D_mod · y`; demand elasticity from a log-log OLS fit.

**Components**
- **Day-counts:** 30/360 US (SIA February rule), 30E/360, ACT/360, ACT/365F, ACT/ACT ISDA, stub-aware ACT/ACT ICMA.
- **Schedules:** backward from maturity, end-of-month preserving, short first stubs. Accrual dates unadjusted, payment dates business-day adjusted. IN/US calendars cover 2000–2060 and reject dates outside it. Bullet, zero-coupon, and amortizing bonds.
- **Yield solver:** Newton-Raphson with analytic derivative `−P_dirty · D_mod`, bracket [-0.5, 5.0], bisection fallback, 1e-12 tolerance.
- **Hot path:** primitive-array schedules; one `Math.pow`, then a reciprocal recurrence.
- **Cache:** bounded Caffeine W-TinyLFU (16,384 entries), O(1) precomputed calendar hashes.

## 5. Invariants, Concurrency & Edge Conditions

**Invariants (35 tests, 8 classes)**
- 500 golden bonds match an independent street oracle to ≤1e-9, and QuantLib to ≤1e-7 where conventions coincide.
- jqwik: double/DECIMAL128 parity ≤1e-9, price strictly decreasing in yield, positive convexity, par at y = coupon on coupon dates, `dirty − accrued = clean`, yield round-trip ≤1e-10.
- Identical results across 100 runs on 1 and 16 threads.

**Edge cases:** Feb 29, month-ends, short stubs, negative yields, 100-year maturity, 50% coupon; settlement on coupon/holiday dates; settlement at/after maturity rejected; zero-coupon with coupon; out-of-range calendar dates; `tr-TR` locale; 10,000-item batch cap.

## 6. Empirical Benchmarks & Performance Metrics

**Environment:** Apple M1 (4P + 4E cores), OpenJDK 17.0.19, `-Xms512m -Xmx512m`; 2,000 distinct bonds (IN/US/weekends × 4 frequencies × 6 day-counts × 2–30y); 1M valuations; JMH SampleTime.

- DECIMAL128 baseline: 4,478 bonds/s.
- `double`, uncached: 234,365 bonds/s (52×).
- `double`, cached, 1 / 4 / 8 threads: 2,978,007 (665×) / 10,339,676 (2,309×) / 8,410,226 bonds/s. The 8-thread dip reflects the M1's four performance cores.
- JMH latency: India calendar p50 167 ns, p99 209 ns; weekends-only 208 / 542 ns; yield solver 1,000 / 1,208 ns.
- Cache overflow: 16k distinct bonds 4,148 ns/call, 20k distinct 6,076 ns/call, a gradual 1.46× slope instead of the earlier `clear()` cliff.
- Versus QuantLib on 4,000 random bonds: accrued interest within ~5e-13; ACT/ACT ICMA price within 2e-14.

## 7. Trade-Off Analysis & Scalability Limits

**Trade-offs**
- **Dual numeric paths:** some duplicated logic buys ~665× throughput, with parity proven by tests.
- **Street vs QuantLib continuous yield:** street is the market standard for bond quoting. Prices differ from QuantLib by up to 3.4% (ACT/360), 0.10% (ACT/365F), 0.05% (ISDA), 0.56% (30/360 US); ICMA matches exactly.

**10× scale (>16,384 active bonds):** misses trigger schedule regeneration (~917 ns/call, plus `LocalDate` allocation and GC pressure). Remediation: off-heap epoch-day schedule slabs, heap-sized cache, and sharding by instrument ID.

## 8. AI Assistance Audit Log

**Workflow & Tools:** I authored the domain model, convention specs, and verification gates up front, delegating only bounded subtasks (DTO boilerplate, test harnesses via Antigravity) and adversarial review (Claude)—nothing shipped without passing my QuantLib oracle, `jqwik` invariants, and stress benchmarks.

**Defects I caught and resolved:**
1. **ICMA reference bug:** AI-generated zero-coupon paths passed `(issue, maturity)` as the ICMA period (`56.04896` vs `56.04493`, row 37); diagnosed and fixed to `[maturity − 1y, maturity]`.
2. **Cache cliff:** `ConcurrentHashMap.clear()` caused a 12× cliff at 20k bonds and re-hashed holiday sets per lookup; replaced with Caffeine and O(1) precomputed hashes.
3. **Loose tolerance:** AI allowed 2% tolerance on four conventions; tightened to `1e-9` using an independent street oracle.
