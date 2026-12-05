# syntax=docker/dockerfile:1.7

FROM maven:3.9.9-eclipse-temurin-17-jammy AS builder
WORKDIR /workspace

# Cache pinned Maven dependencies first
COPY pom.xml ./
RUN mvn -B dependency:go-offline

# Copy source, tests, and sample data
COPY src ./src
COPY data ./data

# Build, run full unit + Golden + jqwik + API test suite, and package executable jar
RUN mvn -B test package

FROM eclipse-temurin:17.0.13_11-jre-jammy AS runtime
WORKDIR /app

COPY --from=builder /workspace/target/classes /app/classes
COPY --from=builder /workspace/target/lib /app/lib
COPY --from=builder /workspace/target/bond-pricing-engine-1.0.0.jar /app/app.jar
COPY --from=builder /workspace/data /app/data

EXPOSE 8080

# Default command executes the pure-Java sample evaluation; pass "api" to start the REST server
ENTRYPOINT ["sh", "-c", "if [ \"$1\" = \"api\" ]; then exec java -jar /app/app.jar; else exec java -cp \"/app/classes:/app/lib/*\" com.shoyuj.bond.pricing.SampleBatchRunner /app/data/sample_bonds.csv; fi", "--"]
