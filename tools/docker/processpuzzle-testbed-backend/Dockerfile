# syntax=docker/dockerfile:1

# Pinned to Ubuntu 24.04 (noble): the bare 25-jre tag moved to a newer Ubuntu whose apt mirrors the CI runners cannot reach.
FROM eclipse-temurin:25-jre-noble

LABEL authors="Zsolt Zsuffa"

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY dist/apps/processpuzzle-testbed-backend/processpuzzle-testbed-backend.jar ./processpuzzle-testbed-backend.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/processpuzzle-testbed-backend.jar"]
