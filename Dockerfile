# One image for the whole app: Spring Boot serves the API, the Ask event stream and the static Next.js export from
# port 8080, so the browser talks to a single origin.
#   stage 1 (Node)  exports the UI to static files
#   stage 2 (JDK)   packages the jar with those files inside
#   stage 3 (JRE)   runs the jar as a non-root user
# Plain Dockerfile syntax only (no BuildKit features), so Kaniko accepts it. The image is built on the EKS cluster
# (Kaniko Job); the development Mac has no Docker daemon.

FROM node:22-bookworm-slim AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# NEXT_OUTPUT=export writes the static site to out/. The empty API URL makes the page call the API on its own origin.
RUN NEXT_OUTPUT=export NEXT_PUBLIC_API_URL= NEXT_TELEMETRY_DISABLED=1 npm run build

FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY backend/ ./
# Spring Boot serves classpath:/static, so the UI export goes into the jar.
COPY --from=web /web/out/ ./src/main/resources/static/
# The shell glob keeps the version out of this file; cp fails if it matches no jar or more than one.
RUN chmod +x mvnw \
 && ./mvnw -B -ntp -DskipTests package \
 && cp target/analyse-sg-hdb-*.jar app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --gid 10001 app \
 && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin app \
 && mkdir -p /var/app \
 && chown 10001:10001 /var/app
WORKDIR /app
COPY --from=build /build/app.jar /app/app.jar
# APP_RUNTIME_DIR holds the DuckDB file and the download cache. DuckDB unpacks its native library into
# java.io.tmpdir, so /tmp must be writable and allow execution. Nothing else needs to be writable.
ENV APP_RUNTIME_DIR=/var/app \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.io.tmpdir=/tmp"
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
