plugins {
    // Root is a pure aggregator: it must NOT apply `java` (that creates spurious
    // root-level :compileJava/:test tasks). Each module applies `java` itself in
    // the `subprojects {}` block below. Plugin versions are declared here once
    // (apply false) so subprojects can apply them without repeating the version.
    id("org.springframework.boot") version "4.0.7" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
}

allprojects {
    group = "com.mikalai"
    version = "1.0.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "checkstyle")

    // Java 25 (virtual threads, current LTS). The toolchain pins compilation +
    // test execution to a JDK 25, independent of the JDK running the Gradle daemon.
    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
    }

    // Checkstyle wired to Google style. Google style is
    // warning-severity, so this reports rather than fails the build.
    extensions.configure<org.gradle.api.plugins.quality.CheckstyleExtension> {
        toolVersion = "10.20.1"
        configFile = rootProject.file("config/checkstyle/google_checks.xml")
        isIgnoreFailures = true
        maxWarnings = Int.MAX_VALUE
    }

    // Gradle 9 no longer puts the JUnit Platform launcher on the test classpath
    // automatically; add it for every module (version managed by the Spring BOM).
    dependencies {
        add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        // Retain parameter names for Spring / Bean Validation binding.
        options.compilerArgs.add("-parameters")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // Testcontainers needs to reach Docker from the forked test JVM. On macOS
        // with Docker Desktop the daemon socket lives under the user's home and the
        // Gradle daemon's environment may not carry DOCKER_HOST, so point at it
        // explicitly when present (no-op elsewhere — Testcontainers' defaults apply).
        if (System.getenv("DOCKER_HOST") == null) {
            val desktopSocket = file("${System.getProperty("user.home")}/.docker/run/docker.sock")
            if (desktopSocket.exists()) {
                environment("DOCKER_HOST", "unix://${desktopSocket.absolutePath}")
                environment("TESTCONTAINERS_RYUK_DISABLED", "true")
            }
        }
        // Pin a Docker Engine API version the daemon accepts. Recent Docker
        // Engine (29.x: min API 1.40) rejects the old version Testcontainers'
        // bundled docker-java requests by default (→ HTTP 400). docker-java
        // reads the version from the `api.version` system property.
        if (System.getenv("DOCKER_API_VERSION") == null) {
            environment("DOCKER_API_VERSION", "1.44")
            systemProperty("api.version", "1.44")
        }
        testLogging {
            events("passed", "skipped", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
