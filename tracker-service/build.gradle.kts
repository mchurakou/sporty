plugins {
    java
    id("org.springframework.boot")
    id("io.spring.dependency-management")
}

// Spring Boot 4 manages Testcontainers 2.x, whose module layout differs sharply
// from 1.x (no junit-jupiter module, relocated containers). Pin the well-trodden
// 1.20.x line for the integration test by overriding the BOM version property.
extra["testcontainers.version"] = "1.20.6"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // Boot 4 split auto-configuration into per-technology modules: the bare
    // spring-kafka library no longer enables @KafkaListener / KafkaAdmin. The
    // starter pulls spring-boot-kafka (autoconfig) + spring-kafka (library).
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.0.3")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-webmvc-test")
    testImplementation("org.springframework.kafka:spring-kafka-test")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:kafka")
    testImplementation("org.wiremock:wiremock-standalone:3.10.0")
    testImplementation("org.awaitility:awaitility")
}
