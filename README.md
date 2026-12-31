# exam-platform

An online exam application built from five small services. Teachers create and publish multiple-choice exams,
students take them within a time limit, and the system grades them automatically.

**Stack:** Java 21, Spring Boot 4.1, Spring Cloud Gateway (WebMVC), PostgreSQL, Flyway, Kafka (KRaft), Docker Compose,
Kubernetes (Kustomize), Prometheus, Grafana, GitHub Actions, Testcontainers.

## Architecture

```mermaid
flowchart LR
    client([Browser / curl]) --> gw[api-gateway<br/>:8080]
    gw --> auth[auth-service<br/>:8081]
    gw --> exam[exam-service<br/>:8082]
    gw --> attempt[attempt-service<br/>:8083]
    gw --> result[result-service<br/>:8084]

    auth --- authdb[(auth_db)]
    exam --- examdb[(exam_db)]
    attempt --- attemptdb[(attempt_db)]
    result --- resultdb[(result_db)]

    exam -- exam.published --> kafka{{Kafka}}
    attempt -- attempt.submitted --> kafka
    kafka -- exam.published --> attempt
    kafka -- exam.published --> result
    kafka -- attempt.submitted --> result

    gw -. JWKS .-> auth
    exam -. JWKS .-> auth
    attempt -. JWKS .-> auth
    result -. JWKS .-> auth
```

| Service | Job |
|---|---|
| api-gateway | The only public entry point. Checks JWTs and forwards requests. |
| auth-service | Users, login, RS256 tokens, public keys at `/.well-known/jwks.json`. |
| exam-service | Teachers create, edit and publish exams. |
| attempt-service | Students start an attempt, save answers and submit. Enforces the time limit. |
| result-service | Grades submissions and shows results. |

## Quick start

You need Docker with about 4 GB of memory, plus `bash`, `curl` and `openssl` (on Windows, use Git Bash).

```bash
./scripts/generate-keys.sh      # creates keys/ and .env with random passwords (both are git-ignored)
docker compose up --build       # add -d --wait to run in the background
./scripts/demo.sh               # in another terminal: runs and checks the full flow
```

| What | Where |
|---|---|
| API | http://localhost:8080 |
| Swagger UI for all services | http://localhost:8080/swagger-ui.html |
| Grafana (user `admin`, password in `.env`) | http://localhost:3000 |
| Prometheus | http://localhost:9090 |

If a port is in use, change `GATEWAY_PORT`, `GRAFANA_PORT` or `PROMETHEUS_PORT` in `.env`.
`docker compose down` stops everything; add `--volumes` to delete the data too.

## Tests

```bash
./mvnw test      # fast tests: grading, time limits, permissions, gateway
./mvnw verify    # also the integration tests with real PostgreSQL and Kafka (needs Docker)
```

## API examples

```bash
API=http://localhost:8080

# Register (always creates a STUDENT) and log in
curl -X POST $API/api/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"ann@example.com","password":"my-password","fullName":"Ann"}'
curl -X POST $API/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ann@example.com","password":"my-password"}'

# Create an exam (TEACHER)
curl -X POST $API/api/exams -H "Authorization: Bearer $TEACHER" -H 'Content-Type: application/json' -d '{
  "title": "Capitals", "durationMinutes": 10,
  "questions": [{"text": "Capital of France?", "points": 5, "options": [
    {"text": "Paris", "correct": true}, {"text": "Lyon", "correct": false}]}]}'

# Take it (STUDENT)
curl -X POST $API/api/attempts -H "Authorization: Bearer $STUDENT" -H 'Content-Type: application/json' \
  -d '{"examId":"<exam id>"}'
```

| Method and path | Who | What |
|---|---|---|
| `POST /api/auth/register`, `/login` | everyone | Create a student account, get a token |
| `GET /api/auth/me` | logged in | Own account |
| `POST /api/auth/teachers` | ADMIN | Create a teacher |
| `GET /api/exams/published` | logged in | List of published exams, without questions |
| `GET /api/exams/mine` | TEACHER | Own exams |
| `POST /api/exams` | TEACHER | Create a draft |
| `GET`, `PUT /api/exams/{id}` | owner | Read an exam, edit a draft |
| `POST /api/exams/{id}/publish` | owner | Publish |
| `POST /api/attempts` | STUDENT | Start an attempt |
| `GET /api/attempts/mine`, `/{id}` | STUDENT | Own attempts |
| `PUT /api/attempts/{id}/answers` | STUDENT | Save one answer |
| `POST /api/attempts/{id}/submit` | STUDENT | Submit |
| `GET /api/results/mine` | STUDENT | Own results |
| `GET /api/results/attempts/{id}` | that student, exam owner | One result |
| `GET /api/results/exams/{id}` | exam owner | All results of an exam |

Errors use the ProblemDetail format (RFC 9457):

```json
{"title": "Conflict", "status": 409, "detail": "The time limit is over", "instance": "/api/attempts/…/answers"}
```

## Kubernetes (kind)

You need `kubectl` and `kind`. Stop Docker Compose first if Docker has little memory.

```bash
docker compose down
./scripts/kind-up.sh                                  # builds, creates the cluster and deploys
BASE_URL=http://localhost:8088 ./scripts/demo.sh
kubectl --context kind-exam-platform get pods,hpa -n exam-platform
kind delete cluster --name exam-platform              # removes everything
```

Grafana is at http://localhost:3001. The script creates the Secrets from `.env` and `keys/`, so no secret is ever in a
manifest. `k8s/base` has the manifests and `k8s/overlays/kind` has the settings for the local cluster.

## Design decisions and trade-offs

| Decision | Why | Price |
|---|---|---|
| **Kafka events instead of REST calls between services** | Students can finish an exam even when result-service is down. | Data is eventually consistent: a new exam needs a moment to reach attempt-service. |
| **Transactional outbox** | PostgreSQL and Kafka cannot share one transaction. The outbox stops "saved, but event lost". | About one second of delay, and events can be sent twice. |
| **Idempotent consumers** | Kafka and the outbox deliver at least once. A `processed_events` row is saved in the same transaction as the work. | One more table, which needs a cleanup job in the long term. |
| **RS256 and JWKS** | Only auth-service can create tokens; the others need just the public key. | A token stays valid until it expires (1 hour). There is no logout on the server. |
| **Every service checks the token, role and owner** | The gateway is not the only protection. | Some repeated security code. |
| **No shared library** | Services can be changed and deployed alone. | Small classes such as `Outbox` exist twice. |
| **Correct answers inside `exam.published`** | result-service can grade without calling exam-service. | The topic is sensitive. attempt-service drops the answers while reading. In production, use Kafka ACLs or a separate topic. |
| **One PostgreSQL server with four databases** | Saves memory. Each user can connect only to its own database. | A shared point of failure. Production would use separate servers. |
| **One Kafka broker** | Enough for a laptop. | No fault tolerance. Production needs at least three brokers. |

**Two problems that are easy to miss**

- *Race in grading.* If an exam and its first submission are processed at the same moment, neither transaction sees the
  other one, and the result stays `PENDING` forever. A PostgreSQL advisory lock per exam prevents it.
  `ResultServiceIT` has a test that fails without the lock.
- *Secrets in logs.* Spring Kafka logs the message when a send fails, and PostgreSQL errors can contain row data. Both
  would write correct answers to the logs, so both are turned off.

**Not included:** a user interface, refresh tokens, login rate limiting, paging of lists, TLS between services, and
tools to replay dead letters.

## CI/CD

GitHub Actions tests each module, validates the manifests against the Kubernetes schemas, and runs `demo.sh` against
Docker Compose. Only a push to `main` that passes all of this publishes images to GHCR.

## 10 interview questions

1. **Why do you need the outbox pattern?**
   Saving to the database and sending to Kafka are two steps, and the app can crash between them. With the outbox, the
   event is saved in the same transaction as the data, and a job sends it later.

2. **Is delivery exactly once?**
   No, at least once. The app can crash after sending and before deleting the outbox row. Consumers store the event id
   with a unique constraint, so the second copy does nothing.

3. **What happens if `attempt.submitted` arrives before `exam.published`?**
   They are different topics, so Kafka gives no order between them. result-service saves the submission as `PENDING`
   and grades it when the exam arrives.

4. **How is the time limit enforced?**
   The server stores the deadline when the attempt starts and compares it with its own clock for every answer. A job
   submits expired attempts with the answers saved so far. The client never sends a time.

5. **How do you guarantee one attempt per student?**
   With a unique constraint on `(exam_id, student_id)`. A check in Java alone is not safe, because two requests can
   pass it at the same time.

6. **Why RS256 and not HS256?**
   HS256 uses one shared secret, so every service that can check a token can also create one. With RS256, only
   auth-service has the private key.

7. **Why check permissions again behind the gateway?**
   Another pod could call a service directly. Also, only the service knows who owns an exam or an attempt.

8. **What happens to a message that always fails?**
   It is retried three times with growing pauses and then goes to a dead-letter topic, so it does not block the
   partition. Broken JSON goes there directly, because a retry cannot fix it.

9. **How can several replicas run the scheduled jobs?**
   The jobs read rows with `FOR UPDATE SKIP LOCKED`. Each replica locks different rows and skips the locked ones.

10. **What is the difference between liveness and readiness?**
    A failed liveness probe restarts the container. A failed readiness probe only stops traffic to it. Liveness must not
    check the database, or a short database problem would restart every pod.
