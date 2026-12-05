# High-Precision Bond Pricing Engine

**Yubi Engineering Campus Challenge — Problem 1**
**Candidate:** Shoyuj Sharma
**Stack:** Java 17, Maven (pinned dependencies), JUnit 5, jqwik, JMH, Spring Boot 3.2.5 (thin API wrapper), Docker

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
|  calendar/     HolidayCalendar, BusinessDayConvention (IN / US)   |
|  schedule/     ScheduleGenerator (backward, EOM, stubs, ZCB/Amort)|
|  pricing/      BondSpec, CompiledSchedule (primitive arrays),     |
|                PricingEngine (double fast path + DECIMAL128 ref), |
|                YieldSolver (Newton-Raphson + bisection safeguard) |
|  elasticity/   ElasticityModel (yield elasticity + log-log OLS)   |
+-------------------------------------------------------------------+
```

> **Note on QuantLib:** `tools/generate_golden.py` uses Python QuantLib **strictly as an offline test oracle** to produce `src/test/resources/golden_bonds.csv` (500 varied bonds). QuantLib is not part of the runtime solution or Maven build.

## Quickstart Commands

### 1. One-Command Build, Test, and Sample Evaluation (`make run`)

```bash
make run
```

Runs the full test suite (`mvn -B test`) and evaluates `data/sample_bonds.csv` end-to-end via `SampleBatchRunner`, verifying `double` vs `BigDecimal` (`DECIMAL128`) parity and YTM round-trip accuracy.

### 2. Run Tests Only

```bash
mvn -B test
```

Includes:
- Day-count corner-case tests (leap years, Feb 28/29 end-of-Feb rule, month-ends, year boundaries)
- Business-day calendar (IN / US) and backward schedule generation tests (EOM preservation, short stubs, ZCB, amortizing)
- Dual-path numerical parity (`double` vs `MathContext.DECIMAL128` within `1e-9`)
- 500-bond QuantLib golden oracle test (`GoldenOracleTest`)
- Property-based invariants via `jqwik` (`BondProperties`)
- Edge cases (Feb 29, settlement on holiday/coupon/maturity, negative yield, 100-year maturity, 50% coupon) and 100x 16-thread determinism tests
- Spring Boot MockMvc endpoint tests and pure-core architecture boundary enforcement

### 3. Run Benchmarks

```bash
make bench
```

Builds `target/benchmarks.jar` (`-Pbench`) and runs:
1. `BatchThroughputHarness`: 1,000,000 bond valuations across 1, 4, and 8 threads vs uncached `DECIMAL128` baseline.
2. `PricingJmhBenchmark`: JMH `SampleTime` single-bond latency (`p50` / `p99`).

Measured on Apple M1 (8 logical cores), OpenJDK 17.0.19 (`-Xms512m -Xmx512m`):

| Workload | Throughput / Latency | Speedup vs Baseline |
|---|---:|---:|
| Uncached `DECIMAL128` baseline (1 thread) | 4,759 bonds/sec | 1.0x |
| Fast `double` uncached schedule (1 thread) | 335,208 bonds/sec | 70.4x |
| Fast `double` cached (1 thread, 1M bonds) | 2,953,206 bonds/sec (338.62 ms) | 620.6x |
| Fast `double` cached (4 threads, 1M bonds) | 11,143,034 bonds/sec (89.74 ms) | 2,341.6x |
| Fast `double` cached (8 threads, 1M bonds) | 13,045,173 bonds/sec (76.66 ms) | 2,741.4x |
| JMH `fastPathCached` (10Y Semi-Annual ICMA) | p50: 208 ns, p99: 250 ns | 360x (p50) |
| JMH `yieldSolverCached` (Newton + bisection) | p50: 1,458 ns, p99: 1,624 ns | — |

### 4. Run REST API & Web UI

```bash
make api
# Open http://localhost:8080/
```

Endpoints:
- `GET /health`
- `POST /price`
- `POST /price/batch` (parallelized across immutable `BondSpec` records)
- `POST /yield`

### 5. Docker One-Command Run

```bash
docker build -t bond-pricing-engine:1.0.0 .
docker run --rm bond-pricing-engine:1.0.0          # runs sample evaluation
docker run --rm -p 8080:8080 bond-pricing-engine:1.0.0 api  # starts HTTP API + UI
```
