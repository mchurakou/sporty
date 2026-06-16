# Architecture — Live Sports Score Tracker

> Full design rationale in [DESIGN.md](DESIGN.md).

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
            PollTask["ScorePollTask\nvirtual-thread executor\nguarded try/catch"]
            ApiClient["ScoreApiClient\nRestClient\n@Retryable(maxRetries=2, backoff)"]
            Publisher["ScorePublisher\nKafkaTemplate\nacks=all · enable.idempotence=true"]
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
        PollTask -->|"publish(ScoreMessage)"| Publisher
        Publisher -->|"ScoreMessage  key=eventId"| SU
        SU -->|"all partitions · from earliest"| ViewCons
        ViewCons --> ViewStore
        ViewStore --> ViewCtrl
    end

    Client -->|"POST /events/status\nGET /scores"| LB
    LB -->|"POST /events/status"| ESCtrl
    LB -->|"GET /scores"| ViewCtrl
```

## Data flow summary

| Step | From | To | Channel |
|---|---|---|---|
| 1 | Client | nginx :8080 | HTTP |
| 2 | `EventStatusController` | `event-status` topic | Kafka produce |
| 3 | `event-status` topic | `EventStatusConsumer` | Kafka consume (group `score-tracker`, sharded) |
| 4 | `EventService` → `SchedulerService` | `ScorePollTask` | 10 s fixed-rate schedule |
| 5 | `ScoreApiClient` | `score-service` | HTTP GET `/score/{eventId}` |
| 6 | `ScorePublisher` | `score-updates` topic | Kafka produce (idempotent) |
| 7 | `score-updates` topic | `ScoreViewConsumer` | Kafka consume (group `score-view-{uuid}`, unique) |
| 8 | `ScoreViewStore` | `ScoreViewController` | in-process read |
| 9 | `ScoreViewController` | Client | HTTP GET `/scores` response |

## Consumer groups

| Group | Topic | Semantics |
|---|---|---|
| `score-tracker` | `event-status` | Shared — Kafka shards partitions across instances (ownership + failover) |
| `score-view-{uuid}` | `score-updates` | Unique per instance — every node reads all partitions → complete read-model |

## Endpoints

| Service | Method | Path | Notes |
|---|---|---|---|
| tracker-service (via nginx) | `POST` | `/events/status` | `{ eventId, status: LIVE\|NOT_LIVE }` → 202 |
| tracker-service (via nginx) | `GET` | `/scores` | Aggregated `EventScoreView[]` from in-memory store |
| tracker-service | `GET` | `/actuator/health` | Liveness / readiness |
| tracker-service | `GET` | `/swagger-ui.html` | OpenAPI UI |
| score-service | `GET` | `/score/{eventId}` | Mock score; advances randomly on each call |
| score-service | `GET` | `/swagger-ui.html` | OpenAPI UI |
