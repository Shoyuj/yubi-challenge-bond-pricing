MVN ?= $(shell command -v mvn >/dev/null 2>&1 && echo mvn || echo /tmp/apache-maven-3.9.9/bin/mvn)
JAVA ?= java

.PHONY: all build test run api bench clean docker-build docker-run

all: run

build:
	$(MVN) -B compile

test:
	$(MVN) -B test

run:
	$(MVN) -B test
	$(JAVA) -cp target/classes com.shoyuj.bond.pricing.SampleBatchRunner data/sample_bonds.csv

api:
	$(MVN) -B package -DskipTests
	$(JAVA) -jar target/bond-pricing-engine-1.0.0.jar

bench:
	$(MVN) -B -Pbench package -DskipTests
	$(JAVA) -Xms512m -Xmx512m -cp target/benchmarks.jar com.shoyuj.bond.bench.BatchThroughputHarness
	$(JAVA) -jar target/benchmarks.jar -rf text

docker-build:
	docker build -t bond-pricing-engine:1.0.0 .

docker-run: docker-build
	docker run --rm bond-pricing-engine:1.0.0

clean:
	$(MVN) -B clean
