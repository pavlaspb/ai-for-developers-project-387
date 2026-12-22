FROM eclipse-temurin:21.0.13.1_2-jdk-jammy@sha256:22f88be5b263ffcbe2e2d70eeea13478a6010736146194f0bfb7f68d91d5bbf1 AS generator
WORKDIR /build
COPY backend/.mvn backend/.mvn
COPY backend/mvnw backend/pom.xml backend/
RUN --mount=type=cache,target=/root/.m2 backend/mvnw -f backend -B -ntp dependency:copy@sdk-cli
COPY contract/openapi.yaml contract/
RUN java -jar frontend/node_modules/.cache/openapi-generator-cli.jar generate \
    -g typescript-fetch -i contract/openapi.yaml -o frontend/.generated/source

FROM node:24.24.0-bookworm-slim@sha256:57701ab7c5e907b8a28c043c4ae5dad66156fc2016bc05602f07d688cf2c0202 AS ui
WORKDIR /build/frontend
COPY frontend/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY --from=generator /build/frontend/.generated/source .generated/source
COPY frontend/ ./
RUN node_modules/.bin/tsc -p tsconfig.sdk.json && npm run build

FROM generator AS server
COPY backend/src/main backend/src/main
COPY --from=ui /build/frontend/dist backend/src/main/resources/static
RUN --mount=type=cache,target=/root/.m2 backend/mvnw -f backend -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21.0.13.1_2-jre-jammy@sha256:c49679030e6d840bd2ec87f6f0fe4bef44f788db4b80128c2b09f71563aa1a7f
COPY --from=server /build/backend/target/calendar-*.jar /app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
