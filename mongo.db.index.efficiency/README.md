# MongoDB Index Advisor & Auto-Corrector

Spring Boot application with a built-in web UI for analyzing MongoDB query criteria and suggesting ESR-aligned index strategies across the `paperflite`, `cleverstory`, and `administration` databases.

## Features

- Java backend with Spring Boot and Thymeleaf UI
- Multi-source MongoDB support using the provided Paperflite connection config
- Criteria parser for Spring `Criteria.where(...)` snippets and JSON query definitions
- ESR-based recommendation engine with three actions:
  - `NO_ACTION`
  - `EDIT_EXISTING`
  - `CREATE_NEW`
- Prefix overlap detection for potentially redundant indexes
- Red alerts for large or unused indexes
- Cost-benefit summary for read improvement vs write overhead

## Run

1. Ensure Java 21 is installed and available on `PATH`.
2. Start the application:

```bash
./gradlew bootRun
```

3. Open [http://localhost:8080](http://localhost:8080)

## Input Examples

### Query criteria

```java
Criteria.where("account.$id").is(new ObjectId(assetEntity.getAccount().getId()))
    .and("asset").is(new ObjectId(assetEntity.getId()))
```

### Sort criteria

```json
{"createdAt": -1}
```

### Range criteria

```text
updatedAt
```

## Project Structure

- `controller`: page and REST endpoints
- `service`: parser, advisor logic, Mongo metadata access
- `model`: request and response payloads
- `templates/index.html`: UI
- `static/css` and `static/js`: styling and client-side behavior

## Notes

- The generated `createIndex` command includes `background: true` to match the challenge requirement.
- Collection and index metadata are fetched live from MongoDB when you analyze a query.
- Unit tests cover parser and advisor behavior, but you need a local Java runtime to execute them.
