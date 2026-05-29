# ELK Stack Logging & Sensitive Data Masking — Developer Guide

**Project:** `com.abc.demo` Spring Boot Microservice  
**Stack:** Spring Boot 3.5.14 · Java 21 · Logback · Logstash · Elasticsearch 8.13.0 · Kibana 8.13.0  
**Audience:** New team members, developers learning ELK integration, developers learning secure logging

---

## Table of Contents

1. [Introduction](#1-introduction)
2. [High-Level Architecture](#2-high-level-architecture)
3. [Project Logging Flow — Step by Step](#3-project-logging-flow--step-by-step)
4. [Spring Boot Logging Configuration](#4-spring-boot-logging-configuration)
5. [Logback Configuration](#5-logback-configuration)
6. [Sensitive Data Masking — Why and What](#6-sensitive-data-masking--why-and-what)
7. [How Masking Works Internally](#7-how-masking-works-internally)
8. [Adding a New Field to Mask](#8-adding-a-new-field-to-mask)
9. [Recommended Design Improvements](#9-recommended-design-improvements)
10. [ELK Stack Configuration](#10-elk-stack-configuration)
11. [Kibana Usage Guide](#11-kibana-usage-guide)
12. [Troubleshooting Guide](#12-troubleshooting-guide)
13. [Performance Best Practices](#13-performance-best-practices)
14. [Security Best Practices](#14-security-best-practices)
15. [Developer Checklist](#15-developer-checklist)
16. [Conclusion](#16-conclusion)

---

## 1. Introduction

### 1.1 Why Centralized Logging?

In a microservice environment, logs are scattered across multiple containers, servers, or cloud instances. When a bug is reported or an incident occurs, a developer needs to correlate events across requests, services, and time. Without centralized logging, that means manually `ssh`-ing into servers and grepping through flat files — which is slow, error-prone, and impossible under load.

Centralized logging solves this by shipping all log events from every service to a single searchable store. You can then answer questions like:

- "Show me every log line related to user ID 42 in the last 10 minutes"
- "Which requests resulted in an ERROR between 14:00 and 14:15?"
- "How many WARN events happened today vs yesterday?"

This project uses the **ELK stack** (Elasticsearch, Logstash, Kibana) as the centralized logging backend.

### 1.2 Why Masking Sensitive Data in Logs?

Logs are often treated as low-risk artifacts. In reality, they travel through multiple systems: they are written to disk, shipped over the network, stored in log aggregators, and viewed by many developers. A log line that contains an account number or card number is a **security incident waiting to happen**.

Common regulations that require log masking:

| Regulation | Requirement |
|---|---|
| **PCI-DSS** | Card numbers (PANs) must never appear in clear text in logs |
| **GDPR** | Personal data must be protected — logs containing names, emails, ID numbers fall under this |
| **ISO 27001** | Sensitive information must be protected throughout its lifecycle |

Beyond compliance, masking simply means: **if an unauthorized person reads a log file, they learn nothing actionable about your customers**.

This project masks `accountNumber` and `cardNumber` values using last-4-digit preservation:

```
Raw:    accountNumber=4001123456789010
Masked: accountNumber=************9010
```

### 1.3 Overview of the ELK Stack

| Component | Full Name | Role |
|---|---|---|
| **E** | Elasticsearch | A distributed search engine that stores and indexes log data. Every log event becomes a JSON document you can query instantly. |
| **L** | Logstash | A data processing pipeline. It receives log events, optionally transforms them, and forwards them to Elasticsearch. |
| **K** | Kibana | A web UI that connects to Elasticsearch. Lets you search, filter, visualize, and build dashboards from your indexed logs. |

Filebeat is an alternative lightweight log shipper (covered in [Section 10.2](#102-filebeat-as-an-alternative-to-logstash-tcp)). This project uses Logstash with a direct TCP connection from the app.

---

## 2. High-Level Architecture

### 2.1 Component Diagram

```
┌─────────────────────────────────────────────────────────────┐
│                    Spring Boot App (port 5000)               │
│                                                              │
│   HTTP Request                                               │
│       │                                                      │
│       ▼                                                      │
│   UserController  ──── log.info() / log.debug() ───►         │
│                                                    │         │
│                              SLF4J (logging API)  │          │
│                                                    ▼         │
│                              Logback (implementation)        │
│                                    │                         │
│                    ┌───────────────┴──────────────┐          │
│                    ▼                              ▼          │
│             CONSOLE Appender              LOGSTASH Appender  │
│          (AccountMaskingConverter)   (MaskingMessageJson     │
│          human-readable text          Provider) JSON/TCP     │
└────────────────────────────────────────┬─────────────────────┘
                                         │
                                         │ JSON over TCP (port 5001)
                                         ▼
                              ┌───────────────────────┐
                              │       Logstash        │
                              │  (Docker container)   │
                              │                       │
                              │  input: tcp 5001      │
                              │  filter: cleanup      │
                              │  output: elasticsearch│
                              └──────────┬────────────┘
                                         │
                                         │ HTTP (port 9200)
                                         ▼
                              ┌───────────────────────┐
                              │    Elasticsearch      │
                              │  (Docker container)   │
                              │                       │
                              │  Index:               │
                              │  springboot-logs-     │
                              │  YYYY.MM.dd           │
                              └──────────┬────────────┘
                                         │
                                         │ HTTP (port 9200)
                                         ▼
                              ┌──────────────────────┐
                              │        Kibana        │
                              │  (Docker container)  │
                              │  UI: localhost:5601  │
                              └──────────────────────┘
```

### 2.2 Component Responsibilities

| Component | Responsibility | Where configured |
|---|---|---|
| **SLF4J** | Logging API your code calls. Completely decoupled from the implementation. | `pom.xml` (transitively via `spring-boot-starter-web`) |
| **Logback** | SLF4J implementation. Routes log events to appenders. | `logback-spring.xml` |
| **AccountMaskingConverter** | Masks sensitive fields in console output | `logback-spring.xml` (conversionRule) |
| **MaskingMessageJsonProvider** | Masks sensitive fields in JSON output to Logstash | `logback-spring.xml` (encoder provider) |
| **SensitiveDataMasker** | Single source of truth for all masking rules and logic | `SensitiveDataMasker.java` |
| **LogstashTcpSocketAppender** | Maintains a persistent TCP connection to Logstash, ships JSON | `logback-spring.xml` |
| **Logstash** | Receives JSON events on TCP 5001, strips internal fields, writes to Elasticsearch | `logstash/pipeline/logstash.conf` |
| **Elasticsearch** | Stores and indexes log events. One daily index per day. | `docker-compose.yml` |
| **Kibana** | Web UI to search, filter, and visualize logs from Elasticsearch | `docker-compose.yml` |

### 2.3 Why TCP Instead of File + Filebeat?

This project streams logs directly from the app to Logstash over TCP. The simpler alternative is to write logs to a file and have Filebeat tail that file. Both approaches work — see [Section 10.2](#102-filebeat-as-an-alternative-to-logstash-tcp) for the Filebeat approach.

**TCP (current approach):** Fewer moving parts. No file I/O. Near real-time. The downside is that if Logstash is down, buffering is limited to what Logback's internal queue holds.

**Filebeat approach:** The file acts as a durable buffer. If Logstash restarts, Filebeat catches up from where it left off. Better for production resilience.

---

## 3. Project Logging Flow — Step by Step

This section traces a single HTTP request from arrival to Kibana.

### 3.1 Request Lifecycle

```
1. HTTP Request Arrives
   GET /api/v1/users/1
         │
         ▼
2. UserController.getUserById(1) is called
   log.info("REQUEST RECEIVED | GET /api/users/{}", id);
         │
         ▼
3. SLF4J API receives the log call
   - Level: INFO
   - Logger: com.abc.demo.controller.UserController
   - Message template: "REQUEST RECEIVED | GET /api/users/{}"
   - Arguments: [1]
         │
         ▼
4. Logback formats the event
   - Substitutes {} with argument value: "REQUEST RECEIVED | GET /api/users/1"
   - Attaches metadata: timestamp, thread name, level
         │
         ├──────────────────────────┐
         ▼                          ▼
5a. CONSOLE Appender            5b. LOGSTASH Appender
    - AccountMasking               - MaskingMessageJson
      Converter runs                 Provider runs
    - %maskedMsg replaces           - Calls SensitiveDataMasker.mask()
      sensitive values              - Writes JSON event over TCP
    - Writes text line to stdout
         │                          │
         ▼                          ▼
6a. Terminal output             6b. Logstash receives JSON
    2026-05-29 14:30:01             {
    [http-nio-5000-exec-1]           "@timestamp": "2026-05-29T14:30:01",
    INFO UserController -            "level": "INFO",
    REQUEST RECEIVED |               "logger_name": "com.abc.demo...",
    GET /api/users/1                 "message": "REQUEST RECEIVED | ...",
                                     "thread_name": "http-nio-5000-exec-1"
                                    }
                                          │
                                          ▼
                               7. Logstash filter runs
                                  - Removes: port, host, @version
                                          │
                                          ▼
                               8. Logstash writes to Elasticsearch
                                  Index: springboot-logs-2026.05.29
                                          │
                                          ▼
                               9. Kibana queries Elasticsearch
                                  - Developer opens Discover
                                  - Filters by time, level, message
                                  - Sees the log event
```

### 3.2 What Triggers Logging in This Project

The `UserController` logs at multiple stages of each request:

```java
// Request arrival — always logged
log.info("REQUEST RECEIVED | GET /api/users/{}", id);

// Input validation — only logged on failure
log.warn("VALIDATION FAILED | GET /api/users/{} | Reason: ...", id);

// Internal detail — only logged when DEBUG is enabled
log.debug("Searching user store for id: {}", id);

// Sensitive fields — logged but masked before output
log.info("RESPONSE | GET /api/users/{} | accountNumber={}, cardNumber={}",
         id, user.getAccountNumber(), user.getCardNumber());

// Not found — logged as warning
log.warn("NOT FOUND | GET /api/users/{} | No user exists with this id", id);
```

Key observation: the controller logs `accountNumber` and `cardNumber` values directly. **The masking layer protects these values before they ever reach the console or Logstash.** The controller code itself does not need to be aware of masking.

---

## 4. Spring Boot Logging Configuration

### 4.1 application.properties

```properties
spring.application.name=demo
server.port=5000
server.servlet.context-path=/api/v1/

# Controls whether sensitive field values are masked in log output.
# Set to false only in local debug sessions — never in production.
logging.mask.enabled=true

# Logstash connection — these are read by logback-spring.xml via <springProperty>
logstash.host=localhost
logstash.port=5001
```

**Why is `logging.mask.enabled` in `application.properties` instead of `logback-spring.xml`?**

Because `logback-spring.xml` can only be changed at build time (it is packaged inside the JAR). `application.properties` can be overridden at startup via environment variables or externalized config files, making it easy to toggle masking per environment without rebuilding.

### 4.2 Logging Levels

Spring Boot uses SLF4J with Logback. Log levels in order of severity:

```
TRACE < DEBUG < INFO < WARN < ERROR
```

A logger set to `INFO` will process `INFO`, `WARN`, and `ERROR` events but silently discard `DEBUG` and `TRACE`.

**This project's configuration in `logback-spring.xml`:**

```xml
<!-- Application code: DEBUG and above -->
<logger name="com.abc.demo" level="DEBUG" additivity="false">
    <appender-ref ref="CONSOLE"/>
    <appender-ref ref="LOGSTASH"/>
</logger>

<!-- Everything else (Spring, Hibernate, libraries): INFO and above -->
<root level="INFO">
    <appender-ref ref="CONSOLE"/>
    <appender-ref ref="LOGSTASH"/>
</root>
```

`additivity="false"` on the `com.abc.demo` logger prevents log events from being processed **twice** — once by the named logger and once again by the root logger. Without it, every DEBUG line from your application code would appear twice in the console.

### 4.3 Environment-Specific Logging

For environment-specific overrides without changing `logback-spring.xml`, use Spring profiles in `application.properties`:

```properties
# application-dev.properties
logging.level.com.abc.demo=DEBUG
logging.mask.enabled=false   # see raw values locally

# application-prod.properties
logging.level.com.abc.demo=INFO
logging.mask.enabled=true    # always mask in production
```

Activate a profile at startup:
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Or via environment variable:
```bash
SPRING_PROFILES_ACTIVE=prod java -jar demo.jar
```

### 4.4 MDC — Mapped Diagnostic Context

MDC lets you attach key-value pairs to the current thread's context. Everything logged by that thread automatically includes those pairs — without changing every log statement.

The most common use is **correlation IDs**: a unique ID assigned at request entry that ties all log lines for that request together. This project does not currently implement MDC, but here is how to add it:

```java
import org.slf4j.MDC;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.UUID;

@Component
public class CorrelationIdFilter implements Filter {

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        MDC.put("correlationId", correlationId);
        try {
            chain.doFilter(req, res);
        } finally {
            MDC.clear(); // always clean up — MDC is thread-local
        }
    }
}
```

Then add `%X{correlationId}` to the `logback-spring.xml` pattern:

```xml
<pattern>%d{yyyy-MM-dd HH:mm:ss} [%X{correlationId}] %-5level %logger{36} - %maskedMsg%n</pattern>
```

The `<mdc/>` provider is already present in the LOGSTASH appender — MDC fields are automatically included in JSON output to Elasticsearch.

### 4.5 Docker and Container Logging

When running in Docker, `localhost` in `application.properties` will not resolve to a container. You must use the Docker network service name.

For this project, Logstash runs on the `elk` Docker network as service `logstash`. When the Spring Boot app is also containerized, update:

```properties
# application-docker.properties
logstash.host=logstash
logstash.port=5001
```

If the app runs on the host machine (not in Docker) but connects to a Dockerized Logstash, `localhost` works because Docker publishes the port to the host.

---

## 5. Logback Configuration

### 5.1 Why `logback-spring.xml` and Not `logback.xml`

There are two valid Logback config file names:

| File name | Spring Boot reads it | `<springProperty>` works | Profiles work |
|---|---|---|---|
| `logback.xml` | Yes | No | No |
| `logback-spring.xml` | Yes | **Yes** | **Yes** |

Always use `logback-spring.xml`. The `spring` variant lets you reference `application.properties` values via `<springProperty>` and use `<springProfile>` blocks for profile-specific config.

### 5.2 Full Annotated Configuration

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration>

    <!-- ══════════════════════════════════════
         PROPERTIES
         Read values from application.properties
         and make them available inside this file.
         ══════════════════════════════════════ -->

    <!--
        scope="context" means these properties are stored in the Logback
        LoggerContext and can be accessed at runtime from Java code using:
            getContext().getProperty("LOGSTASH_HOST")
    -->
    <springProperty scope="context" name="LOGSTASH_HOST" source="logstash.host"/>
    <springProperty scope="context" name="LOGSTASH_PORT" source="logstash.port"/>

    <!--
        defaultValue="true" means masking is ON even if the property is
        absent from application.properties (fail-safe default).
    -->
    <springProperty scope="context" name="MASK_ENABLED"
                    source="logging.mask.enabled" defaultValue="true"/>

    <!-- ══════════════════════════════════════
         CUSTOM CONVERTER
         Registers a custom Logback conversion word.
         Any appender pattern can now use %maskedMsg
         instead of %msg to get masked output.
         ══════════════════════════════════════ -->
    <conversionRule conversionWord="maskedMsg"
                    converterClass="com.abc.demo.logging.AccountMaskingConverter"/>

    <!-- ══════════════════════════════════════
         CONSOLE APPENDER
         Writes human-readable text to stdout.
         ══════════════════════════════════════ -->
    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <!--
                Pattern tokens:
                  %d{...}      timestamp in the given format
                  [%thread]    name of the thread that created this event
                  %-5level     log level, left-padded to 5 characters (aligns columns)
                  %logger{36}  fully-qualified class name, truncated to 36 chars
                  %maskedMsg   our custom converter — masks before printing
                  %n           platform-appropriate newline
            -->
            <pattern>%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level %logger{36} - %maskedMsg%n</pattern>
        </encoder>
    </appender>

    <!-- ══════════════════════════════════════
         LOGSTASH APPENDER
         Streams JSON events to Logstash over TCP.
         ══════════════════════════════════════ -->
    <appender name="LOGSTASH"
              class="net.logstash.logback.appender.LogstashTcpSocketAppender">

        <!-- Uses properties from <springProperty> above -->
        <destination>${LOGSTASH_HOST}:${LOGSTASH_PORT}</destination>

        <!--
            LoggingEventCompositeJsonEncoder lets us customize exactly which
            JSON fields are included and how they are written.
            We use it here to swap out the default <message/> provider for
            our custom MaskingMessageJsonProvider.
        -->
        <encoder class="net.logstash.logback.encoder.LoggingEventCompositeJsonEncoder">
            <providers>
                <timestamp/>            <!-- @timestamp field -->
                <version/>              <!-- @version field -->

                <!-- Custom provider: masks sensitive values before writing "message" field -->
                <message class="com.abc.demo.logging.MaskingMessageJsonProvider"/>

                <loggerName/>           <!-- logger_name field -->
                <threadName/>           <!-- thread_name field -->
                <logLevel/>             <!-- level field: INFO, WARN, ERROR, DEBUG -->
                <logLevelValue/>        <!-- level_value field: numeric priority -->
                <stackTrace/>           <!-- stack_trace field (present on exceptions) -->
                <mdc/>                  <!-- All MDC key-value pairs as JSON fields -->
                <logstashMarkers/>      <!-- Logstash markers (structured key-values) -->
                <arguments/>            <!-- SLF4J {} argument values as JSON array -->
            </providers>
        </encoder>

        <!-- TCP keep-alive: sends a ping every 5 min to keep the connection alive -->
        <keepAliveDuration>5 minutes</keepAliveDuration>

        <!-- If Logstash goes down, retry every 10 seconds automatically -->
        <reconnectionDelay>10 second</reconnectionDelay>
    </appender>

    <!-- ══════════════════════════════════════
         LOGGERS
         ══════════════════════════════════════ -->

    <!--
        Named logger for application code.
        additivity="false" stops events from also reaching the root logger,
        which would cause every log line to appear twice.
    -->
    <logger name="com.abc.demo" level="DEBUG" additivity="false">
        <appender-ref ref="CONSOLE"/>
        <appender-ref ref="LOGSTASH"/>
    </logger>

    <!-- Root logger catches everything not matched above -->
    <root level="INFO">
        <appender-ref ref="CONSOLE"/>
        <appender-ref ref="LOGSTASH"/>
    </root>

</configuration>
```

### 5.3 The Two Appenders and Why Both Are Needed

| Appender | Output format | Masking path | Use |
|---|---|---|---|
| `CONSOLE` | Human-readable text | `AccountMaskingConverter` via `%maskedMsg` | Developer terminal, IDE logs, container stdout |
| `LOGSTASH` | Structured JSON | `MaskingMessageJsonProvider` (custom encoder provider) | Centralized log aggregation in ELK |

They are separate because:
- `LogstashEncoder`/`LoggingEventCompositeJsonEncoder` bypasses Logback's pattern layout entirely, so `%maskedMsg` never runs for JSON output.
- Masking must therefore be implemented at the JSON-writing stage for the LOGSTASH appender.

### 5.4 Async Logging (When to Add It)

The current configuration processes log events **synchronously on the request thread**. This is fine for low-to-medium traffic. For high-throughput services, wrapping appenders in `AsyncAppender` offloads I/O to a dedicated thread:

```xml
<appender name="ASYNC_LOGSTASH" class="ch.qos.logback.classic.AsyncAppender">
    <!-- Buffer up to 512 events before blocking -->
    <queueSize>512</queueSize>
    <!-- Drop TRACE/DEBUG events if queue is 80% full — never drop WARN/ERROR -->
    <discardingThreshold>20</discardingThreshold>
    <!-- Include caller data (class/method/line) in async events -->
    <includeCallerData>false</includeCallerData>
    <appender-ref ref="LOGSTASH"/>
</appender>
```

Then replace `<appender-ref ref="LOGSTASH"/>` in your loggers with `<appender-ref ref="ASYNC_LOGSTASH"/>`.

> **Trade-off:** Async logging improves throughput but may lose the last few buffered events if the JVM crashes hard. For most services the trade-off is worth it.

### 5.5 Rolling File Appender (Optional Backup)

For an optional local file backup that rolls daily and retains 30 days:

```xml
<appender name="FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>logs/application.log</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.TimeBasedRollingPolicy">
        <!-- New file every day, kept for 30 days, max 1 GB total -->
        <fileNamePattern>logs/application-%d{yyyy-MM-dd}.log</fileNamePattern>
        <maxHistory>30</maxHistory>
        <totalSizeCap>1GB</totalSizeCap>
    </rollingPolicy>
    <encoder>
        <pattern>%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level %logger{36} - %maskedMsg%n</pattern>
    </encoder>
</appender>
```

Note: use `%maskedMsg` here too — the file appender is also a pattern appender, so the converter applies.

---

## 6. Sensitive Data Masking — Why and What

### 6.1 The Problem This Solves

Consider this line from `UserController`:

```java
log.info("RESPONSE | GET /api/users/{} | accountNumber={}, cardNumber={}",
         id, user.getAccountNumber(), user.getCardNumber());
```

Without masking, this produces:

```
INFO UserController - RESPONSE | GET /api/users/1 | accountNumber=4001123456789010, cardNumber=5200123456789012
```

That full card number and account number are now in:
- Your terminal
- The application log file
- Elasticsearch (indexed and searchable)
- Kibana (visible to anyone with Discover access)

With masking enabled:

```
INFO UserController - RESPONSE | GET /api/users/1 | accountNumber=************9010, cardNumber=************9012
```

The last 4 digits are preserved for debugging correlation (you can still match a user saying "my card ending in 9012") but no actionable financial data is exposed.

### 6.2 What Is Currently Masked

From [SensitiveDataMasker.java](src/main/java/com/abc/demo/logging/SensitiveDataMasker.java):

```java
private static final List<String> SENSITIVE_FIELDS = List.of(
    "accountNumber",
    "cardNumber"
);
```

Both fields must carry **digit-only** values for the current regex to match. The masking strategy is:
- If value length > 4: replace all digits except the last 4 with `*`
- If value length ≤ 4: replace all digits with `*`

### 6.3 Where Masking Is Applied

Masking is applied in **two independent places** that cover all output paths:

```
Log event created
        │
        ├── Console (text)
        │       └── AccountMaskingConverter.convert()
        │               └── SensitiveDataMasker.mask()
        │
        └── Logstash (JSON)
                └── MaskingMessageJsonProvider.writeTo()
                        └── SensitiveDataMasker.mask()
```

`SensitiveDataMasker` is the **single source of truth**. Neither converter nor provider contains masking logic — they simply call `SensitiveDataMasker.mask()`. This means adding a field to `SENSITIVE_FIELDS` automatically masks it in both the console and in JSON output to Elasticsearch. No other changes are needed.

### 6.4 The Masking Toggle

```properties
# application.properties
logging.mask.enabled=true
```

This is read by `logback-spring.xml`:

```xml
<springProperty scope="context" name="MASK_ENABLED"
                source="logging.mask.enabled" defaultValue="true"/>
```

And checked at log time by both converters:

```java
// AccountMaskingConverter
if (!"true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
    return msg; // return raw message without masking
}
return SensitiveDataMasker.mask(msg);
```

Setting `logging.mask.enabled=false` in a profile disables masking for local debugging without touching any Java code.

---

## 7. How Masking Works Internally

### 7.1 The Regex Pattern

`SensitiveDataMasker` builds a single compiled `Pattern` from `SENSITIVE_FIELDS` at class load:

```java
private static Pattern buildPattern(List<String> fields) {
    String joined = String.join("|", fields);
    return Pattern.compile("((?:" + joined + ")=)('?)(\\d+)('?)");
}
```

For `SENSITIVE_FIELDS = ["accountNumber", "cardNumber"]`, this generates:

```
((?:accountNumber|cardNumber)=)('?)(\d+)('?)
```

Pattern breakdown:

| Group | Regex | Matches | Example |
|---|---|---|---|
| Group 1 | `((?:accountNumber\|cardNumber)=)` | Field name + `=` | `accountNumber=` |
| Group 2 | `('?)` | Optional opening single quote | `'` or empty |
| Group 3 | `(\d+)` | The digit sequence (the actual value) | `4001123456789010` |
| Group 4 | `('?)` | Optional closing single quote | `'` or empty |

### 7.2 Two Message Formats Handled

The regex handles both formats that appear in this codebase:

**Format 1 — Direct log parameter:**
```
accountNumber=4001123456789010
```
Produced by: `log.info("... accountNumber={}", user.getAccountNumber())`

**Format 2 — `toString()` output:**
```
accountNumber='4001123456789010'
```
Produced by: `log.debug("User record: {}", user)` where `CustomerDto.toString()` uses single quotes.

The `('?)` groups in the regex capture the optional quotes and include them in the replacement, so the format is preserved:

```
accountNumber=4001123456789010   →   accountNumber=************9010
accountNumber='4001123456789010' →   accountNumber='************9010'
```

### 7.3 The Masking Replacement

```java
public static String mask(String message) {
    return PATTERN.matcher(message).replaceAll(m -> {
        String num = m.group(3);  // the digit sequence
        String masked = num.length() <= 4
                ? "*".repeat(num.length())
                : "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
        return m.group(1) + m.group(2) + masked + m.group(4);
        //      ^^^^^^^^^^^   ^^^^^^^^^^^  ^^^^^^   ^^^^^^^^^^^
        //      "accountNumber="  "'"     masked   "'"
    });
}
```

Worked example:

```
Input:   accountNumber='4001123456789010'
Group 1: "accountNumber="
Group 2: "'"
Group 3: "4001123456789010"   (length 16)
Group 4: "'"

num.length() = 16 > 4
masked = "*".repeat(12) + "9010"  =  "************9010"

Output:  accountNumber='************9010'
```

### 7.4 Performance of the Regex

`Pattern.compile()` is expensive. This project compiles the pattern **once**, at class load time, stored in a `static final` field:

```java
private static final Pattern PATTERN = buildPattern(SENSITIVE_FIELDS);
```

`Pattern.matcher(message).replaceAll(...)` is then called per log event. The compiled pattern is thread-safe — multiple threads can use the same `Pattern` instance simultaneously without synchronization.

---

## 8. Adding a New Field to Mask

This is the most important practical section. Follow these steps exactly.

### 8.1 Determine the Value Type

Before adding a field to the masker, ask: **is the value purely numeric?**

| Field | Value example | Numeric only? | Supported by current masker? |
|---|---|---|---|
| `accountNumber` | `4001123456789010` | Yes | Yes |
| `cardNumber` | `5200123456789012` | Yes | Yes |
| `nicNumber` | `991234567V` | No — contains letter | **No — needs custom strategy** |
| `mobileNumber` | `0771234567` | Yes | Yes |
| `pinNumber` | `1234` | Yes | Yes |
| `email` | `user@example.com` | No | **No — needs custom strategy** |
| `token` | `eyJhbGc...` | No | **No — needs custom strategy** |

### 8.2 Case A — Numeric Field (Digit-Only Values)

**Step 1: Open `SensitiveDataMasker.java`**

Find the `SENSITIVE_FIELDS` list:

```java
private static final List<String> SENSITIVE_FIELDS = List.of(
        "accountNumber",
        "cardNumber"
);
```

Add the new field name. Example — adding `mobileNumber` and `pinNumber`:

```java
private static final List<String> SENSITIVE_FIELDS = List.of(
        "accountNumber",
        "cardNumber",
        "mobileNumber",  // added
        "pinNumber"      // added
);
```

That is the **only change required**. The pattern is rebuilt automatically at the next class load.

**Step 2: Restart the application and verify**

```bash
./mvnw spring-boot:run
```

Then call an endpoint that logs `mobileNumber`:

```bash
curl -X POST http://localhost:5000/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"name":"Alice","email":"alice@example.com","mobileNumber":"0771234567","accountNumber":"4001123456789010","cardNumber":"5200123456789012","expirationDate":"12/28","role":"USER"}'
```

Expected console output:
```
INFO  UserController - REQUEST RECEIVED | POST /api/users | mobileNumber=******4567, accountNumber=************9010, cardNumber=************9012
```

### 8.3 Case B — Non-Numeric Field (Mixed/Alphanumeric Values)

For fields like `email`, `nicNumber`, or `token`, the current `\d+` regex won't match. You need to extend `SensitiveDataMasker` with a separate masking strategy.

**Option 1 — Email masking (preserve domain):**

Add a second pattern and a second method:

```java
private static final Pattern EMAIL_PATTERN =
        Pattern.compile("(email=)([^@\\s,}]+)(@[^\\s,}]+)");

private static String maskEmails(String message) {
    return EMAIL_PATTERN.matcher(message).replaceAll(m ->
            m.group(1) + "****" + m.group(3)
    );
}
```

Chain it in `mask()`:

```java
public static String mask(String message) {
    String result = PATTERN.matcher(message).replaceAll(m -> { ... });
    result = maskEmails(result);
    return result;
}
```

Example:
```
email=alice@example.com  →  email=****@example.com
```

**Option 2 — NIC masking (preserve last 4 chars including suffix letter):**

```java
private static final Pattern NIC_PATTERN =
        Pattern.compile("(nicNumber=)([A-Z0-9]{5,})");

private static String maskNics(String message) {
    return NIC_PATTERN.matcher(message).replaceAll(m -> {
        String val = m.group(2);
        String masked = "*".repeat(Math.max(0, val.length() - 4)) + val.substring(Math.max(0, val.length() - 4));
        return m.group(1) + masked;
    });
}
```

Example:
```
nicNumber=991234567V  →  nicNumber=*****567V  (or adjust to desired format)
```

**Option 3 — Token masking (show only first 8 chars):**

```java
private static final Pattern TOKEN_PATTERN =
        Pattern.compile("(token=)(\\S{8})(\\S*)");

private static String maskTokens(String message) {
    return TOKEN_PATTERN.matcher(message).replaceAll(m ->
            m.group(1) + m.group(2) + "*".repeat(m.group(3).length())
    );
}
```

Example:
```
token=eyJhbGciOiJIUzI1NiJ9.xyz  →  token=eyJhbGci*********************
```

### 8.4 Testing Checklist for a New Masking Rule

After adding a new field, verify the following:

```
[ ] Console output shows the field masked
[ ] When calling the API with the new field, the console log shows *** instead of the raw value
[ ] Kibana "message" field shows the masked value (not the raw one)
[ ] Setting logging.mask.enabled=false in application.properties shows the raw value
[ ] Setting logging.mask.enabled=true in application.properties masks again
[ ] Values of 4 digits or fewer are fully masked (e.g. 1234 → ****)
[ ] Values with leading zeros are handled correctly (e.g. 0001 → ****)
[ ] The field does not appear in Elasticsearch unmasked (search Kibana Discover)
[ ] Other fields are not accidentally masked by the new regex
```

### 8.5 Example Validation

Add a temporary test log line in the controller to verify the new field is masked:

```java
log.info("MASK TEST | mobileNumber={}, pinNumber={}", "0771234567", "1234");
```

Expected console output:
```
INFO  UserController - MASK TEST | mobileNumber=******4567, pinNumber=****
```

Remove the test log line after validation.

---

## 9. Recommended Design Improvements

This section describes what you might consider as the system grows — without over-engineering what is already a clean, minimal solution.

### 9.1 What the Current Design Gets Right

The current design is **deliberately simple** and follows the right principles:

- **Single source of truth:** All masking rules are in one class (`SensitiveDataMasker`). Adding a field takes one line.
- **Zero coupling:** `AccountMaskingConverter` and `MaskingMessageJsonProvider` delegate to `SensitiveDataMasker` without containing any logic themselves.
- **Compile-once:** The `Pattern` is compiled at class load — no runtime overhead.
- **Toggle-able:** `logging.mask.enabled` lets developers switch off masking locally without code changes.
- **Separation of concerns:** The controller logs normally; it does not care about masking.

### 9.2 When to Consider Extending

Only extend the design when a real need appears:

| Need | What to add |
|---|---|
| Mask 10+ fields with different strategies | Group strategies into an enum or strategy map inside `SensitiveDataMasker` |
| Load masking rules from config file at startup | Inject `@ConfigurationProperties` bean with a `List<String>` of field names, pass to the masker |
| Different masking rules per environment | Separate `MaskingStrategy` interface + environment-specific implementations |
| Audit log that records who accessed which masked data | Separate audit appender + MDC enrichment |
| Turn masking on/off per log level | Add a `level` parameter check inside the converters |

### 9.3 Config-Driven Masking Approach (When Needed)

If the team needs to change masked fields without redeploying, externalize the field list:

```properties
# application.properties
logging.mask.fields=accountNumber,cardNumber,mobileNumber
```

```java
@Component
public class SensitiveFieldsConfig {

    @Value("${logging.mask.fields:accountNumber,cardNumber}")
    private List<String> sensitiveFields;

    @PostConstruct
    public void init() {
        SensitiveDataMasker.configure(sensitiveFields); // add a static configure() method
    }
}
```

Modify `SensitiveDataMasker` to accept configuration:

```java
public class SensitiveDataMasker {
    private static volatile Pattern PATTERN = buildPattern(List.of("accountNumber", "cardNumber"));

    public static synchronized void configure(List<String> fields) {
        PATTERN = buildPattern(fields);
    }
    // ...
}
```

> **Caution:** Mutable static state introduces risk. Use this only if the config-driven requirement is real and tested. The current hardcoded approach is safer and sufficient for most teams.

### 9.4 Avoid These Common Mistakes

| Mistake | Why it is wrong |
|---|---|
| Masking inside the controller before calling `log.info()` | Couples business code to logging concerns. Makes debugging harder (you can't even see raw values locally). |
| Writing your own `toString()` that hides sensitive fields | Fragile — easy to miss. The masking layer is the right place. |
| Adding masking to `MaskingMessageJsonProvider` instead of `SensitiveDataMasker` | Breaks the single source of truth. Console masking would no longer match JSON masking. |
| Using `String.replaceAll()` with a pattern compiled on every call | `Pattern.compile()` is expensive. Always compile once to a static final. |
| Setting `logging.mask.enabled=false` in a shared/staging environment | Raw sensitive data flows into your ELK cluster. Only disable locally. |

---

## 10. ELK Stack Configuration

### 10.1 Docker Compose Breakdown

```yaml
version: '3.8'

services:
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.13.0
    container_name: elasticsearch
    environment:
      - discovery.type=single-node    # Runs as a single node (not a cluster) — fine for dev
      - xpack.security.enabled=false  # No auth/TLS — NEVER use this in production
      - ES_JAVA_OPTS=-Xms512m -Xmx512m  # Heap size — increase for production (e.g. -Xms2g -Xmx2g)
    ports:
      - "9200:9200"   # REST API — used by Logstash and the Kibana health check
    networks:
      - elk           # All three services share this network so they can resolve each other by name

  logstash:
    image: docker.elastic.co/logstash/logstash:8.13.0
    container_name: logstash
    volumes:
      - ./logstash/pipeline:/usr/share/logstash/pipeline  # Maps your local logstash.conf into the container
    ports:
      - "5001:5001"   # Spring Boot ships logs here
    depends_on:
      - elasticsearch  # Logstash starts after Elasticsearch — but wait a few seconds for ES to be ready
    networks:
      - elk

  kibana:
    image: docker.elastic.co/kibana/kibana:8.13.0
    container_name: kibana
    ports:
      - "5601:5601"   # Web UI
    environment:
      - ELASTICSEARCH_HOSTS=http://elasticsearch:9200  # Uses Docker network service name, not localhost
    depends_on:
      - elasticsearch
    networks:
      - elk

networks:
  elk:
    driver: bridge  # Standard Docker bridge network
```

### 10.2 Filebeat as an Alternative to Logstash TCP

Instead of TCP streaming, you can write logs to a file and have Filebeat tail and ship them. This is more resilient because the file acts as a buffer.

**When to use Filebeat over TCP:**
- Production environments where log loss is unacceptable
- When the app and Logstash are on separate machines
- When you want to replay logs after a Logstash outage

```yaml
# docker-compose addition for Filebeat
filebeat:
  image: docker.elastic.co/beats/filebeat:8.13.0
  volumes:
    - ./logs:/app/logs:ro              # Mount app log directory (read-only)
    - ./filebeat.yml:/usr/share/filebeat/filebeat.yml:ro
  depends_on:
    - logstash
  networks:
    - elk
```

```yaml
# filebeat.yml
filebeat.inputs:
  - type: log
    paths:
      - /app/logs/*.log
    json.keys_under_root: true   # Parse JSON log lines as top-level fields

output.logstash:
  hosts: ["logstash:5044"]
```

### 10.3 Logstash Pipeline — `logstash.conf`

```
input {
  tcp {
    port => 5001
    codec => json_lines  # Each TCP line is a complete JSON object
  }
}

filter {
  # These fields are added by the Logstash TCP input itself — not from the app.
  # Removing them keeps the Elasticsearch document clean.
  mutate {
    remove_field => ["port", "host", "@version"]
  }
}

output {
  elasticsearch {
    hosts => ["http://elasticsearch:9200"]
    # Daily index rotation: springboot-logs-2026.05.29
    # This makes date-range queries fast and simplifies retention management.
    index => "springboot-logs-%{+YYYY.MM.dd}"
  }

  # Prints each event to the Logstash container log.
  # Useful during development to confirm events are flowing.
  # Remove this in production — it generates significant noise.
  stdout {
    codec => rubydebug
  }
}
```

### 10.4 Elasticsearch Index Naming

The index name `springboot-logs-%{+YYYY.MM.dd}` creates one index per day:

```
springboot-logs-2026.05.27
springboot-logs-2026.05.28
springboot-logs-2026.05.29
```

Benefits:
- Date-range queries automatically skip indexes outside the range (fast)
- Easy to delete old data: `DELETE /springboot-logs-2026.05.27`
- Kibana's `springboot-logs-*` wildcard pattern matches all of them

### 10.5 Adding Logstash Filters for Masking (Defence in Depth)

If you want an extra safety net at the Logstash level, add a `mutate gsub` filter:

```
filter {
  mutate {
    remove_field => ["port", "host", "@version"]

    # Extra masking at Logstash level (defence in depth)
    # Replaces all but the last 4 digits of accountNumber values in the message field
    gsub => [
      "message", "accountNumber=(\d{5,})", "accountNumber=MASKED",
      "message", "cardNumber=(\d{5,})", "cardNumber=MASKED"
    ]
  }
}
```

This is optional when masking is already done in the app. It provides a safety net if masking is accidentally disabled.

### 10.6 Elasticsearch Health Check

After starting the stack, verify Elasticsearch is healthy:

```powershell
curl http://localhost:9200/_cluster/health
```

Expected response:
```json
{
  "cluster_name": "docker-cluster",
  "status": "green",         # green = all primary + replica shards assigned
  "number_of_nodes": 1,
  "active_primary_shards": 5
}
```

Status meanings:
- `green` — fully operational
- `yellow` — all data accessible but some replica shards unassigned (normal for single-node setup)
- `red` — some primary shards missing — data may be inaccessible

For a single-node development setup, `yellow` is expected and fine.

---

## 11. Kibana Usage Guide

### 11.1 First-Time Setup

1. Navigate to `http://localhost:5601`
2. Go to **Stack Management** (gear icon, left sidebar) → **Data Views** → **Create data view**
3. Configure:
   - **Name:** `Spring Boot Logs`
   - **Index pattern:** `springboot-logs-*` (the `*` matches all daily indexes)
   - **Timestamp field:** `@timestamp`
4. Click **Save data view to Kibana**

### 11.2 Searching in Discover

1. Click **Discover** in the left sidebar
2. Select the `Spring Boot Logs` data view
3. Set the time range (top right) — start with **Last 15 minutes**

**Recommended columns to add** (click a field name in the left panel → Add):

| Field | Shows |
|---|---|
| `@timestamp` | When the log event occurred |
| `level` | INFO / WARN / ERROR / DEBUG |
| `logger_name` | Which class produced the log |
| `message` | The log message (masked) |
| `thread_name` | Which thread produced it |

### 11.3 Useful Search Queries

```
# All errors
level: ERROR

# Errors and warnings
level: WARN or level: ERROR

# Logs from a specific class
logger_name: "com.abc.demo.controller.UserController"

# Logs containing a keyword
message: "VALIDATION FAILED"

# Logs for a specific user ID
message: "id=5"

# POST endpoint logs only
message: "POST /api/users"

# Masked account number (search for masked pattern)
message: "accountNumber=*"

# Combination: errors from controller in last hour
level: ERROR and logger_name: "com.abc.demo.controller.UserController"
```

### 11.4 Verifying Masking in Kibana

To confirm sensitive data is masked in Elasticsearch:

1. In Discover, set time range to **Last 1 hour**
2. Search: `message: accountNumber`
3. Open any log event by clicking the expand arrow `▶`
4. Look at the `message` field

You should see:
```
accountNumber=************9010
```
and **not** the raw number. If you see a raw number, masking is not working — check `logging.mask.enabled=true` in `application.properties`.

### 11.5 Building a Simple Dashboard

1. Go to **Dashboards** → **Create dashboard** → **Create visualization**
2. Select **Aggregation based** → **Vertical bar**
3. Select the `Spring Boot Logs` data view
4. On Y-axis: **Count** (number of log events)
5. On X-axis: **Date histogram** on `@timestamp`
6. Add a **filter** for `level: ERROR` to show only error rate
7. Save and add to the dashboard

This gives you a real-time error rate chart.

---

## 12. Troubleshooting Guide

### 12.1 Logs Not Appearing in Kibana

Work through this checklist in order:

**Step 1 — Check Elasticsearch is running:**
```powershell
curl http://localhost:9200/_cluster/health
```
If no response: `docker-compose up -d elasticsearch && docker-compose logs elasticsearch --tail 50`

**Step 2 — Check Logstash is running and receiving data:**
```powershell
docker logs logstash --tail 50
```
Look for `rubydebug` output showing `message` fields — this confirms events are flowing from the app.
If no `rubydebug` output, the TCP connection is not established.

**Step 3 — Check the Spring Boot app connected to Logstash:**
Look in the application startup log for:
```
INFO  n.l.logback.appender.LogstashTcpSocketAppender - Logstash appender started
```
If absent, Logstash was not available when the app started. The appender will keep retrying (every 10 seconds via `reconnectionDelay`) — no need to restart the app.

**Step 4 — Check the Elasticsearch index was created:**
```powershell
curl http://localhost:9200/_cat/indices?v
```
You should see `springboot-logs-YYYY.MM.dd` with a `docs.count` > 0.

**Step 5 — Check the Kibana data view time range:**
In Kibana Discover, the time range defaults to **Last 15 minutes**. Change it to **Last 1 hour** or **Today**.

### 12.2 Masking Not Working

**Symptom:** Raw account numbers or card numbers appear in console or Kibana.

Check `application.properties`:
```properties
logging.mask.enabled=true
```

Check that the app was restarted after the change.

Check the `logback-spring.xml` pattern uses `%maskedMsg` (not `%msg`):
```xml
<pattern>%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level %logger{36} - %maskedMsg%n</pattern>
```

Check the LOGSTASH encoder uses `MaskingMessageJsonProvider`:
```xml
<message class="com.abc.demo.logging.MaskingMessageJsonProvider"/>
```
Not the default `<message/>`.

Verify the field name in the log exactly matches a name in `SENSITIVE_FIELDS`. Matching is case-sensitive:
- `accountNumber` in code and `"accountNumber"` in `SENSITIVE_FIELDS` → masked
- `AccountNumber` logged but `"accountNumber"` in list → **not matched**

### 12.3 Parsing Failures in Logstash

**Symptom:** `docker logs logstash` shows JSON parse errors.

The `codec => json_lines` in `logstash.conf` expects each TCP line to be a complete, valid JSON object. If the Spring Boot app sends malformed output (e.g. mixing text and JSON), parsing fails.

To verify, check what is being sent. Add this temporarily to the Logstash input:
```
input {
  tcp {
    port => 5001
    codec => line   # accept raw lines to see what arrives
  }
}
```
Look at the `rubydebug` output to see the raw content.

### 12.4 Port Conflicts

```powershell
# Find what is using a port
netstat -ano | Select-String ":9200"
netstat -ano | Select-String ":5601"
netstat -ano | Select-String ":5001"
```

| Port | Service | Resolution |
|---|---|---|
| 9200 | Elasticsearch | Stop any other Elasticsearch instance or change the mapped port in `docker-compose.yml` |
| 5601 | Kibana | Stop any standalone Kibana container: `docker stop <id>` |
| 5001 | Logstash input | Change in both `docker-compose.yml` and `application.properties` (logstash.port) |
| 5000 | Spring Boot app | Change `server.port` in `application.properties` |

### 12.5 High Elasticsearch Memory Usage

Default ES heap is `-Xms512m -Xmx512m`. If your machine is low on memory:
```yaml
# docker-compose.yml
environment:
  - ES_JAVA_OPTS=-Xms256m -Xmx256m
```

For production, set heap to 50% of available RAM (do not exceed 32 GB — JVM heap pointer compression breaks above that).

### 12.6 Logstash Cannot Connect to Elasticsearch

Logstash starts after Elasticsearch (`depends_on: elasticsearch`) but Docker `depends_on` only waits for the container to start, not for Elasticsearch to be ready. If Elasticsearch takes 30–60 seconds to initialize, Logstash may fail on first connection.

**Resolution:** Logstash retries automatically. Check `docker logs logstash` — you should see it eventually connect. If not:
```powershell
docker-compose restart logstash
```

### 12.7 Kibana "Index not found" Error

This appears if you create a data view before any logs have been indexed. Elasticsearch creates the index on first document write. 

**Resolution:** Generate at least one log event first:
```powershell
curl http://localhost:5000/api/v1/users
```
Then retry creating the data view in Kibana.

---

## 13. Performance Best Practices

### 13.1 Use the Correct Log Level

The most impactful performance setting is log level. Every `log.debug()` call is evaluated even if the level is INFO — the argument formatting happens before Logback checks the level.

Use parameterized logging (always):

```java
// Correct — string format happens inside Logback only if DEBUG is enabled
log.debug("User record: {}", user);

// Wrong — toString() is called unconditionally, even when DEBUG is disabled
log.debug("User record: " + user.toString());
```

SLF4J's `{}` placeholder defers `toString()` until after the level check. When DEBUG is disabled, `user.toString()` is never called.

### 13.2 Guard Expensive Debug Logging

If the DEBUG log message is expensive to construct (e.g. serializing a large object), add an explicit level guard:

```java
if (log.isDebugEnabled()) {
    log.debug("Full object state: {}", expensiveToString(largeObject));
}
```

### 13.3 Avoid Logging in Tight Loops

Never put log statements inside a loop that runs thousands of times per request:

```java
// Wrong — one log event per item, thousands of Logback calls per request
for (CustomerDto customer : customers) {
    log.debug("Processing: {}", customer);
}

// Right — log summary before and after
log.debug("Processing {} customers", customers.size());
processAll(customers);
log.debug("Batch complete");
```

### 13.4 Regex Performance

`SensitiveDataMasker` compiles its `Pattern` once at class load. Do not add any pattern compilation inside `mask()` or inside any constructor that is called per request.

For very high-throughput services (tens of thousands of requests per second), consider profiling the regex against a realistic message sample. Simple alternation patterns (`accountNumber|cardNumber`) are fast but long alternation lists can degrade.

### 13.5 Async Logging for High-Volume Services

As covered in [Section 5.4](#54-async-logging-when-to-add-it), wrapping the LOGSTASH appender in an `AsyncAppender` decouples log I/O from the request thread. This is the single biggest throughput improvement for logging-heavy services.

### 13.6 Log Retention in Elasticsearch

Daily indexes (`springboot-logs-YYYY.MM.dd`) make retention easy. Use Elasticsearch Index Lifecycle Management (ILM) to automate this:

```json
PUT _ilm/policy/springboot-logs-policy
{
  "policy": {
    "phases": {
      "hot": {
        "actions": {}
      },
      "delete": {
        "min_age": "30d",
        "actions": {
          "delete": {}
        }
      }
    }
  }
}
```

This automatically deletes indexes older than 30 days — preventing disk exhaustion.

### 13.7 What NOT to Log

| What | Why |
|---|---|
| Per-row database query results in a loop | Thousands of log events per request |
| Request/response bodies in full | Large payloads blow up log storage fast |
| Metrics data (counters, gauges) | Use Prometheus/Micrometer instead |
| Health check endpoint calls | `GET /actuator/health` is called by load balancers every 10 seconds — log it at DEBUG at most |

---

## 14. Security Best Practices

### 14.1 Never Log What You Cannot Mask

The safest approach: **do not log sensitive values at all**. Masking is a safety net, not a first-line defence. Log identifiers (IDs, partial values) instead of full values where possible:

```java
// Better — log a reference, not the value
log.info("Processing payment for card ending in {}", cardNumber.substring(cardNumber.length() - 4));

// Still acceptable — masking handles it, but more data is in motion
log.info("Processing payment for cardNumber={}", cardNumber);
```

### 14.2 PCI-DSS Considerations

If your application handles card payments:

- Card Primary Account Numbers (PANs) must be masked to show at most the first 6 and last 4 digits.
- This project's masking shows only the last 4 — that satisfies PCI-DSS.
- Do NOT log CVV/CVC codes at all — masking is not sufficient; they must never appear in logs.
- Do NOT log card expiration dates in combination with a card number.

### 14.3 Production Configuration

| Setting | Development | Production |
|---|---|---|
| `logging.mask.enabled` | `false` (optional) | `true` (mandatory) |
| `xpack.security.enabled` | `false` | `true` — enable TLS + auth |
| Logstash `stdout` codec | Present | Remove — generates noise |
| Elasticsearch heap | 512 MB | 4 GB+ depending on log volume |
| Log level for `com.abc.demo` | `DEBUG` | `INFO` |
| Root log level | `INFO` | `WARN` or `INFO` |

### 14.4 Securing the ELK Stack in Production

The `docker-compose.yml` disables authentication (`xpack.security.enabled=false`). In production:

1. Enable X-Pack security in Elasticsearch
2. Create an Elasticsearch user for Logstash with write-only access to the log indexes
3. Use TLS between Logstash and Elasticsearch
4. Restrict Kibana access to internal network or use an identity provider
5. Use Kibana Spaces to control which teams can see which data

### 14.5 Audit Logging

If your system requires an audit trail (who accessed which record, when), logging via the standard Logback flow is **not sufficient**. Audit logs need:

- Tamper-evident storage
- Separate retention policy
- Access controls

Use a dedicated audit log table in the database, or a separate Elasticsearch index with stricter access controls, not the general-purpose application log.

### 14.6 Log Injection

Never build log messages by concatenating user-supplied strings:

```java
// Vulnerable — attacker can inject newlines to forge log entries
log.info("User login: " + request.getParameter("username"));

// Safe — SLF4J parameterized logging encodes the value
log.info("User login: {}", request.getParameter("username"));
```

SLF4J's `{}` placeholder renders the argument as a string but does not prevent newline injection in all configurations. For extra safety, sanitize user input before logging:

```java
String safeInput = input.replaceAll("[\r\n]", "_");
log.info("User login: {}", safeInput);
```

---

## 15. Developer Checklist

### 15.1 Before Adding a New Log Statement

```
[ ] Am I logging at the right level? (DEBUG = internal details, INFO = business events, WARN = recoverable issues, ERROR = failures)
[ ] Am I using parameterized logging? (log.info("x={}", x) NOT "x=" + x)
[ ] Does this log statement contain sensitive data? (account numbers, card numbers, passwords, tokens, NIC, email)
[ ] If it contains sensitive data — is that field registered in SensitiveDataMasker.SENSITIVE_FIELDS?
[ ] Will this log be called in a tight loop? (avoid high-frequency debug logs without a level guard)
[ ] Does the log message clearly identify the request context? (endpoint, user ID, operation)
```

### 15.2 Before Adding a New Masking Rule

```
[ ] Is the value numeric only? → Add to SENSITIVE_FIELDS in SensitiveDataMasker
[ ] Is the value alphanumeric/mixed? → Add a separate Pattern and masking method
[ ] Does the field name match exactly (case-sensitive) how it appears in log messages?
[ ] Have you tested both direct param format (field=value) and toString format (field='value')?
[ ] Have you tested with values of 4 or fewer digits (should be fully masked)?
[ ] Have you verified console output shows masked values?
[ ] Have you verified Kibana "message" field shows masked values?
[ ] Have you verified logging.mask.enabled=false still shows raw values (toggle works)?
[ ] Have you removed any temporary test log lines added for verification?
```

### 15.3 Before Production Deployment

```
[ ] logging.mask.enabled=true in the production application.properties (or env var)
[ ] logging.level.com.abc.demo=INFO in production (not DEBUG)
[ ] Remove stdout { codec => rubydebug } from logstash.conf (or disable for production pipeline)
[ ] xpack.security.enabled=true in Elasticsearch docker-compose
[ ] Logstash user credentials configured for Elasticsearch output
[ ] Elasticsearch heap sized appropriately for expected log volume
[ ] Index lifecycle policy configured for log retention
[ ] Kibana access restricted to authorized users/networks
[ ] Verify no unmasked sensitive data appears in a Kibana search after deployment
[ ] No System.out.println() or printStackTrace() calls in production code
```

---

## 16. Conclusion

### 16.1 Key Takeaways

**1. The logging flow is:**
```
Controller → SLF4J → Logback → {CONSOLE (text), LOGSTASH (JSON)} → Logstash → Elasticsearch → Kibana
```

**2. Masking has one source of truth:**
`SensitiveDataMasker.SENSITIVE_FIELDS`. One line to add a new numeric field. The masking applies to both appenders automatically.

**3. Two appenders need two masking hooks:**
- Console: `AccountMaskingConverter` via `%maskedMsg` in the pattern
- Logstash: `MaskingMessageJsonProvider` as a custom encoder provider
Both delegate to `SensitiveDataMasker` — logic lives in one place.

**4. The toggle is safe:**
`logging.mask.enabled` defaults to `true` even if the property is absent (`defaultValue="true"` in `logback-spring.xml`). Masking cannot be accidentally disabled by removing the property.

**5. The regex is fast:**
Compiled once at class load into a `static final Pattern`. Reused per log event with no additional allocation. Thread-safe.

### 16.2 Recommended Future Improvements

In order of practical value:

1. **MDC Correlation IDs** — Assign a UUID per HTTP request and include it in every log event. Allows filtering all logs for a single request in Kibana.

2. **Async logging** — Wrap the LOGSTASH appender in `AsyncAppender` for better throughput under load.

3. **Index Lifecycle Policy** — Automate deletion of old Elasticsearch indexes to prevent disk exhaustion.

4. **X-Pack security** — Enable authentication on Elasticsearch and Kibana before using in a shared or internet-facing environment.

5. **Config-driven field list** — If the set of sensitive fields changes frequently without code deployments, externalize `SENSITIVE_FIELDS` to `application.properties`.

6. **Non-numeric field strategies** — Add masking strategies for email and NIC fields as your data model grows.

### 16.3 Maintaining Simplicity While Scaling

The design principle here is: **add complexity only when a specific, real requirement demands it**. The current solution handles the actual requirements cleanly with minimal code. A 3-class masking system that covers all appenders is genuinely the right size for this problem.

When the team grows, the checklist in [Section 15](#15-developer-checklist) replaces tribal knowledge. When the data model grows, [Section 8](#8-adding-a-new-field-to-mask) gives the exact steps. When traffic grows, [Section 13](#13-performance-best-practices) gives the right levers.

Start with what works. Extend when needed.

---

*Last updated: 2026-05-29 | Spring Boot 3.5.14 | ELK 8.13.0 | Java 21*
