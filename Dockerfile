# ---- build ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
# The "demo" profile keeps the in-memory H2 database (build-time setting), so the image runs with no external services.
RUN mvn -B -q package -DskipTests -Dquarkus.profile=demo

# ---- run ----
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/quarkus-app/ ./
ENV QUARKUS_PROFILE=demo \
    JAVA_OPTS="-Xmx320m -XX:+UseSerialGC -XX:MaxMetaspaceSize=128m"
EXPOSE 8080
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar quarkus-run.jar"]
