# syntax=docker/dockerfile:1

# ---- build stage: compile the score-service boot jar from the multi-module build ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN ./gradlew :score-service:bootJar -x test --no-daemon

# ---- runtime stage: slim JRE ----
FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
COPY --from=build /workspace/score-service/build/libs/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
