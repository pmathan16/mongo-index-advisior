# MongoDB Index Advisor — Comprehensive Documentation

## Overview

The **MongoDB Index Advisor & Auto-Corrector** is a Spring Boot application that analyzes MongoDB query criteria and recommends ESR-aligned indexing strategies. It provides a web UI for pasting query snippets, inspecting existing indexes on live collections, and receiving actionable recommendations with overlap detection and risk alerts.

### Key Features

- **Multi-source MongoDB support** — Connect to multiple MongoDB databases (paperflite, cleverstory, administration)
- **Query criteria parsing** — Supports Spring Data MongoDB `Criteria.where(...)` syntax, JSON query documents, and supplemental sort/range inputs
- **ESR-based recommendation engine** — Produces compound index suggestions following the Equality–Sort–Range rule
- **Action suggestions** — Three outcomes: `NO_ACTION`, `EDIT_EXISTING`, or `CREATE_NEW`
- **Overlap detection** — Identifies prefix-redundant indexes that could be retired after extending an existing index
- **Red alerts** — Flags indexes with zero usage or above-threshold size
- **Cost-benefit analysis** — Quantifies read improvement vs. write amplification based on expected query frequency

---

## Prerequisites

- **Java 21** — Required; verify with `java -version`
- **MongoDB** — At least one configured data source with accessible collections
- **Gradle** — Wrapper (`./gradlew`) is included; no standalone Gradle installation needed

---

## Setup

### 1. Clone / Extract the Project

```bash
cd mongo.db.index.efficiency
```

### 2. Configure MongoDB Data Sources

Edit `src/main/resources/application.yml` to define your MongoDB sources. Each source has:
- `database` — Target database name
- `uri` — MongoDB connection URI (e.g., `mongodb+srv://...` or `mongodb://localhost:27017`)

Example structure:

```yaml
spring:
  data:
    paperflite:
      mongodb:
        database: paperflite
        uri: mongodb+srv://user:password@cluster.mongodb.net/paperflite?retryWrites=true&w=majority
    cleverstory:
      mongodb:
        database: cleverstory
        uri: mongodb+srv://user:password@cluster.mongodb.net/cleverstory?retryWrites=true&w=majority
    administration:
      mongodb:
        database: administration
        uri: mongodb+srv://user:password@cluster.mongodb.net/administration?retryWrites=true&w=majority
```

> **Security note:** Use environment variables or Spring profiles for credentials. For example: `uri: ${MONGODB_URI}` and set `MONGODB_URI` in your environment.

### 3. Run the Application

```bash
./gradlew bootRun
```

### 4. Open the UI

Navigate to [http://localhost:8080](http://localhost:8080)

---

## Architecture

### High-Level Flow

```
┌─────────────┐     ┌──────────────────┐     ┌─────────────────────┐
│  index.html │────▶│ IndexAdvisorController │────▶│ IndexAdvisorService  │
│   (UI)      │     │  (REST API)        │     │  (orchestration)      │
└─────────────┘     └──────────────────┘     └───────────┬───────────┘
       │                       │                         │
       │                       │         ┌───────────────┼───────────────┐
       │                       │         ▼               ▼               │
       │                       │  ┌──────────────┐ ┌──────────────────┐│
       │                       │  │CriteriaParser │ │MongoMetadata     ││
       │                       │  │Service       │ │Service           ││
       │                       │  └──────────────┘ └────────┬─────────┘│
       │                       │                            │          │
       │                       │                            ▼          │
       │                       │                    ┌──────────────┐   │
       │                       │                    │ MongoDB      │   │
       │                       │                    │ (live)       │   │
       │                       │                    └──────────────┘   │
       │                       │                                        │
       ▼                       ▼                                        │
┌──────────────┐       ┌────────────────────────────────────────────────┘
│ app.js       │◀──────│  IndexAdviceResult (JSON)
│ (fetch API)  │       │  - action, recommendedIndex, createIndexCommand
└──────────────┘       │  - parsedShape, redundantIndexes, redAlerts
                       └────────────────────────────────────────────────────
```

### Request Lifecycle

1. **User** selects data source and collection, pastes query criteria (and optionally sort/range), then submits.
2. **IndexAdvisorController** validates the request and delegates to `IndexAdvisorService.analyze()`.
3. **CriteriaParserService** parses criteria, sort, and range into a `QueryShape` (ESR order).
4. **MongoMetadataService** fetches indexes and stats from MongoDB for the chosen collection.
5. **IndexAdvisorService** builds the recommended index, compares with existing indexes, and returns an `IndexAdviceResult`.

---

## Configuration

### Application Properties

| Property | Description | Default |
|----------|-------------|---------|
| `spring.application.name` | Application name | `mongo.db.index.efficiency` |
| `spring.data.<source>.mongodb.uri` | MongoDB connection URI per source | (required) |
| `spring.data.<source>.mongodb.database` | Target database per source | (required) |
| `app.advisor.red-alert-size-mb` | Size threshold (MB) above which an index triggers a red alert | `64` |

### Data Sources

Data sources are registered in `MongoSourceRegistry`, which reads `spring.data.<source>.mongodb.*` properties. Supported sources by default:
- `paperflite`
- `cleverstory`
- `administration`

To add a new source, add the corresponding properties and update `MongoSourceRegistry` to include it.

---

## User Guide

### Web UI Workflow

1. **Data Source** — Choose one of the configured MongoDB data sources.
2. **Collection** — Select a collection from the dropdown. Use "Refresh" to reload collections.
3. **Query Criteria** — Paste your query criteria (Spring `Criteria` or JSON).
4. **Sort Criteria** (optional) — Paste sort specification (JSON or `Sort.by()`).
5. **Range Criteria** (optional) — Specify fields with range operators (CSV or JSON).
6. **Expected Frequency** — Choose `LOW`, `MEDIUM`, or `HIGH` to influence cost-benefit analysis.
7. Click **Generate Optimal Indexing Strategy**.

### Understanding the Result

| Section | Description |
|---------|-------------|
| **Action** | `NO_ACTION`, `EDIT_EXISTING`, or `CREATE_NEW` |
| **Recommended Index** | ESR-ordered list of fields with direction (ASC/DESC) |
| **Create Index Command** | MongoDB `createIndex()` command with `background: true` |
| **Summary** | Human-readable explanation of the recommendation |
| **Cost-Benefit Analysis** | Read benefit score, write amplification, and frequency advice |
| **Parsed ESR Order** | Parsed equality, sort, and range fields |
| **Overlap / Redundancy** | Indexes that are strict prefixes of the recommended index |
| **Red Alerts** | Zero-usage indexes or indexes above size threshold |
| **Existing Indexes** | Table of all indexes with name, fields, unique flag, usage, and size |

---

## API Reference

### Base Path

All endpoints are under `/api/index-advisor`.

### GET `/api/index-advisor/sources`

Returns the list of configured data source names.

**Response:** `200 OK`

```json
["administration", "cleverstory", "paperflite"]
```

---

### GET `/api/index-advisor/{source}/collections`

Returns collections for the given data source.

**Path parameter:** `source` — Data source name (e.g., `paperflite`)

**Response:** `200 OK`

```json
["assets", "users", "documents", ...]
```

**Error:** `400 Bad Request` — Unknown source or connection failure

```json
{"error": "Unknown data source: invalid-source"}
```

---

### POST `/api/index-advisor/analyze`

Analyzes query criteria and returns index recommendations.

**Request body:** `AnalysisRequest` (JSON)

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `dataSource` | string | Yes | Data source name |
| `collectionName` | string | Yes | Collection to analyze |
| `criteria` | string | Yes | Query criteria (Spring `Criteria` or JSON) |
| `sortCriteria` | string | No | Sort specification |
| `rangeCriteria` | string | No | Range fields (CSV or JSON) |
| `expectedFrequency` | string | Yes | `LOW`, `MEDIUM`, or `HIGH` |

**Response:** `200 OK`

```json
{
  "action": "CREATE_NEW",
  "parsedQueryShape": {
    "equalityFields": [{"name": "account.$id", "direction": 1}],
    "sortFields": [{"name": "createdAt", "direction": -1}],
    "rangeFields": [{"name": "updatedAt", "direction": 1}],
    "notes": []
  },
  "recommendedIndex": [
    {"name": "account.$id", "direction": 1},
    {"name": "createdAt", "direction": -1},
    {"name": "updatedAt", "direction": 1}
  ],
  "recommendedCreateIndexCommand": "db.assets.createIndex({ \"account.$id\": 1, \"createdAt\": -1, \"updatedAt\": 1 }, { background: true, name: \"idx_account_$id_createdAt_updatedAt\" })",
  "summary": "Create a new ESR-aligned index [account.$id ASC, createdAt DESC, updatedAt ASC] for this high-frequency query.",
  "costBenefitAnalysis": "Estimated read benefit score: 3.5. Estimated write amplification score: 2.5. High expected frequency makes the read-optimization payoff stronger.",
  "matchedIndexes": [],
  "redundantIndexes": ["account_idx"],
  "redAlerts": ["Index old_idx has zero recorded usage."],
  "existingIndexes": [...]
}
```

**Errors:**
- `400 Bad Request` — Validation failure or runtime error
- Validation errors include field-level messages (e.g., `criteria must not be blank`)

---

## Core Components

### CriteriaParserService

Parses query criteria, sort, and range inputs into a `QueryShape` with ESR-ordered fields.

**Supported inputs:**
- **Criteria:** Spring `Criteria.where("field").is(...).and("field2").gt(...)` or JSON `{"field":"value","field2":{"$gte":"..."}}`
- **Sort:** `Sort.Order.desc("field")` or JSON `{"field": -1}` or CSV `field: desc`
- **Range:** CSV `field1, field2` or JSON `{"field1": {"$gte":"..."}}`

**Operators classified as range:** `gt`, `gte`, `lt`, `lte`, `in`, `nin`, `ne`

---

### IndexAdvisorService

Orchestrates the analysis:

1. Parses the request into a `QueryShape` via `CriteriaParserService`
2. Fetches existing indexes via `MongoMetadataService`
3. Builds the recommended index in ESR order: equality → sort → range
4. Compares recommended vs. existing:
   - **Covers:** Existing index fully matches recommended (action = `NO_ACTION`)
   - **Prefix / Editable:** Existing index is a prefix; can be extended (action = `EDIT_EXISTING`)
   - **Strict prefix:** Redundant; can be retired if extended index is created
5. Builds `createIndex` command, summary, cost-benefit text, and red alerts

---

### MongoMetadataService

Provides live MongoDB metadata:

- `listSources()` — Names of configured data sources
- `listCollections(source)` — Collections in the source database
- `fetchIndexes(source, collection)` — Index definitions plus usage (`$indexStats`) and size (`collStats`)

Creates a temporary `MongoClient` per operation; does not maintain persistent connections.

---

### MongoSourceRegistry

Holds `MongoSourceProperties` (uri, database) for each configured source. Resolves source names to connection details.

---

## ESR Rule

The advisor follows the **Equality–Sort–Range** (ESR) rule for compound index design:

1. **Equality** — Fields used with equality operators (`$eq`, `.is()`) appear first.
2. **Sort** — Fields used in sort or for range-bound scans come next, in the same order/direction as the query.
3. **Range** — Fields used with range operators (`$gt`, `$gte`, `$lt`, `$lte`, `$in`, etc.) appear last.

Order is preserved: equality fields first, then sort fields (with correct ASC/DESC direction), then range fields. This structure allows MongoDB to use the index efficiently for equality filters, sorted reads, and range scans without in-memory sorts.

---

## Input Examples

### Query Criteria — Spring Criteria

```java
Criteria.where("account.$id").is(new ObjectId(assetEntity.getAccount().getId()))
    .and("asset").is(new ObjectId(assetEntity.getId()))
```

### Query Criteria — JSON

```json
{"tenantId": "abc", "status": "ACTIVE", "createdAt": {"$gte": "2026-01-01"}}
```

### Sort Criteria — JSON

```json
{"createdAt": -1, "name": 1}
```

### Sort Criteria — Spring Sort

```java
Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("name"))
```

### Sort Criteria — CSV

```
createdAt: desc, name: asc
```

### Range Criteria — CSV

```
createdAt, lastViewedAt
```

### Range Criteria — JSON

```json
{"createdAt": {"$gte": "2026-01-01"}, "lastViewedAt": {"$lte": "2026-03-19"}}
```

---

## Testing

### Run All Tests

```bash
./gradlew test
```

### Test Structure

- **CriteriaParserServiceTests** — Verifies parsing of Spring `Criteria`, JSON criteria with range operators, and supplemental sort/range inputs.
- **IndexAdvisorServiceTests** — Covers:
  - `NO_ACTION` when an existing index already covers the query shape
  - `EDIT_EXISTING` when a single-field prefix can be extended
  - Correct generation of `createIndex` with `background: true`

### Key Test Cases

| Test | Description |
|------|-------------|
| `parsesSpringCriteriaAndSupplementalSortRangeInputs` | Spring criteria + JSON sort + range field |
| `parsesJsonCriteriaWithRangeOperators` | JSON with `$gte` classified as range |
| `returnsNoActionWhenExistingIndexAlreadyCoversQueryShape` | Matching index → NO_ACTION |
| `returnsEditExistingWhenSingleFieldPrefixCanBeExtended` | Prefix index → EDIT_EXISTING, redundant list populated |

---

## Project Structure

```
mongo.db.index.efficiency/
├── build.gradle
├── settings.gradle
├── gradlew / gradlew.bat
├── DOCUMENTATION.md          # This file
├── README.md
├── src/
│   ├── main/
│   │   ├── java/com/example/mongo/db/index/efficiency/
│   │   │   ├── Application.java
│   │   │   ├── config/
│   │   │   │   ├── MongoSourceProperties.java
│   │   │   │   └── MongoSourceRegistry.java
│   │   │   ├── controller/
│   │   │   │   ├── ApiExceptionHandler.java
│   │   │   │   ├── IndexAdvisorController.java
│   │   │   │   └── PageController.java
│   │   │   ├── model/
│   │   │   │   ├── AnalysisRequest.java
│   │   │   │   ├── FrequencyLevel.java
│   │   │   │   ├── IndexAdviceResult.java
│   │   │   │   ├── IndexField.java
│   │   │   │   ├── IndexMetadata.java
│   │   │   │   ├── QueryShape.java
│   │   │   │   └── SuggestionAction.java
│   │   │   └── service/
│   │   │       ├── CriteriaParserService.java
│   │   │       ├── IndexAdvisorService.java
│   │   │       └── MongoMetadataService.java
│   │   └── resources/
│   │       ├── application.yml
│   │       ├── templates/
│   │       │   └── index.html
│   │       └── static/
│   │           ├── css/
│   │           │   └── app.css
│   │           └── js/
│   │               └── app.js
│   └── test/
│       └── java/com/example/mongo/db/index/efficiency/
│           ├── ApplicationTests.java
│           └── service/
│               ├── CriteriaParserServiceTests.java
│               └── IndexAdvisorServiceTests.java
```

### Module Summary

| Directory | Purpose |
|-----------|---------|
| `config` | MongoSourceRegistry, MongoSourceProperties for multi-source MongoDB |
| `controller` | PageController (UI), IndexAdvisorController (REST), ApiExceptionHandler |
| `model` | Request/response records and enums |
| `service` | CriteriaParserService, IndexAdvisorService, MongoMetadataService |
| `templates` | Thymeleaf HTML |
| `static` | CSS and JavaScript for the UI |
