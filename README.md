# High-Precision Bond Pricing Engine

**Yubi Engineering Campus Challenge — Problem 1**
**Candidate:** Shoyuj Sharma
**Stack:** Java 17, Maven (pinned dependencies), Caffeine, JUnit 5, jqwik, JMH, Spring Boot 3.2.5 (thin API wrapper), Docker

## Architecture

The engine separates a **pure-Java, zero-Spring, immutable core library** from a thin Spring Boot REST/UI adapter:

```
+-------------------------------------------------------------------+
|  Thin HTTP/UI Layer (com.shoyuj.bond.api)                         |
|  POST /price | POST /price/batch | POST /yield | GET /health | /  |
+---------------------------------+---------------------------------+
                                  | delegates to stateless core
                                  v
+-------------------------------------------------------------------+
|  Core Valuation & Analytics (zero Spring / I/O dependencies)      |
|                                                                   |
|  daycount/     DayCount, Thirty360US (SIA EOM), Thirty360E,       |
|                Act360, Act365F, ActActISDA, ActActICMA            |
|  calendar/     HolidayCalendar (IN/US 2000-2060, coverage-checked)|
|                BusinessDayConvention (Following/ModFollowing/Prec)|
|  schedule/     ScheduleGenerator (backward, EOM, stubs, ZCB/Amort)|
|  pricing/      BondSpec, CompiledSchedule (primitive arrays),     |
|                PricingEngine (Caffeine W-TinyLFU + DECIMAL128),   |
|                YieldSolver (Newton-Raphson + bisection safeguard) |
|  elasticity/   ElasticityModel (yield elasticity + log-log OLS)   |
+-------------------------------------------------------------------+
```

> **Note on Conventions & QuantLib:**
> - `PricingEngine` implements **street-convention yield** (`(w + i) / f` discounting over unadjusted coupon periods; business-day adjustment shifts `paymentDate` without altering street yield price).
> - `tools/generate_golden.py` uses Python QuantLib **strictly as an offline test oracle** to generate `src/test/resources/golden_bonds.csv` (both QuantLib continuous-year-fraction prices and independent street-oracle prices). QuantLib is not part of the runtime solution or Maven build.

## One-Command Execution (`make run`)

```bash
make run
```

Builds, runs all `35` tests across `8` test classes, and evaluates `data/sample_bonds.csv` end-to-end via `SampleBatchRunner` (`double` vs `DECIMAL128` parity and YTM round-trips).

## Commands Reference

### Run Tests Only
```bash
mvn -B test
```

### Run Benchmarks
```bash
make bench
```

Measured on Apple M1 (4P + 4E, 8 logical cores), OpenJDK 17.0.19 (`-Xms512m -Xmx512m`, 2,000 distinct bonds across IN/US/Weekends calendars × 4 frequencies × 6 day-counts × 2y–30y tenors):

| Workload | Throughput / Latency | Speedup vs Baseline |
|---|---:|---:|
| Uncached `DECIMAL128` baseline (1 thread) | 4,478 bonds/sec | 1.0x |
| Fast `double` uncached schedule (1 thread) | 234,365 bonds/sec | 52.3x |
| Fast `double` Caffeine-cached (1 thread, 1M bonds) | 2,978,007 bonds/sec (335.80 ms) | 665.0x |
| Fast `double` Caffeine-cached (4 threads, 1M bonds) | 10,339,676 bonds/sec (96.71 ms) | 2,308.9x |
| Fast `double` Caffeine-cached (8 threads, 1M bonds) | 8,410,226 bonds/sec (118.90 ms) | 1,878.0x |
| JMH `fastPathCachedIndiaCalendar` (p50 / p99) | 167 ns / 209 ns | 353x (p50) |
| JMH `fastPathCachedWeekendsOnly` (p50 / p99) | 208 ns / 542 ns | 283x (p50) |
| JMH `yieldSolverCachedIndiaCalendar` (p50 / p99) | 1,000 ns / 1,208 ns | — |

### Run REST API & Web UI
```bash
make api
# Open http://localhost:8080/
```
- `GET /health`
- `POST /price`
- `POST /price/batch` (max `10,000` items; returns per-row `index`, `success`, `valuation`, `error`)
- `POST /yield`

### Docker One-Command Run
```bash
docker build -t bond-pricing-engine:1.0.0 .
docker run --rm bond-pricing-engine:1.0.0
docker run --rm -p 8080:8080 bond-pricing-engine:1.0.0 api
```
