# MongoDB Index Advisor — Complete Presentation Walkthrough

Use this as a line-by-line guide for your demo tomorrow. Each section maps to a slide or talking point.

---

## 1. OPENING (30 seconds)

**"We built a MongoDB Index Advisor for Paperflite SkillForge that helps engineers move from manual query tuning to automated, ESR-aligned index recommendations."**

- **Problem:** Too few indexes → slow reads. Too many → slow writes, more memory.
- **Solution:** A web tool where developers paste query criteria, pick a collection, and get NO_ACTION / EDIT_EXISTING / CREATE_NEW with overlap detection and red alerts.

---

## 2. HIGH-LEVEL ARCHITECTURE (1 minute)

**Flow:** Browser → Spring Boot REST API → Services → MongoDB

```
UI (index.html + app.js)
    ↓ fetch /api/index-advisor/analyze
IndexAdvisorController
    ↓
IndexAdvisorService  ←→  CriteriaParserService
    ↓                      MongoMetadataService
MongoDB (paperflite, cleverstory, administration)
```

---

## 3. APPLICATION ENTRY POINT

**File:** `Application.java`

| Line | Code | What to say |
|------|------|-------------|
| 6 | `@SpringBootApplication` | Marks the main class; enables component scanning and auto-configuration |
| 9–10 | `SpringApplication.run(Application.class, args)` | Bootstrap for embedded Tomcat, Spring MVC, and all beans |
| 11 | `args` | Command-line args passed into `main` (usually none) |

---

## 4. CONFIGURATION

**File:** `build.gradle`

| Lines | Code | What to say |
|-------|------|-------------|
| 3–4 | Spring Boot 4.0.3, dependency management | Standard Spring Boot setup |
| 11–13 | Java 21 toolchain | Project runs on Java 21 |
| 27–30 | spring-boot-starter-* | Web, Mongo, Thymeleaf, Validation — MVC + DB + templates |
| 31 | devtools | Hot reload during development |

**File:** `application.yml`

| Lines | What to say |
|-------|-------------|
| 1–3 | App name and active profile |
| 6–18 | Three MongoDB sources: paperflite, cleverstory, administration — each with uri and database |
| 20–22 | `app.advisor.red-alert-size-mb: 64` — threshold for "red alert" on large indexes |

---

## 5. MODEL LAYER (Records)

**File:** `AnalysisRequest.java` — API input

| Line | Code | What to say |
|------|------|-------------|
| 6–14 | `record AnalysisRequest(...)` | Request payload: data source, collection, criteria, sort, range, frequency |
| 7–9 | `@NotBlank`, `@NotNull` | Jakarta Validation; fields are validated before `analyze()` |
| 10 | `String sortCriteria` | Optional; parsed separately |
| 11 | `String rangeCriteria` | Optional; parsed separately |

**File:** `IndexAdviceResult.java` — API response

| Line | Code | What to say |
|------|------|-------------|
| 5–16 | `record IndexAdviceResult(...)` | Full response: action, parsed shape, recommended index, create command, summary, cost-benefit, matched/redundant indexes, red alerts, existing indexes |

**File:** `IndexField.java` — Single index key

| Line | Code | What to say |
|------|------|-------------|
| 3 | `record IndexField(String name, int direction)` | Field name + 1 (ASC) or -1 (DESC) |
| 5–7 | `directionLabel()` | Maps direction to "ASC" / "DESD" for display |

**File:** `IndexMetadata.java` — Index from MongoDB

| Line | Code | What to say |
|------|------|-------------|
| 5–11 | `record IndexMetadata(...)` | name, fields, unique flag, usage count, size in MB — from `listIndexes`, `$indexStats`, `collStats` |

**File:** `QueryShape.java` — Parsed query structure

| Line | Code | What to say |
|------|------|-------------|
| 5–10 | `record QueryShape(...)` | equalityFields, sortFields, rangeFields, notes — ESR structure from parser |

**File:** `SuggestionAction.java` — Recommendation type

| Line | Code | What to say |
|------|------|-------------|
| 3–7 | `enum SuggestionAction` | NO_ACTION, EDIT_EXISTING, CREATE_NEW — three possible outcomes |

**File:** `FrequencyLevel.java` — Query frequency

| Line | Code | What to say |
|------|------|-------------|
| 3–6 | `enum FrequencyLevel` | LOW, MEDIUM, HIGH |
| 8–14 | `weight()` | Returns 1.0, 2.0, 3.5 — used in cost-benefit analysis |

---

## 6. CONFIG: MongoSourceRegistry

**File:** `MongoSourceRegistry.java`

| Line | Code | What to say |
|------|------|-------------|
| 9 | `@Component` | Spring-managed bean |
| 15–22 | Constructor with `@Value` | Injects `spring.data.<source>.mongodb.uri` and `database` for each source |
| 23–26 | `sources.put(...)` | Stores paperflite, cleverstory, administration in a map |
| 28–30 | `sourceNames()` | Returns configured source names |
| 32–38 | `get(name)` | Returns MongoSourceProperties for a source; throws if unknown |

**File:** `MongoSourceProperties.java`

| Line | Code | What to say |
|------|------|-------------|
| 3 | `record MongoSourceProperties(String uri, String database)` | Simple data holder for connection details |

---

## 7. CONTROLLERS

**File:** `PageController.java`

| Line | Code | What to say |
|------|------|-------------|
| 6 | `@Controller` | MVC controller returning view names |
| 9–11 | `@GetMapping("/")` | Serves `/` and returns `"index"` → Thymeleaf resolves `index.html` |

**File:** `IndexAdvisorController.java`

| Line | Code | What to say |
|------|------|-------------|
| 17–18 | `@RestController`, `@RequestMapping("/api/index-advisor")` | REST API under `/api/index-advisor` |
| 25–30 | Constructor | Injects MongoMetadataService and IndexAdvisorService |
| 33–35 | `GET /sources` | Returns list of data source names |
| 38–45 | `GET /{source}/collections` | Returns collections for that source; catches errors and returns 400 |
| 47–53 | `POST /analyze` | Accepts `AnalysisRequest`, delegates to `indexAdvisorService.analyze()`, returns `IndexAdviceResult` |
| 55–57 | `error()` | Helper to return `{"error": message}` with given status |

**File:** `ApiExceptionHandler.java`

| Line | Code | What to say |
|------|------|-------------|
| 9 | `@RestControllerAdvice` | Global exception handler for REST |
| 12–20 | `handleValidation` | Catches `MethodArgumentNotValidException`, takes first field error, returns `400` with error message |
| 14–17 | Stream over field errors | Maps field name + message to a single error string |

---

## 8. CriteriaParserService — THE PARSER (Core Logic)

**File:** `CriteriaParserService.java`

| Line | Code | What to say |
|------|------|-------------|
| 19–20 | `SPRING_CRITERIA_PATTERN` | Regex for `.where("field")` or `.and("field")` followed by `.is`, `.gt`, etc. |
| 21 | `FIELD_PATTERN` | Matches `"fieldName"` in strings |
| 22–23 | `SORT_ORDER_PATTERN` | Matches `Sort.Order.asc("field")` or `desc("field")` |
| 24–44 | `parse(request)` | Entry point: parses criteria, sort, range into maps; builds QueryShape with ESR order |
| 30–32 | `parseCriteriaText`, `parseSortText`, `parseRangeText` | Three parsing paths |
| 34–36 | Empty check | If nothing parsed, adds a note to review syntax |
| 38–43 | `new QueryShape(...)` | Returns ESR-ordered lists plus notes |
| 46–87 | `parseCriteriaText` | Handles criteria string |
| 57–67 | Spring pattern match | Loops over matcher; `is` → equality, others → range |
| 73–76 | `looksLikeJson` + `parseJsonCriteria` | Fallback for JSON `{"field":"value"}` or `{"field":{"$gte":"..."}}` |
| 78–86 | Fallback | Uses FIELD_PATTERN to extract field names; adds note |
| 89–111 | `parseJsonCriteria` | Parses JSON; fields with `$gt`, `$gte`, etc. → range; else equality |
| 97 | `Document.parse(criteria)` | BSON Document parses MongoDB-style JSON |
| 113–155 | `parseSortText` | Handles sort |
| 118–126 | SORT_ORDER_PATTERN | Spring `Sort.Order.asc/desc` |
| 133–141 | JSON sort | `{"createdAt": -1}` → field + direction |
| 146–154 | CSV fallback | `field: desc, other: asc` |
| 157–181 | `parseRangeText` | JSON or comma-separated field names → range |
| 183–185 | `containsRangeOperator` | Detects `$gt`, `$gte`, `$lt`, `$lte`, `$in`, `$nin`, `$ne` |
| 187–189 | `looksLikeJson` | True if string starts with `{` |
| 191–196 | `normalizeDirection` | Number < 0 → -1; "desc" → -1; else 1 |

---

## 9. MongoMetadataService — LIVE MONGO DATA

**File:** `MongoMetadataService.java`

| Line | Code | What to say |
|------|------|-------------|
| 28–29 | `listSources()` | Returns sorted source names from registry |
| 31–41 | `listCollections(source)` | Gets MongoSourceProperties, creates MongoClient, lists collections, returns sorted names |
| 34 | `try (MongoClient client = ...)` | Try-with-resources closes client after use |
| 43–98 | `fetchIndexes(source, collection)` | Full index metadata for a collection |
| 51–64 | `$indexStats` aggregate | Gets access counts per index; maps name → ops |
| 57–62 | `accesses.get("ops")` | Safely extracts ops; defaults to 0 if missing |
| 66–67 | `collStats` | Gets index sizes from `indexSizes` |
| 70–92 | Loop over `listIndexes()` | For each index: parse key → IndexField list; get size; build IndexMetadata |
| 76 | `keyDocument.entrySet()` | Field name + direction (1 or -1) |
| 79 | `indexSizes.get(name)` | Size in bytes; converted to MB |
| 94–96 | Sort by name | Returns indexes sorted alphabetically |

---

## 10. IndexAdvisorService — THE BRAIN (Core Logic)

**File:** `IndexAdvisorService.java`

| Line | Code | What to say |
|------|------|-------------|
| 25–32 | Constructor | Injects CriteriaParserService, MongoMetadataService, `red-alert-size-mb` |
| 35–74 | `analyze(request)` | Main orchestration |
| 36 | `criteriaParserService.parse(request)` | Parse criteria into QueryShape |
| 37–40 | `mongoMetadataService.fetchIndexes(...)` | Load current indexes from MongoDB |
| 41 | `buildRecommendedIndex(queryShape)` | ESR-ordered list: equality → sort → range |
| 43–46 | `matchedIndexes` | Existing indexes that fully cover recommended |
| 48–51 | `editableIndexes` | Prefix indexes that can be extended |
| 53–57 | `redundantIndexes` | Prefix indexes that become redundant (excl. `_id_`) |
| 58–60 | `action` | matched → NO_ACTION; else editable → EDIT_EXISTING; else CREATE_NEW |
| 62–73 | `new IndexAdviceResult(...)` | Assembles full response |
| 76–82 | `buildRecommendedIndex` | LinkedHashMap preserves order: equality, sort, range |
| 84–104 | `covers()` | Existing has same prefix as recommended; sort directions match in sort section |
| 89–90 | `equalityFieldCount`, `sortFieldCount` | Used to know which indexes are in sort section |
| 98 | `inSortSection` | If index is in sort range, direction must match |
| 106–126 | `isPrefix()` | Existing is strict prefix of recommended; same field order and sort directions |
| 128–130 | `isStrictPrefix` | Same as isPrefix here |
| 132–145 | `buildCreateIndexCommand` | Builds `db.collection.createIndex({...}, {background: true, name: "idx_..."})` |
| 137 | `background: true` | SkillForge requirement — index built in background |
| 147–171 | `buildSummary` | Switch on action; human-readable summary |
| 173–201 | `buildCostBenefitAnalysis` | benefitScore = fields × frequency.weight; writeCostScore = existing + 0.75×recommended; adds overlap message; HIGH vs LOW advice |
| 203–215 | `buildRedAlerts` | Zero-usage indexes (excl. `_id_`); indexes above `redAlertSizeMb` |
| 217–223 | `formatIndex` | `[field1 ASC, field2 DESC]` for display |

---

## 11. UI — HTML

**File:** `index.html`

| Line | Code | What to say |
|------|------|-------------|
| 7 | `href="/css/app.css"` | Stylesheet for dark theme |
| 11–18 | Hero section | SkillForge branding, title, short description |
| 24–64 | Form | Data Source, Collection, Query Criteria, Sort, Range, Expected Frequency, Submit |
| 26 | `select id="dataSource"` | Populated by JS from `/api/index-advisor/sources` |
| 31–34 | Collection dropdown + Refresh | Populated from `/{source}/collections` |
| 40 | `textarea id="criteria"` | Main input for criteria |
| 45, 50 | Sort and range | Optional; placeholders show format |
| 56–59 | Expected Frequency | HIGH, MEDIUM (default), LOW |
| 62 | Submit button | Triggers `handleSubmit` in app.js |
| 66–133 | Results panel | Initially hidden; shown after analysis |
| 69 | `statusPill` | Shows NO_ACTION, EDIT_EXISTING, or CREATE_NEW |
| 75–87 | Summary cards | Action, Recommended Index, Create Index Command |
| 91–98 | Summary and Cost-Benefit | Text blocks |
| 101–113 | Triple grid | Parsed ESR Order, Overlap/Redundancy, Red Alerts |
| 116–131 | Existing Indexes table | Name, Fields, Unique, Usage, Size (MB) |
| 137 | `script src="/js/app.js"` | Client logic |

---

## 12. UI — JavaScript

**File:** `app.js`

| Line | Code | What to say |
|------|------|-------------|
| 1–18 | DOM references | Cache elements for sources, collections, form, results, etc. |
| 20–25 | DOMContentLoaded | Load sources, wire form submit, refresh button, data source change |
| 27–37 | `loadSources()` | Fetch `/sources`, fill Data Source dropdown, then load collections |
| 39–58 | `loadCollections(source)` | Fetch `/{source}/collections`, fill Collection dropdown or show error |
| 60–98 | `handleSubmit` | preventDefault; POST JSON to `/analyze`; on success call `renderResult`, on error `showError` |
| 67–74 | Payload | Matches AnalysisRequest: dataSource, collectionName, criteria, sortCriteria, rangeCriteria, expectedFrequency |
| 77–82 | Fetch config | POST, `Content-Type: application/json`, body = JSON payload |
| 100–129 | `renderResult(result)` | Unhide results; set status pill; fill Action, Recommended Index, Create Command, Summary, Cost-Benefit; render ESR, Redundancy, Red Alerts; build table from existingIndexes |
| 111–117 | `renderList` | Fills `<ul>` with `<li>` items; uses `escapeHtml` |
| 135–139 | `formatFields` | Joins fields as `name (ASC/DESC)`; "None" if empty |
| 142–155 | Error handling | showError/hideError; escapeHtml for XSS safety |

---

## 13. DEMO SCRIPT (3–5 minutes)

1. **Start app** — `./gradlew bootRun`, open http://localhost:8080.
2. **Select source** — Choose `cleverstory`.
3. **Select collection** — e.g. `cleverstory.v2.aliases`.
4. **Paste criteria** — e.g. `Criteria.where("account.$id").is(new ObjectId("...")).and("workspace.$id").is(...).and("url").is("anything")`.
5. **Set frequency** — Low / Medium / High.
6. **Click** — "Generate Optimal Indexing Strategy".
7. **Explain results** — Action, Recommended Index, Create Index Command, Cost-Benefit, Red Alerts, Existing Indexes.

---

## 14. KEY TALKING POINTS

- **ESR rule** — Equality → Sort → Range; enforced in `buildRecommendedIndex` and comparison logic.
- **Prefix overlap** — `isStrictPrefix` finds indexes that a new compound index makes redundant.
- **Red alerts** — Unused indexes and indexes above 64 MB threshold.
- **Safety** — `background: true` in createIndex.
- **Records** — Immutable DTOs; clean, concise.
- **Separation** — Parser, advisor, and metadata in separate services; easy to test and extend.

---

## 15. IF ASKED: TEST FILES

- `CriteriaParserServiceTests` — Spring and JSON parsing, sort/range.
- `IndexAdvisorServiceTests` — NO_ACTION when index covers, EDIT_EXISTING when prefix exists, `background: true` in command.
- `ApplicationTests` — Context loads.

Run: `./gradlew test`

---

Good luck with your presentation.
