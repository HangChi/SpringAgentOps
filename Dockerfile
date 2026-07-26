FROM maven:3.9.11-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY . .
RUN mvn --batch-mode --no-transfer-progress -pl backend -am -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S springagentops && adduser -S -G springagentops springagentops
WORKDIR /app
COPY --from=build /workspace/backend/target/spring-agentops-backend-*.jar app.jar
RUN mkdir -p /app/data/trace-content && chown -R springagentops:springagentops /app
USER springagentops
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
