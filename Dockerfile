# syntax=docker/dockerfile:1
# One Dockerfile for all services: docker build --build-arg MODULE=auth-service .

# Stage 1 builds every module once. Docker caches it, so five images need only one Maven build.
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -T 1C package -Dmaven.test.skip=true
# Split each JAR into layers. Libraries change rarely, so rebuilds and pulls stay small.
RUN for module in *-service api-gateway; do \
        cp "$module"/target/"$module"-*.jar app.jar \
        && java -Djarmode=tools -jar app.jar extract --layers --destination "/layers/$module" \
        || exit 1; \
    done

# Stage 2 has only a JRE and the application: no source code, no Maven, no JDK
FROM eclipse-temurin:21-jre-alpine
ARG MODULE
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
WORKDIR /app
COPY --from=build /layers/${MODULE}/dependencies/ ./
COPY --from=build /layers/${MODULE}/spring-boot-loader/ ./
COPY --from=build /layers/${MODULE}/snapshot-dependencies/ ./
COPY --from=build /layers/${MODULE}/application/ ./
# A numeric id, so Kubernetes can verify runAsNonRoot
USER 10001:10001
# The heap follows the container's memory limit. The rest is for metaspace, threads and buffers.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45 -XX:+UseSerialGC"
ENTRYPOINT ["java", "-jar", "app.jar"]
