FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -pl engine,gateway,reporting -am package

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --gid 10001 blockwave && useradd --no-create-home --uid 10001 --gid 10001 blockwave && mkdir -p /app /keys /trust /data /broker/data && chown -R blockwave:blockwave /app /keys /trust /data /broker
WORKDIR /app
USER 10001:10001

FROM runtime AS platform
COPY --from=build /src/engine/target/engine-2.0.0.jar /app/app.jar
COPY --from=build /src/engine/target/lib /app/lib
ENTRYPOINT ["java","-cp","/app/app.jar:/app/lib/*"]

FROM runtime AS gateway
COPY --from=build /src/gateway/target/gateway-2.0.0.jar /app/gateway.jar
ENTRYPOINT ["java","-jar","/app/gateway.jar"]

FROM runtime AS reporting
COPY --from=build /src/reporting/target/reporting-2.0.0.jar /app/reporting.jar
ENTRYPOINT ["java","-jar","/app/reporting.jar"]
