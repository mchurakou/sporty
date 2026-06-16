# syntax=docker/dockerfile:1

# ---- build stage: compile the tracker-service boot jar from the multi-module build ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN ./gradlew :tracker-service:bootJar -x test --no-daemon

# ---- runtime stage: slim JRE ----
FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
COPY --from=build /workspace/tracker-service/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
