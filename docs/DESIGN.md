# Design — Live Sports Score Tracker

> Status: **design locked**. Single unified build, multi-module repo (no phases). Ready to implement.

## 1. Context

Two Java apps in one repo:
- **`tracker-service`** — tracks "live" sports events; for each live event polls an external REST
  API every 10s, transforms the response, publishes to Kafka, and exposes a read-model over REST.
- **`score-service`** — a small mock "external results" service the tracker polls (single instance,
  in-memory, randomly advancing scores). Makes the demo self-contained.

## 2. Decisions (locked)

| Decision | Choice | Rationale |
|---|---|---|
| Language / runtime | **Java 25, Spring Boot 4.x** (Framework 7, Spring Kafka 4) | Spec requires "Java-based"; current LTS + latest Boot |
| Repo layout | **Multi-module Gradle** (`:tracker-service`, `:score-service`) | Two apps, one build, one deliverable |
| Broker | **Kafka** (Spring Kafka) | First-class Spring support, Testcontainers for IT, KRaft single-container |
| Scheduling | **Per-event `ScheduledFuture`** | Matches spec literally; independent 10s phases |
| Scale-out / ownership | **Kafka-partition ownership** (shared group `score-tracker`) | Sharding + failover via consumer-group protocol; zero new infra |
| Read model | **Kafka consumer, unique group per instance** | Every instance reads ALL partitions → **complete** score view on each node |
| State store | **Compacted `event-status` topic** (no separate DB) | Kafka is the system of record; replay to rebuild state |
| External API (runtime) | **`score-service` mock app** | Realistic evolving source; in tests use MockRestServiceServer/WireMock |
| HTTP client | `RestClient` (sync) | Modern, simple timeouts |
| Resilience | Spring Framework native retry + Kafka idempotent producer | Built into Framework 7 (`@Retryable`); producer retries are config-only |
| API docs | **springdoc-openapi** (Swagger UI) | Interactive API page; doubles as a manual-test/verification surface |
| Concurrency (I/O) | **Virtual threads** (Java 25) | Blocking external-API / Kafka I/O on virtual threads; cheap per-event poll tasks |
| Code style | **Checkstyle** (Google style) | Enforced, consistent formatting at build time |
| IT tests | **Testcontainers** (real Kafka) | High-fidelity integration tests against a real broker |
| Config format | **YAML** (`application.yml`) | Readable, hierarchical configuration |
| API verification | **Postman collection** + Swagger UI | Ready-made requests for manual verification |
| Load balancer | **Nginx** (reverse proxy) | Single entry point (:8080) round-robins across tracker instances |

## 3. Requirements

- `POST /events/status` `{ eventId, status }` → validate → update event state (live ↔ not live).
- For each live event, schedule a job firing **every 10s** that calls an external REST API
  returning `{ "eventId": "1234", "currentScore": "0:0" }`.
- Transform → publish to a Kafka topic, with **retry for transient failures**.
- Error handling + logging (external calls, publishing, state changes).
- Unit/integration tests: status updates, scheduled calls, message publication (happy + error).
- Deliverable: runnable, public GitHub repo, README (setup/run, tests, design decisions, AI-usage disclosure).

### 3.1 Requirements traceability

| Requirement | Status |
|---|---|
| Java microservice (Spring Boot) | ✅ |
| `POST /events/status` `{eventId,status}`, validate | ✅ |
| Update in-memory state | ✅ (eventually consistent) |
| Schedule job per live event, every 10s | ✅ |
| Call external REST API (configurable) | ✅ |
| API mocked / separate service | ✅ |
| Build message from response | ✅ |
| Publish to Kafka topic | ✅ |
| Retry for transient failures | ✅ |
| Log success/failure | ✅ |
| Error handling (external calls + publish) | ✅ |
| Log key events/errors/state changes | ✅ |
| Tests: status / scheduled calls / publication (normal+error) | ✅ |
| Executable solution | ✅ |
| README (setup/run, tests, design) | ⬜ build step |
| Public GitHub repo | ⬜ delivery step |

**Resolved**
- **Input formats:** `eventId: String`, `status: enum {LIVE, NOT_LIVE}`. Locked.

## 4. Architecture

> Interactive diagram: [`docs/architecture.md`](architecture.md)

```mermaid
flowchart TB
    Client(["Client / Postman"])

    subgraph Nginx ["nginx  :8080  (load balancer)"]
        LB{{round-robin}}
    end

    subgraph KafkaBroker ["Kafka  (KRaft, single broker)"]
        ES[("event-status\npolicy: compact\nkey = eventId")]
        SU[("score-updates\npolicy: delete\nkey = eventId")]
    end

    subgraph ScoreSvc ["score-service  :8081  (mock external API)"]
        ScCtrl["ScoreController\nGET /score/{eventId}"]
        MMS["MatchScoreService\nConcurrentHashMap\nrandom increment per call"]
        ScCtrl --> MMS
    end

    subgraph Tracker ["tracker-service  ×2  (tracker-1, tracker-2)"]

        subgraph WritePath ["Write path"]
            ESCtrl["EventStatusController\nPOST /events/status  →  202 Accepted"]
        end

        subgraph PollPath ["Schedule / poll path  (per-instance partition subset)"]
            ESCons["EventStatusConsumer\ngroup: score-tracker  (shared · sharded)\nConsumerSeekAware\nseekToBeginning on assign"]
            EvSvc["EventService\nowned live-set\nConcurrentHashMap"]
            SchedSvc["SchedulerService\nScheduledFuture per event\nscheduleAtFixedRate(10 s)"]
            PollTask["ScorePollService\nvirtual-thread executor\nguarded try/catch\nKafkaTemplate (acks=all · idempotent)"]
            ApiClient["ScoreApiClient\nRestClient\n@Retryable(maxRetries=2, backoff)"]
        end

        subgraph ReadPath ["Read / view path  (full view on every instance)"]
            ViewCons["ScoreViewConsumer\ngroup: score-view-{uuid}  (unique per instance)\nauto-offset-reset = earliest"]
            ViewStore["ScoreViewStore\nConcurrentHashMap"]
            ViewCtrl["ScoreViewController\nGET /scores"]
        end

        ESCtrl -->|"produce  key=eventId\nLIVE msg · tombstone on NOT_LIVE"| ES
        ES -->|"replay compacted log on assign\ncancel futures on revoke"| ESCons
        ESCons --> EvSvc
        EvSvc -->|"onLive → schedule\nonNotLive → cancel"| SchedSvc
        SchedSvc -->|"every 10 s per owned event"| PollTask
        PollTask -->|"fetchScore(eventId)"| ApiClient
        ApiClient -->|"HTTP GET /score/{eventId}"| ScCtrl
        PollTask -->|"publish Score  key=eventId"| SU
        SU -->|"all partitions · from earliest"| ViewCons
        ViewCons --> ViewStore
        ViewStore --> ViewCtrl
    end

    Client -->|"POST /events/status\nGET /scores"| LB
    LB -->|"POST /events/status"| ESCtrl
    LB -->|"GET /scores"| ViewCtrl
```

Two distinct consumer groups in `tracker-service`:
- **`score-tracker`** — *shared* group on `event-status`; Kafka shards ownership (no double-poll, auto failover).
- **`score-view-{uuid}`** — *unique per instance* group on `score-updates`; each instance holds the **full** view.

## 5. Components

### tracker-service

**Write / poll path**
- `EventStatusController` — REST, validates `{ eventId, status }`, **produces** to `event-status`.
- `Event` — DTO + Bean Validation (`@NotBlank` eventId, status enum); also the `event-status` Kafka value.
- `EventStatusConsumer` — `@KafkaListener` on `event-status` (group `score-tracker`) +
  `ConsumerRebalanceListener` (revoke → cancel owned; assign → replay partition + schedule).
- `EventService` — owned live-set + lifecycle hooks (onLive → schedule, onNotLive → cancel).
- `SchedulerService` — per-event `ScheduledFuture` map; thread-safe schedule/cancel.
- `ScorePollService` — Runnable per event: fetch → publish to `score-updates` via `KafkaTemplate`
  (idempotent producer, async success/failure callbacks), **guarded**.
- `ScoreApiClient` — `RestClient` wrapper → `GET {base}/score/{eventId}`, timeouts, Spring Retry.

**Read / view path**
- `ScoreViewConsumer` — `@KafkaListener(topics="score-updates", groupId="${score.view.group-id}")`,
  group id **unique per instance** (`score-view-${random.uuid}`), `auto-offset-reset=earliest`.
- `ScoreViewStore` — `ConcurrentHashMap<eventId, EventScoreView>`.
- `ScoreViewController` — read API.

**Shared:** `Score` / `EventScoreView` DTOs; `GlobalExceptionHandler`;
config (`TopicConfig`, `KafkaProducerConfig`, `KafkaConsumerConfig`, `RestClientConfig`, `SchedulingConfig`).

### score-service (mock external results app)
- Separate Spring Boot app, **single instance**, **in-memory** state, no Kafka, no scheduling.
- Endpoint: `GET /score/{eventId}` → `{ "eventId": "1234", "currentScore": "2:1" }` (external-API contract).
- State: `ConcurrentHashMap<String, int[]{home,away}>`, lazily initialized to `0:0`.
- Behavior: on **each call**, randomly pick a side and **increment by 1** (`ThreadLocalRandom`),
  store, and return the new score → score strictly advances over time, simulating a live match.
  (Exact distribution configurable; default 50/50 home/away.)
- Components: `ScoreController`, `MatchScoreService` (the in-memory random-advance logic), `ScoreDto`.

## 6. REST API surface

**tracker-service**

| Method | Path | Purpose |
|---|---|---|
| POST | `/events/status` | Mark an event live / not live (produces to `event-status`) |
| GET | `/scores` | Aggregated view: latest score for every event (full read-model) |
| GET | `/actuator/health` | Liveness/readiness |
| GET | `/swagger-ui.html` | Interactive Swagger UI (OpenAPI) |
| GET | `/v3/api-docs` | OpenAPI JSON spec |

**score-service**

| Method | Path | Purpose |
|---|---|---|
| GET | `/score/{eventId}` | Current score; advances randomly on each call |
| GET | `/swagger-ui.html` | Interactive Swagger UI (OpenAPI) |

## 7. Data / message schema

- `Score` (external API response + `score-updates` Kafka value): `{ eventId: String, currentScore: String }`.
- `EventScoreView` (read-model): `{ eventId, currentScore, lastUpdated, updateCount }`.
- Kafka **key = eventId** on both topics → per-event ordering and partition affinity.

## 8. Scheduling & correctness

- `ScheduledExecutorService.scheduleAtFixedRate(task, 0, 10s)` per owned event; handle in a map.
- **Silent-cancel gotcha:** an *uncaught* exception in a `scheduleAtFixedRate` tick permanently
  cancels that event's schedule. The task body MUST be wrapped in try/catch so a failed
  fetch/publish only logs and waits for the next tick. (Single most important detail.)
- **Idempotency / races:** use `compute` / `computeIfAbsent` on the futures map so repeated
  "live" never double-schedules and a "not live" racing a "live" can't leak a future.
- **Virtual threads (Java 21):** the scheduler only handles timing; each tick submits the blocking
  poll body (HTTP fetch + Kafka publish) to a **virtual-thread-per-task executor**, so a slow
  external API can't starve a small platform-thread pool even with thousands of live events.
- HTTP connect/read timeouts still bound each call.

## 9. Scale-out — Kafka-partition ownership

- POST **produces** status to `event-status` (compacted, key=eventId). The `score-tracker`
  consumer group shards partitions across instances → each instance **owns** a subset and
  schedules per-event futures only for owned partitions.
- **State materialization:** on partition assignment, replay the compacted partition to rebuild
  the owned live-set, then schedule the live ones. The changelog *is* the shared state.
- **Failover:** `onPartitionsRevoked` → cancel owned futures; `onPartitionsAssigned` → replay +
  schedule. Use the **cooperative-sticky** assignor so only moved partitions pause.
- **Scaling:** parallelism capped by partition count → **over-provision** (e.g. 64 prod / 12 local)
  and scale by adding instances. Grow only via topic migration, never live-repartition a compacted changelog.
- **Handoff:** rare duplicate at a rebalance boundary → idempotent producer + downstream dedup, or accept.
- **Read-your-writes:** POST is eventually consistent (scheduling happens sub-second after consume).

## 10. Kafka topics & retention (per-topic, opposite policies)

| Topic | Role | `cleanup.policy` | Key settings (prod) |
|---|---|---|---|
| `event-status` | live/not-live **state** | **`compact`** | RF=3, `min.insync.replicas=2`, tombstone (null) on not_live, `delete.retention.ms=24h`, modest `segment.ms` |
| `score-updates` | score **stream** | **`delete`** (default) | `retention.ms`=1–7d, `retention.bytes` cap, RF=3, key=eventId |

- **Do NOT** leave `event-status` on default `delete` (a stable live event ages out → forgotten on restart).
- **Do NOT** `compact` `score-updates` (would discard score history).
- **Local dev (single broker):** RF=1, `min.insync.replicas=1`.

## 11. Storage & durability

- **Live-set:** durable in compacted `event-status` — **no separate database**; replay to rebuild.
- **Scores:** durable in `score-updates`.
- **Read-model view:** in-memory per instance, rebuilt from `score-updates` on startup.
- **score-service state:** in-memory, ephemeral by design (it's a mock).

## 12. Error handling & resilience

- HTTP: connect/read timeouts; Spring Framework native retry (2 attempts, exp. backoff) on
  **transient** failures only — 5xx, timeouts/I/O, and 408/429 (the latter re-mapped to a
  `TransientScoreApiException`); other 4xx (404/400/...) **fail fast** (no retry). Persistent
  failure → log + skip this tick (next tick retries in 10s).
- Kafka producer: `acks=all`, `enable.idempotence=true`, `retries` + backoff; async callback logs.
- Consumers: error handler with retry/backoff; bad records → log (optionally DLT).
- Logging: structured, at state changes, each poll outcome, and all errors.

## 13. Deployment

- **docker-compose** services:
  - `kafka` (KRaft, no Zookeeper)
  - `score-service` (:8081) — mock external API
  - `tracker-1`, `tracker-2` — two `tracker-service` instances (internal :8080), sharing consumer
    group `score-tracker` → partition-ownership sharding + failover across instances.
  - `nginx` (:8080) — reverse proxy / load balancer; **single entry point** that round-robins
    requests across both tracker instances.
- Clients/Postman target **`http://localhost:8080`** (nginx) only — no need to know individual
  instance ports. Both writes (`POST /events/status`) and reads (`GET /scores`) may hit either
  instance: writes just produce to Kafka, and every instance holds the **full** read-model view
  (unique consumer group), so `GET /scores` is consistent regardless of which instance serves it.
- Both trackers use `score.api.base-url=http://score-service:8081`.
- `event-status` is created with several partitions (e.g. 12) so the two instances each own a share.
- `docker compose up` = full self-contained run.
- Multi-stage Dockerfile per app (Gradle build → slim JRE/distroless).
- Spring Actuator `/health` for liveness/readiness (nginx health-checks upstreams).

## 14. Configuration (tracker-service, `application.yml`)

```yaml
spring:
  threads:
    virtual:
      enabled: true                 # virtual threads for web + blocking I/O
  kafka:
    bootstrap-servers: localhost:9092

score:
  api:
    base-url: http://localhost:8081 # http://score-service:8081 in compose
  poll:
    interval: 10s
  tracker:
    group-id: score-tracker         # ownership consumer (shared, sharded)
  view:
    group-id: score-view-${random.uuid}  # read-model (unique per instance → full view)
    auto-offset-reset: earliest

kafka:
  topic:
    event-status: event-status
    score-updates: score-updates
```

> Unique ephemeral view groups leave empty group metadata on restart; Kafka expires them via
> `offsets.retention.minutes`. Harmless.

## 15. Testing

- **Unit:** `EventService` transitions (idempotent live/not-live); `SchedulerService` schedule/cancel
  (mocked scheduler); `score-service` `MatchScoreService` (score strictly increases, `h:a` format).
- **Slice:** `@WebMvcTest` + MockMvc (400 on bad payload, 2xx happy); `ScoreApiClient` via
  **MockRestServiceServer** (happy / timeout / 5xx-retry) — deterministic, not the random app.
- **Integration (end-to-end):** **Testcontainers** (real Kafka broker) + **WireMock** (deterministic
  external API) — POST live → tick → `ScoreViewConsumer` updates store → assert the event appears in
  `GET /scores`. Read API = verification surface. (Requires Docker available on the test host.)
- Inject a controllable scheduler (or short test interval + Awaitility) to avoid real 10s waits.

## 16. Project structure & build checklist (single phase)

```
sporty/
├─ settings.gradle.kts          (include :tracker-service, :score-service)
├─ build.gradle.kts             (common: Java 21, Spring Boot, Checkstyle)
├─ config/checkstyle/google_checks.xml
├─ nginx/nginx.conf             (load balancer: :8080 → tracker-1, tracker-2)
├─ tracker-service/             (the assignment service)
├─ score-service/                   (mock external results app)
├─ docker-compose.yml           (kafka + score-service + 2× tracker + nginx)
├─ docs/DESIGN.md
└─ docs/postman/sporty.postman_collection.json
```

1. Convert build to **multi-module Gradle**; add Spring Boot to both modules (web, validation,
   actuator, **springdoc-openapi**; tracker also kafka + retry). Add the **Checkstyle** Gradle plugin
   wired to **Google style** (`config/checkstyle/google_checks.xml`). Test deps: junit5,
   **Testcontainers (Kafka)**, wiremock, awaitility.
2. **score-service:** `ScoreController` + `MatchScoreService` (in-memory `ConcurrentHashMap`, random
   per-call increment) + `ScoreDto`; `GET /score/{eventId}`.
3. tracker DTOs: `Event`, `Score`, `EventScoreView`.
4. `TopicConfig` — `event-status` (compact) + `score-updates` (delete); dev RF=1; pre-sized partitions (≈12).
5. `EventStatusController` + validation + `GlobalExceptionHandler` → produce to `event-status`.
6. `EventStatusConsumer` (group `score-tracker`) + `ConsumerRebalanceListener` → materialize + schedule/cancel.
7. `EventService` (owned live-set) + `SchedulerService` (per-event guarded `ScheduledFuture`;
   poll body runs on a **virtual-thread-per-task executor**).
8. `ScoreApiClient` (RestClient → `/score/{id}`, timeouts, Spring Retry).
9. `ScorePollService` publishes to `score-updates` via `KafkaTemplate` (idempotent producer, acks=all, callbacks).
10. Read-model: `ScoreViewConsumer` (unique group, earliest) + `ScoreViewStore` + `ScoreViewController` (`GET /scores`).
11. YAML config (`application.yml`), `spring.threads.virtual.enabled=true`, Kafka/RestClient/scheduling config.
12. Tests (unit + slice with mocks + **Testcontainers** Kafka IT, asserting via `GET /scores`).
13. docker-compose (kafka + score-service + **2× tracker-service** + **nginx** LB on :8080) +
    Dockerfile per app + `nginx/nginx.conf` (round-robin upstream).
14. **Postman collection** (`docs/postman/`) — base URL `http://localhost:8080` (nginx): POST status
    (live/not live), `GET /scores`; plus score-service `GET /score/{id}` (:8081).
15. README (setup/run, tests, design decisions, AI-usage disclosure).
16. Create + push **public GitHub repo** (delivery requirement).

## 17. Out of scope / future work

Dead-letter topic, metrics/tracing (Micrometer + OTel), authn/z, DB-backed history, multi-region,
tiered storage, score-service persistence/HA (it's a mock).
