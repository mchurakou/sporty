# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Purpose

Sporty Group backend home assignment: a Java microservice that tracks live sports events, polls an external score API every 10 seconds per live event, transforms the response, and publishes score updates to Kafka. An aggregated read-model is exposed over REST for verification.

## Build & Test Commands

```bash
# Build everything (both modules)
./gradlew build

# Run all tests
./gradlew test

# Test a single module
./gradlew :tracker-service:test

# Run a single test class
./gradlew :tracker-service:test --tests "com.mikalai.tracker.service.SchedulerServiceTest"

# Run an app locally (needs Kafka on localhost:9092)
./gradlew :score-service:bootRun     # mock external API on :8081
./gradlew :tracker-service:bootRun    # tracker on :8080

# Full self-contained run (Kafka + score-service + 2× tracker + nginx)
docker compose up --build
```

## Architecture

**Stack:** Java 25, Spring Boot 4 (Framework 7), Spring Kafka 4, Spring Web, JUnit 5. Multi-module Gradle (`:tracker-service`, `:score-service`). Full rationale in `docs/DESIGN.md`; data-flow diagram in `docs/architecture.md`.

Two apps:
- **`tracker-service`** — the assignment service: status endpoint, Kafka-driven event ownership, per-event 10s scheduler, external polling, Kafka publishing, and the `GET /scores` read-model.
- **`score-service`** — a mock "external results" service the tracker polls. Single instance, in-memory, scores advance randomly on each call.

**Core flow:**
1. `POST /events/status` → `EventStatusController` (thin) validates `{ eventId, status }` and delegates to `EventStatusService`, which **produces** to the compacted `event-status` topic (key=eventId; `LIVE` = message, `NOT_LIVE` = tombstone). Returns `202 Accepted` (eventually consistent).
2. `EventStatusConsumer` (shared group `score-tracker`) consumes `event-status`. Kafka shards partitions across instances, so each instance owns a subset of events. On partition assignment it replays the compacted log (`ConsumerSeekAware`) to rebuild its owned live-set; on revocation it cancels the schedules it lost.
3. `EventService` tracks the owned live-set (`ConcurrentHashMap<eventId, partition>`) and drives `SchedulerService` (onLive → schedule, onNotLive → cancel).
4. `SchedulerService` keeps a per-event `ScheduledFuture` firing every 10s. The timer only handles timing; each tick hands the blocking poll body to a **virtual-thread-per-task executor**. The fixed-rate body is fully guarded so a failed tick can't permanently cancel the schedule.
5. `ScorePollService` → `ScoreApiClient.fetchScore(eventId)` (HTTP `GET /score/{eventId}` to `score-service`, with timeouts + Spring Framework native retry).
6. The fetched `Score` is published by `ScorePollService` itself via `KafkaTemplate` (idempotent producer, `acks=all`) to the `score-updates` topic.
7. `ScoreViewConsumer` (unique group `score-view-<uuid>`, reads from earliest) consumes `score-updates` into `ScoreViewStore`; every instance holds the **full** view, so `GET /scores` via `ScoreViewController` is consistent regardless of which instance answers.

**Two Kafka consumer groups in `tracker-service`:**
- `score-tracker` — *shared* group on `event-status`; Kafka shards ownership (sharding + failover, no double-poll).
- `score-view-<uuid>` — *unique per instance* group on `score-updates`; each instance reads all partitions → complete read-model.

**Key classes:**
- `EventStatusController` (thin), `ScoreViewController`, `GlobalExceptionHandler` (web)
- `EventStatusConsumer`, `ScoreViewConsumer` (consume)
- Service layer is interface-backed (`*Impl` implementations): `EventStatusService` (produce status to Kafka), `EventService` (owned live-set), `SchedulerService` (per-event 10s scheduling), `ScorePollService` (per-tick fetch + publish via `KafkaTemplate`)
- `ScoreApiClient` (client — external score API)
- `ScoreViewStore` (store)
- DTOs: `Event` (request + event-status value), `EventStatus`, `Score` (external API response + score-updates value), `EventScoreView`
- Config: `TopicConfig`, `KafkaProducerConfig`, `KafkaConsumerConfig`, `RestClientConfig`, `SchedulingConfig`
- score-service: `ScoreController`, `MatchScoreService`, `ScoreDto`

## Testing

- **Unit:** `EventServiceTest` (idempotent live/not-live, partition release on rebalance); `SchedulerServiceTest` (repeating ticks, cancel stops ticks, failing-tick survival); `MatchScoreServiceTest` (score strictly increases).
- **Slice:** `EventStatusControllerTest` / `ScoreControllerTest` (`@WebMvcTest` + MockMvc); `ScoreApiClientTest` (`MockRestServiceServer`).
- **Integration:** `TrackerEndToEndIT` — real Kafka via **Testcontainers** + **WireMock**; POST live → tick → publish → read-model → event appears in `GET /scores`. Skips automatically when Docker is unavailable.

## Configuration

Per-module `application.yml`, overridable via env vars (Spring relaxed binding):
```yaml
score:
  api:
    base-url: http://localhost:8081   # SCORE_API_BASE_URL
spring:
  kafka:
    bootstrap-servers: localhost:9092  # SPRING_KAFKA_BOOTSTRAP_SERVERS
kafka:
  topic:
    event-status: event-status
    score-updates: score-updates
    partitions: 4
```

`docker-compose.yml` brings up Kafka (KRaft, no Zookeeper) + score-service + 2× tracker-service + nginx (single entry point on :8080) for local development.
