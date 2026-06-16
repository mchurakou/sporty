# Live Sports Score Tracker

A Java/Spring Boot microservice that tracks **live** sports events. For each live
event it polls an external score API every 10 seconds and publishes the score to
**Kafka** — with retries, error handling, and structured logging. An aggregated
read-model is exposed over REST for verification.

This repo is a **multi-module Gradle** build with two apps:

| Module | What it is |
|---|---|
| **`tracker-service`** | The assignment service: status endpoint, per-event 10s scheduler, external polling, Kafka publishing, and the `GET /scores` read-model. |
| **`score-service`** | A small mock "external results" service the tracker polls. In-memory, single instance, scores advance randomly on each call — makes the demo self-contained. |

The full design rationale lives in [`docs/DESIGN.md`](docs/DESIGN.md).

---

## Architecture at a glance

```
POST /events/status
      │
      ▼
EventStatusController ─▶ EventStatusService ──produce──▶ event-status topic  (compacted, key=eventId)
                                                              │  group "score-tracker"  (sharded ownership)
                                                              ▼
                                  EventStatusConsumer ─▶ EventService ─▶ SchedulerService
                                                                              │ per-event 10s tick
                                                                              ▼
   score-service ◀──HTTP GET /score/{id}── ScoreApiClient ◀──fetch── ScorePollService
                                                                              │ publish Score (key=eventId)
                                                                              ▼
                                                                        score-updates topic
                                                                              │ group "score-view-<uuid>"  (unique → full view)
                                                                              ▼
GET /scores ◀─ ScoreViewController ◀─ ScoreViewStore ◀─ ScoreViewConsumer ◀───┘
```

Two Kafka consumer groups inside `tracker-service`:

- **`score-tracker`** — *shared* group on `event-status`. Kafka shards partitions
  across instances, so each instance owns (and schedules) a subset of events.
  Adding instances scales out; a crash triggers partition reassignment (failover).
- **`score-view-<uuid>`** — *unique per instance* group on `score-updates`, reading
  from earliest. Every instance therefore holds the **complete** score view, so
  `GET /scores` is consistent no matter which instance answers.

---

## Prerequisites

- **JDK 25** — the Gradle build pins a Java 25 toolchain (auto-detected from
  installed JDKs; the wrapper itself can run on any recent JDK).
- **Docker** — required to run `docker compose` and to run the Testcontainers
  integration test. Everything else (unit + slice tests) runs without Docker.

Built on **Spring Boot 4.0** (Spring Framework 7, Spring Kafka 4, Jakarta EE 11)
and **Java 25** (virtual threads).

No local Gradle install is needed — use the bundled `./gradlew` wrapper.

---

## Run everything with Docker Compose (recommended)

This brings up Kafka (KRaft, no Zookeeper), the mock `score-service`, **two**
`tracker-service` instances, and an **nginx** load balancer — a single,
self-contained environment.

```bash
docker compose up --build
```

Endpoints (all tracker traffic goes through nginx on **:8080**):

| URL | Purpose |
|---|---|
| `http://localhost:8080/events/status` | POST — mark an event live / not live |
| `http://localhost:8080/scores` | GET — aggregated latest score per event |
| `http://localhost:8080/swagger-ui.html` | Tracker Swagger UI |
| `http://localhost:8080/actuator/health` | Tracker health |
| `http://localhost:8081/score/{eventId}` | Mock external score API (direct) |
| `http://localhost:8081/swagger-ui.html` | score-service Swagger UI |

### Try it

```bash
# Mark event 1234 live → tracker starts polling every 10s and publishing to Kafka
curl -X POST http://localhost:8080/events/status \
  -H 'Content-Type: application/json' \
  -d '{"eventId":"1234","status":"LIVE"}'

# Wait ~10-20s, then read the aggregated score view (rebuilt from Kafka)
curl http://localhost:8080/scores

# Stop tracking
curl -X POST http://localhost:8080/events/status \
  -H 'Content-Type: application/json' \
  -d '{"eventId":"1234","status":"NOT_LIVE"}'
```

A ready-made Postman collection is at
[`docs/postman/sporty.postman_collection.json`](docs/postman/sporty.postman_collection.json)
(base URL `http://localhost:8080`).

To stop: `docker compose down`.

---

## Run locally without Docker (single instance)

You need a Kafka broker on `localhost:9092`. The quickest way is to start just the
broker from the compose file and run the apps from Gradle:

```bash
# 1. Start only Kafka
docker compose up -d kafka

# 2. Start the mock external API (terminal A)
./gradlew :score-service:bootRun

# 3. Start the tracker (terminal B)
./gradlew :tracker-service:bootRun
```

Now the tracker is on `http://localhost:8080` and score-service on `http://localhost:8081`.

Configuration is in each module's `application.yml` and is overridable via env vars
(Spring relaxed binding), e.g. `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SCORE_API_BASE_URL`.

---

## Tests

```bash
# Everything (unit + slice + integration)
./gradlew test

# A single module
./gradlew :tracker-service:test

# A single class
./gradlew :tracker-service:test --tests "com.mikalai.tracker.service.SchedulerServiceTest"
```

What's covered:

| Layer | Test | What it proves |
|---|---|---|
| Unit | `EventServiceTest` | Idempotent live/not-live transitions; partition release on rebalance |
| Unit | `SchedulerServiceTest` | Repeating 10s ticks; cancel stops ticks; a **failing tick never kills the schedule** |
| Unit | `EventStatusServiceImplTest` | `LIVE` produces a message; `NOT_LIVE` produces a tombstone |
| Unit | `ScorePollServiceImplTest` | Transform + publish (happy path); **publication under error** — fetch failure and publish failure are both swallowed, nothing leaks |
| Unit | `ScoreViewStoreTest` | Latest score wins; `updateCount` increments; events tracked independently |
| Unit | `MatchScoreServiceTest` (score-service) | Score strictly increases by one, stays `h:a` |
| Slice | `EventStatusControllerTest` | `202` on valid payloads + delegates to the service; `400` on bad input and malformed JSON |
| Slice | `ScoreControllerTest` (score-service) | Mock endpoint returns advancing score |
| Slice | `ScoreApiClientTest` | Maps the external response; **transient (5xx, 429) vs fail-fast (404) classification** (uses `MockRestServiceServer`) |
| Integration | `TrackerEndToEndIT` | **Real Kafka (Testcontainers)** + **WireMock**: POST live → tick → publish → read-model → event appears in `GET /scores` |

> The integration test needs Docker. It is annotated so it **skips automatically**
> when Docker is unavailable, leaving the rest of the suite green.

---

## Design decisions (summary)

Full detail in [`docs/DESIGN.md`](docs/DESIGN.md); the highlights:

- **Per-event `ScheduledFuture` (every 10s).** A small platform-thread scheduler
  handles only *timing*; each tick hands the blocking poll body to a
  **virtual-thread-per-task executor** (Java 25), so a slow external API can't
  starve the timer even with thousands of live events. The fixed-rate task body is
  fully guarded — **an uncaught exception in a tick would otherwise permanently
  cancel that event's schedule**, so the body only logs and waits for the next tick.
- **Kafka as the system of record.** `event-status` is a **compacted** topic
  (key = eventId; not-live = tombstone); the live-set is rebuilt by replaying it on
  partition assignment — no separate database. `score-updates` uses normal delete
  retention for the score stream.
- **Scale-out via Kafka partition ownership.** The shared `score-tracker` group
  shards `event-status` partitions across tracker instances (sharding + failover
  for free, no extra infra). The read-model uses a unique group per instance so
  every node sees all scores.
- **Resilience.** External HTTP calls have connect/read timeouts and retry with
  backoff via **Spring Framework's native resilience retry** (`@Retryable` /
  `@EnableResilientMethods`). Retries are spent only on **transient** failures —
  5xx, timeouts/I/O, and 408/429 — while other 4xx client errors (404/400/...)
  **fail fast**. The Kafka producer is **idempotent** with `acks=all` and
  config-only retries. Consumers wrap the Jackson deserializer in an
  `ErrorHandlingDeserializer` so a poison record can't stall the pipeline.
- **Validation & errors.** `POST /events/status` validates `{ eventId, status }`
  (Bean Validation); a `@RestControllerAdvice` maps bad input to `400`.
- **Observability.** Structured logs at state changes, each poll outcome, and all
  errors; Actuator health endpoints; Swagger UI on both apps.
- **Java 25 / Spring Boot 4.0**, multi-module Gradle, Checkstyle (Google style).

### Notable trade-offs

- `POST /events/status` returns **`202 Accepted`**: the write is produced to Kafka
  and scheduling happens sub-second after the ownership consumer materializes it
  (eventually consistent, read-your-writes is not guaranteed immediately).
- At a rebalance boundary a brief duplicate poll is possible; the idempotent
  producer and keyed messages keep this benign.

---

## AI-assisted development

This solution was built with substantial help from an AI coding assistant
(Anthropic Claude, via Claude Code), used as a pair programmer under human direction.

**What the AI generated**
- The initial design (`docs/DESIGN.md`) and the project scaffolding.
- The bulk of the Java sources, the Gradle build, the tests, `docker-compose.yml`,
  the Dockerfiles, `nginx/nginx.conf`, the Postman collection, and this README.
- Iterative refactors: extracting the service layer behind interfaces
  (`EventStatusService`, `EventService`, `SchedulerService`, `ScorePollService`),
  consolidating DTOs (`Event`, `Score`), and folding publishing into `ScorePollService`.

**How it was verified and improved (not taken on trust)**
- The build was run to green repeatedly: `./gradlew build` compiles, all unit/slice
  tests pass, and the Testcontainers integration test exercises the real end-to-end
  flow against an actual Kafka broker (verified by running it).
- AI suggestions were corrected during integration — e.g. the Spring Boot 4 module
  split (the bare `spring-kafka` dependency silently disabled `@KafkaListener` until
  switched to `spring-boot-starter-kafka`), the JUnit Platform launcher Gradle 9
  requires, and wiring Testcontainers to the Docker Desktop socket.
- The design was human-reviewed against the assignment and Kafka/Spring semantics —
  partition-ownership sharding, the compacted-topic replay via `seekToBeginning`, the
  silent-cancel guard on `scheduleAtFixedRate`, and virtual-thread poll execution —
  and several areas were simplified after review (DTO/layer consolidation above).

In short: the AI accelerated authoring; correctness was confirmed by running the
build and tests and by reviewing the generated code against the design.

---

## Documentation

- [**Design rationale**](docs/DESIGN.md) — full design: decisions, architecture,
  Kafka topics & retention, scheduling/correctness, resilience, and testing.
- [**Architecture diagram**](docs/architecture.md) — Mermaid data-flow diagram with
  endpoints, topics, and consumer groups.
