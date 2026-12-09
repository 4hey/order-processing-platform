FROM eclipse-temurin:21-jdk-jammy AS jdk

# PostgreSQL 16 and JDK 21 are used only during image construction.
FROM postgres:16-bookworm AS builder
COPY --from=jdk /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk
ENV PATH="${JAVA_HOME}/bin:${PATH}"
WORKDIR /workspace
COPY . .
RUN sh docker/build.sh

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=builder /workspace/build/app.jar /app/app.jar
USER app:app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
