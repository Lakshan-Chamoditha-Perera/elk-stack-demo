# ELK Logging — Quick Start

A short, human-friendly guide to run this app with centralized ELK logging (Elasticsearch +
Logstash + Kibana) and automatic masking of account/card numbers.

For the full step-by-step guide see [ELK-IMPLEMENTATION-GUIDE.md](ELK-IMPLEMENTATION-GUIDE.md).

---

## Requirements

| Need                | Version / value                       |
| ------------------- | ------------------------------------- |
| Java JDK            | 21                                    |
| Maven               | use the wrapper `./mvnw`              |
| Docker + Compose    | Docker 20.10+, Compose v2             |
| curl                | for verification                      |

**Endpoints** (local defaults):

| Service           | URL / address              | Used by                     |
| ----------------- | -------------------------- | --------------------------- |
| Logstash (TCP)    | `localhost:5001`           | the **app** ships logs here |
| Elasticsearch     | `http://localhost:9200`    | stores/searches logs        |
| Kibana            | `http://localhost:5601`    | you — view logs in browser  |

> The app talks to **Logstash over TCP only** (`logstash.host` + `logstash.port`), not an HTTP URL.
> Elasticsearch/Kibana URLs are used by Logstash and by you.

---

## Implementation (already wired in this repo)

1. **Dependency** — `net.logstash.logback:logstash-logback-encoder:8.0` in `pom.xml`.
2. **Config** — `application.properties`:
   ```properties
   logging.mask.enabled=true
   logstash.host=localhost
   logstash.port=5001
   ```
3. **Logback** — `logback-spring.xml` defines two appenders: `CONSOLE` (masked stdout) and
   `LOGSTASH` (JSON over TCP).
4. **Masking** — three classes in `com.abc.demo.logging`:
   - `SensitiveDataMasker` — the rules (edit this to add fields).
   - `AccountMaskingConverter` — masks console output.
   - `MaskingMessageJsonProvider` — masks the Logstash JSON.

---

## Run It

```bash
# 1. Start ELK
docker-compose up -d
curl http://localhost:9200/_cluster/health      # expect green/yellow

# 2. Start the app
./mvnw spring-boot:run

# 3. Generate traffic (note context-path /api/v1)
curl http://localhost:5000/api/v1/users/1

# 4. Check logs reached Elasticsearch (masked)
curl "http://localhost:9200/springboot-logs-*/_search?q=message:*&size=1"
```

**Kibana:** open <http://localhost:5601> → *Stack Management → Data Views* → create
`springboot-logs-*` (time field `@timestamp`) → *Discover*.

**Resilience:** `docker stop logstash` → the app keeps responding and logging to console; run
`docker start logstash` and shipping resumes.

---

## Common Tasks

- **Add a masked field** — add its name to `SENSITIVE_FIELDS` in `SensitiveDataMasker` (numeric fields only). Both console and Logstash update automatically.
- **See raw values while debugging** — set `logging.mask.enabled=false`. Revert immediately after.
- **Change Logstash target** — edit `logstash.host` / `logstash.port` in `application.properties`.
