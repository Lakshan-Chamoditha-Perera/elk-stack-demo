# ELK Stack Logging — Complete Implementation Guide

A single, step-by-step guide for a developer to add **centralized ELK logging (Elasticsearch +
Logstash + Kibana)** with **in-app sensitive-data masking** to a Spring Boot service.

It documents the setup **exactly as it exists in this repository** — a Spring Boot 3.5 / Java 21 app
that ships every log event to Logstash as JSON and masks account/card numbers *before* they ever
leave the process. Follow the steps in order; each ends with a **✅ Check** you should confirm before
moving on.

> Prefer the 1-page version? See [ELK-QUICKSTART.md](ELK-QUICKSTART.md).

---

## What You Are Building

```
  Your code (SLF4J)                       Logback appenders
  ─────────────────                       ─────────────────
  log.info("... accountNumber={}", x) ─┬─► CONSOLE   ─► stdout  (masked via %maskedMsg)
                                        │
                                        └─► LOGSTASH  ─► TCP/JSON ─► Logstash ─► Elasticsearch ─► Kibana
                                                          (masked via MaskingMessageJsonProvider)
```

Two independent output paths share **one** rule engine (`SensitiveDataMasker`):

| Output           | Masking hook                             | Why it's separate                                                   |
| ---------------- | ---------------------------------------- | ------------------------------------------------------------------- |
| Console (stdout) | `AccountMaskingConverter` (`%maskedMsg`) | Pattern-layout appenders run Logback converters.                    |
| Logstash (JSON)  | `MaskingMessageJsonProvider`             | JSON encoder bypasses `PatternLayout`, so the converter never fires. |

Masking happens **before** the message leaves the process — raw secrets are never written to disk,
stdout, or the network.

---

# Part A — Before You Start

Resolve everything here before touching code. If any value is unknown for a shared/production
cluster, **stop and ask the platform team** — don't guess hosts, ports, or credentials.

## A1. Tools you must have installed

| Requirement         | Version (this repo)                | Check                       |
| ------------------- | ---------------------------------- | --------------------------- |
| Java JDK            | 21                                 | `java -version`             |
| Build tool          | Maven (wrapper `./mvnw`) or Gradle | `./mvnw -v`                 |
| Docker Engine       | 20.10+                             | `docker --version`          |
| Docker Compose      | v2 (`docker compose`) or v1        | `docker compose version`    |
| curl (verification) | any                                | `curl --version`            |
| Spring Boot         | 3.5.x (uses `logback-classic`)     | `pom.xml` parent version    |

## A2. The ELK stack you'll connect to

You need a running Elasticsearch, Logstash, and Kibana. Either:

- **Local / dev** — you provision them yourself with Docker in **Step 7**. Nothing to request.
- **Shared / staging / prod** — get the endpoints and credentials (A3–A4) from the platform team
  first.

## A3. Service endpoints (URLs) — fill these in

| Service            | What it's for                     | Local default (this repo)            | Your value |
| ------------------ | --------------------------------- | ------------------------------------ | ---------- |
| **Logstash (TCP)** | Where the **app** ships JSON logs | `localhost:5001` (TCP, `json_lines`) | `________` |
| **Elasticsearch**  | Stores/searches log documents     | `http://localhost:9200`              | `________` |
| **Kibana**         | UI to view/search logs            | `http://localhost:5601`              | `________` |

> **Key distinction:** the app connects **only to Logstash**, over a raw **TCP socket**
> (`logstash.host` + `logstash.port`) — *not* an HTTP URL. The Elasticsearch and Kibana URLs are used
> by Logstash and by you (for verification / dashboards), **not** by the app.

## A4. Credentials & security (shared/prod only)

The Docker stack in Step 7 runs with `xpack.security.enabled=false` (**dev only**). For any shared
environment, obtain and record:

| Item                                | Needed by               | Notes                                      |
| ----------------------------------- | ----------------------- | ------------------------------------------ |
| Elasticsearch username / password   | Logstash output config  | e.g. `elastic` / secret, or a role account |
| Elasticsearch CA cert / TLS endpoint| Logstash + Kibana       | `https://` endpoint when security is on    |
| Kibana login                        | You (verification)      | For creating the data view                 |
| Logstash TLS (optional)             | Logback socket appender | If the log transport is encrypted          |

## A5. Network / firewall

- App host → Logstash port (default `5001/tcp`) must be **open**.
- Logstash host → Elasticsearch (`9200/tcp`) must be open.
- Your workstation → Kibana (`5601/tcp`) must be reachable.

## A6. Configuration values — all in one place

Substitute your own values (base package `com.abc.demo`, service name `demo`, index prefix
`springboot-logs`).

**`application.properties`:**

```properties
spring.application.name=demo
server.port=5000
server.servlet.context-path=/api/v1/
logging.mask.enabled=true       # master masking switch (keep true in shared envs)
logstash.host=localhost         # TCP host, NOT a URL
logstash.port=5001              # must match logstash.conf input port
```

**`logstash.conf`:** `tcp { port => 5001 }`, `codec => json_lines`, index `springboot-logs-*`.

**Contracts that MUST line up** (verified in Step 9):

- `logstash.port` (app) **==** `tcp { port }` (Logstash input) — default `5001`.
- Logback JSON encoder **pairs with** `codec => json_lines`.
- `index` prefix in `logstash.conf` **==** the `springboot-logs-*` data view you create in Kibana.

---

# Part B — Step-by-Step Implementation

## Step 1 — Discover & baseline

Confirm the ground truth before changing anything.

```bash
# Build tool + the @SpringBootApplication class (gives you the base package)
ls pom.xml build.gradle build.gradle.kts 2>/dev/null
grep -rl "@SpringBootApplication" src/main/java

# Logging backend must be Logback (this guide targets logback-classic)
./mvnw -q dependency:tree | grep -i "logback\|log4j\|slf4j"

# Record a GREEN test baseline so you can prove "no regression" later
./mvnw -q test
```

**✅ Check:** base package resolved (`com.abc.demo`), backend is `logback-classic`, tests are green.
If the backend is Log4j2 instead, this Logback encoder does not apply — see
[Appendix — Log4j2](#appendix--log4j2-target).

## Step 2 — Add the dependency

Add the Logstash Logback encoder to `pom.xml` (`<dependencies>`):

```xml
<dependency>
    <groupId>net.logstash.logback</groupId>
    <artifactId>logstash-logback-encoder</artifactId>
    <version>8.0</version>
</dependency>
```

Gradle equivalent: `implementation 'net.logstash.logback:logstash-logback-encoder:8.0'`.
Spring Boot already provides `logback-classic` and Jackson transitively.

**✅ Check:** `./mvnw -q -DskipTests package` exits 0.

## Step 3 — Configure `application.properties`

`src/main/resources/application.properties`:

```properties
spring.application.name=demo
server.port=5000
server.servlet.context-path=/api/v1/

# Set to false to disable masking and see raw values in logs (debug only)
logging.mask.enabled=true

# Logstash TCP destination (host:port must match logstash.conf input)
logstash.host=localhost
logstash.port=5001
```

| Property                | Purpose                                                             |
| ----------------------- | ------------------------------------------------------------------- |
| `logging.mask.enabled`  | Master switch for masking. Keep `true` in all shared/prod envs.     |
| `logstash.host`/`.port` | Where the TCP appender ships JSON. `localhost:5001` for local Docker.|

**✅ Check:** the file contains all three logging-related keys.

## Step 4 — Create `logback-spring.xml`

Create `src/main/resources/logback-spring.xml`. **The name matters** — it must be
`logback-spring.xml` (not `logback.xml`) so Spring's `<springProperty>` tags can read
`application.properties` at startup.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration>

    <!-- Bind application.properties values into the Logback context -->
    <springProperty scope="context" name="LOGSTASH_HOST" source="logstash.host"/>
    <springProperty scope="context" name="LOGSTASH_PORT" source="logstash.port"/>
    <springProperty scope="context" name="MASK_ENABLED"  source="logging.mask.enabled" defaultValue="true"/>

    <!-- Register the console masking converter as %maskedMsg -->
    <conversionRule conversionWord="maskedMsg"
                    converterClass="com.abc.demo.logging.AccountMaskingConverter"/>

    <!-- CONSOLE: human-readable; %maskedMsg masks secrets in stdout -->
    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <pattern>%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level %logger{36} - %maskedMsg%n</pattern>
        </encoder>
    </appender>

    <!-- LOGSTASH: JSON over persistent TCP; masked via the custom message provider -->
    <appender name="LOGSTASH" class="net.logstash.logback.appender.LogstashTcpSocketAppender">
        <destination>${LOGSTASH_HOST}:${LOGSTASH_PORT}</destination>
        <encoder class="net.logstash.logback.encoder.LoggingEventCompositeJsonEncoder">
            <providers>
                <timestamp/>
                <version/>
                <message class="com.abc.demo.logging.MaskingMessageJsonProvider"/>
                <loggerName/>
                <threadName/>
                <logLevel/>
                <logLevelValue/>
                <stackTrace/>
                <mdc/>
                <logstashMarkers/>
                <arguments/>
            </providers>
        </encoder>
        <keepAliveDuration>5 minutes</keepAliveDuration>
        <reconnectionDelay>10 second</reconnectionDelay>
    </appender>

    <!-- Application logger: DEBUG for your package; additivity=false avoids duplicate ES docs -->
    <logger name="com.abc.demo" level="DEBUG" additivity="false">
        <appender-ref ref="CONSOLE"/>
        <appender-ref ref="LOGSTASH"/>
    </logger>

    <!-- Root: everything else (Spring, Hibernate, libraries) at INFO -->
    <root level="INFO">
        <appender-ref ref="CONSOLE"/>
        <appender-ref ref="LOGSTASH"/>
    </root>

</configuration>
```

Why it's wired this way:

- **`additivity="false"`** on `com.abc.demo` stops each event being handled by *both* the app logger
  and root — which would create duplicate documents in Elasticsearch.
- **`keepAliveDuration` / `reconnectionDelay`** make the TCP appender resilient: if Logstash is down,
  it keeps retrying and never throws into request threads.
- Replace `com.abc.demo` with your own base package everywhere.

> **Note on resilience.** This repo wires `LOGSTASH` **directly** (always on). The TCP appender
> tolerates a missing Logstash, but it is *not* wrapped in an `AsyncAppender`, and it is *not* gated
> behind a Spring profile. For heavy traffic or an opt-in switch, see
> [Optional hardening: async + profile gating](#optional-hardening--async--profile-gating).

**✅ Check:** file is named `logback-spring.xml` and references the three `com.abc.demo.logging`
classes you'll create next.

## Step 5 — Create the three masking classes

All under `src/main/java/com/abc/demo/logging/`.

### 5a. `SensitiveDataMasker.java` — the single source of truth

The **only** file you edit to add a masked field. Both output paths delegate here.

```java
package com.abc.demo.logging;

import java.util.List;
import java.util.regex.Pattern;

public class SensitiveDataMasker {

    // Add new digit-only sensitive fields here — nothing else changes.
    private static final List<String> SENSITIVE_FIELDS = List.of(
            "accountNumber",
            "cardNumber"
    );

    private static final Pattern PATTERN = buildPattern(SENSITIVE_FIELDS);

    private SensitiveDataMasker() {}

    public static String mask(String message) {
        return PATTERN.matcher(message).replaceAll(m -> {
            String num = m.group(3);
            String masked = num.length() <= 4
                    ? "*".repeat(num.length())
                    : "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
            return m.group(1) + m.group(2) + masked + m.group(4);
        });
    }

    private static Pattern buildPattern(List<String> fields) {
        String joined = String.join("|", fields);
        // Matches:  field=digits   and   field='digits'
        return Pattern.compile("((?:" + joined + ")=)('?)(\\d+)('?)");
    }
}
```

- **Strategy:** keep the last 4 digits, star the rest (`4001123456789010` → `************9010`).
  Values of 4 digits or fewer are fully masked.
- **Formats handled:** both `accountNumber=4001...` (explicit param) and `accountNumber='4001...'`
  (from a DTO's `toString()`).
- **Limitation:** only **numeric** values match. Emails/tokens/names need a different strategy —
  see [Adding a new sensitive field](#adding-a-new-sensitive-field).

### 5b. `AccountMaskingConverter.java` — console path (`%maskedMsg`)

```java
package com.abc.demo.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

public class AccountMaskingConverter extends ClassicConverter {
    @Override
    public String convert(ILoggingEvent event) {
        String msg = event.getFormattedMessage();
        if (!"true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            return msg;   // masking disabled — print raw
        }
        return SensitiveDataMasker.mask(msg);
    }
}
```

### 5c. `MaskingMessageJsonProvider.java` — Logstash path

The JSON encoder never runs Logback converters, so 5b can't reach it. This provider replaces the
default `<message/>` provider and masks the `message` field as it's written.

```java
package com.abc.demo.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import net.logstash.logback.composite.JsonWritingUtils;
import net.logstash.logback.composite.loggingevent.MessageJsonProvider;

import java.io.IOException;

public class MaskingMessageJsonProvider extends MessageJsonProvider {
    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        String msg = event.getFormattedMessage();
        if ("true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            msg = SensitiveDataMasker.mask(msg);
        }
        JsonWritingUtils.writeStringField(generator, getFieldName(), msg);
    }
}
```

> Both hooks read the same `MASK_ENABLED` context property, so toggling `logging.mask.enabled` flips
> masking for **both** console and Logstash at once.

**✅ Check:** `./mvnw -q -DskipTests package` compiles with all three classes present.

## Step 6 — Add a test logging config

So tests never open a TCP socket (which would hang or slow the build). Create
`src/test/resources/logback-test.xml`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration>
    <property name="MASK_ENABLED" value="true"/>
    <conversionRule conversionWord="maskedMsg"
                    converterClass="com.abc.demo.logging.AccountMaskingConverter"/>
    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder><pattern>%d{HH:mm:ss} %-5level %logger{36} - %maskedMsg%n</pattern></encoder>
    </appender>
    <root level="WARN">
        <appender-ref ref="CONSOLE"/>
    </root>
</configuration>
```

**✅ Check:** `./mvnw test` is green and runs at roughly the same speed as the Step 1 baseline.

## Step 7 — Provision the ELK stack (local dev)

### `docker-compose.yml`

```yaml
version: '3.8'
services:
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.13.0
    container_name: elasticsearch
    environment:
      - discovery.type=single-node
      - xpack.security.enabled=false        # DEV ONLY
      - ES_JAVA_OPTS=-Xms512m -Xmx512m
    ports: ["9200:9200"]
    networks: [elk]
  logstash:
    image: docker.elastic.co/logstash/logstash:8.13.0
    container_name: logstash
    volumes: ["./logstash/pipeline:/usr/share/logstash/pipeline"]
    ports: ["5001:5001"]
    depends_on: [elasticsearch]
    networks: [elk]
  kibana:
    image: docker.elastic.co/kibana/kibana:8.13.0
    container_name: kibana
    ports: ["5601:5601"]
    environment: ["ELASTICSEARCH_HOSTS=http://elasticsearch:9200"]
    depends_on: [elasticsearch]
    networks: [elk]
networks:
  elk: { driver: bridge }
```

### `logstash/pipeline/logstash.conf`

```ruby
input {
  tcp {
    port  => 5001
    codec => json_lines      # must match the Logback JSON encoder
  }
}

filter {
  mutate { remove_field => ["port", "host", "@version"] }
}

output {
  elasticsearch {
    hosts => ["http://elasticsearch:9200"]
    index => "springboot-logs-%{+YYYY.MM.dd}"
  }
  stdout { codec => rubydebug }   # DEV ONLY — confirms data is flowing; remove in prod
}
```

Start the stack:

```bash
docker-compose up -d
curl http://localhost:9200/_cluster/health    # expect "status" : "green" or "yellow"
```

**✅ Check:** cluster health is green/yellow, and `docker ps` shows all three containers up.

## Step 8 — Start the application

```bash
./mvnw spring-boot:run
```

**✅ Check:** the app starts normally. In the Logstash container logs
(`docker logs -f logstash`) you should see a connection accepted from the app.

## Step 9 — Verify end-to-end

```bash
# Generate traffic (note the context-path /api/v1)
curl http://localhost:5000/api/v1/users/1

# An index should now exist
curl "http://localhost:9200/_cat/indices/springboot-logs-*?v"

# A masked document should be searchable
curl "http://localhost:9200/springboot-logs-*/_search?q=message:*&size=1"
#   → account/card numbers appear as ************9010, never raw
```

**✅ Check:** the index exists, a document is present, and sensitive numbers are masked in it.

## Step 10 — View logs in Kibana

1. Open <http://localhost:5601>.
2. *Stack Management → Data Views → Create data view*.
3. Name/pattern: `springboot-logs-*`, time field: `@timestamp`. Save.
4. Open *Discover* → your log events appear, searchable and masked.

**✅ Check:** Discover shows recent events with masked account/card numbers.

## Step 11 — Resilience test (the important one)

Prove a down Logstash never breaks the app:

```bash
docker stop logstash
curl http://localhost:5000/api/v1/users/1   # app STILL responds; console still logs
docker start logstash                        # log shipping resumes automatically
```

**✅ Check:** the endpoint behaves identically while Logstash is down, and shipping resumes on its own.

---

# Part C — Operations

## Adding a new sensitive field

For a **numeric** field (e.g. a PIN), add one line to `SensitiveDataMasker.SENSITIVE_FIELDS`:

```java
private static final List<String> SENSITIVE_FIELDS = List.of(
        "accountNumber",
        "cardNumber",
        "pinNumber"      // ← new
);
```

That's it — both console and Logstash paths pick it up automatically. Then make sure your code logs
it in a matching shape: `pinNumber={}` or `pinNumber='...'`.

For a **non-numeric** secret (email, token, name), the `\d+` regex won't match. Extend `buildPattern`
(or add a second pattern) with an appropriate character class and masking rule — do **not** just add
it to the list and expect it to work.

## Optional hardening — async + profile gating

The repo runs `LOGSTASH` always-on and synchronous. Two optional upgrades:

**1. Non-blocking under load — wrap in an `AsyncAppender`:**

```xml
<appender name="ASYNC_LOGSTASH" class="ch.qos.logback.classic.AsyncAppender">
    <appender-ref ref="LOGSTASH"/>
    <queueSize>2048</queueSize>
    <discardingThreshold>0</discardingThreshold>
    <neverBlock>true</neverBlock>
</appender>
```
Then reference `ASYNC_LOGSTASH` instead of `LOGSTASH` in your loggers. `neverBlock=true` guarantees
log shipping can never block a request thread.

**2. Opt-in switch — gate the Logstash path behind a Spring profile** so it's inert unless enabled:

```xml
<springProfile name="elk">
    <!-- LOGSTASH (or ASYNC_LOGSTASH) appender + its appender-refs go here -->
</springProfile>
```
Activate with `SPRING_PROFILES_ACTIVE=elk`. When the app runs inside the ELK Docker network, also set
`logstash.host=logstash` (e.g. via an `application-docker.properties` and `,docker` profile).

## Production hardening checklist

- [ ] Wrap `LOGSTASH` in an `AsyncAppender` (`neverBlock=true`, sized `queueSize`).
- [ ] Enable Elasticsearch security (`xpack.security.enabled=true`), credentials, TLS.
- [ ] Enable TLS on the Logback → Logstash socket; remove `stdout { rubydebug }` from `logstash.conf`.
- [ ] Keep `logging.mask.enabled=true` everywhere except a controlled local debug session.
- [ ] Add **ILM** (rollover + retention) instead of unbounded daily indices.
- [ ] Populate a `service` field in the JSON if multiple apps share one cluster.
- [ ] Add MDC correlation IDs via a servlet filter (`<mdc/>` is already wired in the encoder).
- [ ] Pin all stack images to a single version and right-size the ES heap.

## Troubleshooting

| Symptom                          | Likely cause                                              | Fix                                                             |
| -------------------------------- | -------------------------------------------------------- | -------------------------------------------------------------- |
| Duplicate docs in Elasticsearch  | Same appender on app logger *and* root (additivity)      | Set `additivity="false"` on the app logger (already done here). |
| `<springProperty>` not resolving | File is named `logback.xml`                              | Rename to `logback-spring.xml`.                                 |
| No index appears in ES           | Can't reach Logstash / wrong port / codec mismatch       | Check `logstash.host`/`port`, network, `codec => json_lines`.  |
| Raw secrets in the logs          | `logging.mask.enabled=false`, or field/value non-numeric | Set it `true`; add the field; use a non-numeric strategy.      |
| App latency spikes under load    | Synchronous TCP appender                                 | Wrap `LOGSTASH` in `AsyncAppender` with `neverBlock=true`.     |
| Tests hang / slow                | TCP appender retrying against a down Logstash in tests   | Add `logback-test.xml` without the LOGSTASH appender (Step 6). |

## Rollback

| Situation                          | Action                                                                        | Effect                                    |
| ---------------------------------- | ----------------------------------------------------------------------------- | ----------------------------------------- |
| Masking hides data you need (debug)| Set `logging.mask.enabled=false` temporarily                                  | Raw values printed; revert immediately    |
| Logstash endpoint wrong / down     | No action needed (reconnection + resilient socket); fix host later            | Requests unaffected                       |
| Want console-only, no shipping     | Remove the `LOGSTASH` `appender-ref`s from the loggers (keep `CONSOLE`)       | Reverts to console-only logging           |
| Full removal                       | Delete the dependency, the `LOGSTASH` appender, and the 3 `logging` classes   | Repo returns to baseline; no other code touched |

## File change map

| Concern            | File                                                                |
| ------------------ | ------------------------------------------------------------------- |
| Dependency         | `pom.xml`                                                           |
| Settings / toggle  | `src/main/resources/application.properties`                        |
| Appenders & levels | `src/main/resources/logback-spring.xml`                            |
| Masking rules      | `src/main/java/com/abc/demo/logging/SensitiveDataMasker.java`      |
| Console masking    | `src/main/java/com/abc/demo/logging/AccountMaskingConverter.java`  |
| JSON masking       | `src/main/java/com/abc/demo/logging/MaskingMessageJsonProvider.java` |
| Test safety        | `src/test/resources/logback-test.xml`                              |
| ELK infra          | `docker-compose.yml`, `logstash/pipeline/logstash.conf`           |

---

## Appendix — Log4j2 Target

If Step 1 found `spring-boot-starter-log4j2` (Logback excluded), the Logstash Logback encoder does
not apply. Equivalent path:

1. Add `org.apache.logging.log4j:log4j-layout-template-json`.
2. In `log4j2-spring.xml`, add a `<Socket>` appender to `<logstash-host>:<logstash-port>` using
   `<JsonTemplateLayout eventTemplateUri="classpath:LogstashJsonEventLayoutV1.json"/>`, wrapped in
   `<Async>`, referenced **in addition to** existing appenders.
3. Implement masking as a Log4j2 rewrite policy or custom layout delegating to the same
   `SensitiveDataMasker`.
4. Steps 7–11 (pipeline, ES, Kibana, verification, resilience) are identical.
