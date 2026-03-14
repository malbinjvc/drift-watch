# ---- Builder Stage ----
FROM clojure:temurin-21-lein AS builder

WORKDIR /app

COPY project.clj /app/
RUN lein deps

COPY src/ /app/src/

RUN lein uberjar

# ---- Runtime Stage ----
FROM eclipse-temurin:21-jre

RUN groupadd -r driftwatch && useradd -r -g driftwatch -m driftwatch

WORKDIR /app

COPY --from=builder /app/target/uberjar/drift-watch-0.1.0-standalone.jar /app/drift-watch.jar

RUN chown -R driftwatch:driftwatch /app

USER driftwatch

EXPOSE 8080

ENV PORT=8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD curl -f http://localhost:8080/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/drift-watch.jar"]
