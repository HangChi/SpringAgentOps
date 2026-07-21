# MySQL 8.0+ Storage Baseline Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the not-yet-implemented PostgreSQL storage baseline with a consistent MySQL 8.0+ / InnoDB baseline across all current project decisions and specifications.

**Architecture:** Keep the existing modular-monolith, `TraceStore`, `ContentStore`, Flyway, transactional-outbox, and Project-isolation boundaries. Use ordinary InnoDB Trace/Span tables for the MVP so the database can enforce cross-time business-key uniqueness; use composite indexes and bounded retention batches instead of mandatory physical partitioning.

**Tech Stack:** MySQL Community Server 8.0+, InnoDB, `utf8mb4`, JDBC, Spring Data JPA, Flyway, Testcontainers MySQL, Maven, Python contract validation

## Global Constraints

- MySQL Community Server 8.0+ is the only default transactional database; MariaDB behavior is not part of the compatibility promise.
- Trace/Span MVP tables are ordinary InnoDB tables, not physically partitioned tables.
- Preserve `(project_id, trace_id, span_id)` cross-time uniqueness and Project-scoped repository signatures.
- Keep large content behind `ContentStore`; the default implementation remains local files and S3-compatible storage remains optional.
- Keep Flyway as the only production Schema change mechanism; do not add ORM auto-DDL.
- Keep `SELECT ... FOR UPDATE SKIP LOCKED` for queue-like worker claims and require row-based replication when MySQL replication is enabled.
- Do not add database dependencies to the current SDK or Spring Boot Starter modules.
- Do not modify or stage unrelated user files.

---

### Task 1: Replace the storage ADR and project overview

**Files:**
- Create: `adr/0003-mysql-first-trace-store.md`
- Delete: `adr/0003-postgresql-first-trace-store.md`
- Modify: `adr/README.md`
- Modify: `adr/0004-transactional-outbox.md`
- Modify: `README.md`
- Modify: `docs/README.md`

**Interfaces:**
- Consumes: Approved decision in `docs/superpowers/specs/2026-07-21-mysql-storage-baseline-design.md`.
- Produces: ADR-0003 as the canonical MySQL storage decision and project-level navigation that later tasks reference.

- [ ] **Step 1: Rewrite ADR-0003 without changing its identity or accepted status**

  Replace the old ADR file with `adr/0003-mysql-first-trace-store.md`. Preserve ADR number, date, accepted status, and `TraceStore`/`ContentStore` boundaries. State exactly:

  - MySQL Community Server 8.0+ with InnoDB and `utf8mb4` is the MVP transactional store.
  - Trace/Span use ordinary tables with Project/time indexes and database unique constraints.
  - Physical time partitioning is deferred because MySQL requires every unique key to contain the partition key, which conflicts with cross-time span uniqueness.
  - Bounded retention batches replace partition-drop cleanup for the MVP.
  - PostgreSQL, split identity/data partition tables, and ClickHouse are rejected alternatives for the current baseline.
  - A benchmark-backed ADR is required before changing the storage strategy.

- [ ] **Step 2: Update overview documents and ADR-0004**

  Apply these semantic replacements:

  - `README.md`: change the vertical slice and storage stack to `MySQL 8.0+`.
  - `adr/README.md`: point ADR-0003 to `0003-mysql-first-trace-store.md` and describe the MySQL-first ordinary-table decision.
  - `adr/0004-transactional-outbox.md`: commit business state and Outbox in one InnoDB transaction; add `FOR UPDATE SKIP LOCKED`, bounded lease/retry behavior, and row-based replication when replication is used.
  - `docs/README.md`: describe Feature 004 as MySQL TraceStore, ContentStore, concurrency idempotency, and bounded retention cleanup.

- [ ] **Step 3: Verify project-level wording and links**

  Run:

  ```powershell
  rg -n "PostgreSQL|Postgres|0003-postgresql" README.md adr docs/README.md
  Test-Path adr/0003-mysql-first-trace-store.md
  Test-Path adr/0003-postgresql-first-trace-store.md
  ```

  Expected: the first command reports only intentional PostgreSQL alternative/history text inside the new ADR; the two `Test-Path` results are `True` and `False`.

- [ ] **Step 4: Commit the coherent ADR slice**

  ```powershell
  git add -- README.md adr/README.md adr/0003-mysql-first-trace-store.md adr/0003-postgresql-first-trace-store.md adr/0004-transactional-outbox.md docs/README.md
  git commit -m "Adopt MySQL storage baseline"
  ```

### Task 2: Align platform architecture, product requirements, and security model

**Files:**
- Modify: `specs/000-platform/architecture.md`
- Modify: `specs/000-platform/prd.md`
- Modify: `specs/000-platform/spec.md`
- Modify: `specs/000-platform/threat-model.md`
- Modify: `specs/001-trace-event-contract/checklists/architecture.md`

**Interfaces:**
- Consumes: ADR-0003 from Task 1.
- Produces: The platform-wide database topology, storage rules, operational risks, and ADR references used by Feature specifications.

- [ ] **Step 1: Update platform topology and technology names**

  Replace PostgreSQL nodes and labels with `MySQL 8.0+`/`MySQL`. Change `PostgreSqlTraceStore` to `MySqlTraceStore` and the ADR tree entry to `0003-mysql-first-trace-store.md`. Keep JDBC, JPA, Flyway, ContentStore, Outbox, and local-file storage unchanged.

- [ ] **Step 2: Replace physical-partition requirements with MySQL index and retention requirements**

  In platform architecture, PRD, and specification documents, replace mandatory partition wording with these invariants:

  - ordinary InnoDB Trace/Span tables;
  - composite access paths beginning with `project_id` and including the relevant time/business identifiers;
  - bounded queries with Project and time-range predicates;
  - bounded batch retention with retryable progress;
  - benchmark/SLO evidence and a new ADR before physical partitioning, archival, or ClickHouse.

  Update the platform risk from “PostgreSQL may face pressure” to “ordinary MySQL Trace/Span tables may face table-size, index, and cleanup pressure,” with monitoring and exit criteria.

- [ ] **Step 3: Update security and architecture checklist context**

  Change the threat-model database node to MySQL while preserving the JDBC trust boundary and all Project-isolation threats. Change the 001 architecture checklist label from `PostgreSQL-first TraceStore` to `MySQL-first TraceStore`; keep ADR-0003 accepted.

- [ ] **Step 4: Verify platform consistency**

  Run:

  ```powershell
  rg -n "PostgreSQL|Postgres|PostgreSql|0003-postgresql|分区表|按时间分区" specs/000-platform specs/001-trace-event-contract/checklists/architecture.md
  rg -n "MySQL|MySqlTraceStore|有界批|复合索引|0003-mysql" specs/000-platform specs/001-trace-event-contract/checklists/architecture.md
  ```

  Expected: the first command has no matches; the second shows the updated topology, implementation example, capacity strategy, and checklist.

- [ ] **Step 5: Commit platform documentation**

  ```powershell
  git add -- specs/000-platform/architecture.md specs/000-platform/prd.md specs/000-platform/spec.md specs/000-platform/threat-model.md specs/001-trace-event-contract/checklists/architecture.md
  git commit -m "Align platform specs with MySQL"
  ```

### Task 3: Rewrite Trace Storage for ordinary InnoDB tables

**Files:**
- Modify: `specs/004-trace-storage/spec.md`
- Modify: `specs/004-trace-storage/plan.md`
- Modify: `specs/004-trace-storage/tasks.md`
- Modify: `specs/004-trace-storage/quickstart.md`
- Modify: `specs/004-trace-storage/traceability.md`
- Modify: `specs/004-trace-storage/clarification.md`
- Modify: `specs/004-trace-storage/data-model.md`
- Modify: `specs/004-trace-storage/checklists/readiness.md`

**Interfaces:**
- Consumes: Platform storage invariants from Task 2.
- Produces: Implementation-ready behavioral requirements for the future MySQL TraceStore adapter and migrations.

- [ ] **Step 1: Rewrite storage requirements and acceptance scenarios**

  Make Feature 004 explicitly MySQL-first. Replace `FR-TS-007` with an ordinary-InnoDB-table requirement covering `utf8mb4`, precise ID/digest comparison, Project/time composite indexes, safe empty/upgrade Flyway migrations, and no physical partitioning in MVP. Replace the partition-routing acceptance scenario with index-plan and bounded-retention verification. Require MySQL integration tests for completion.

- [ ] **Step 2: Rewrite the technical plan and data model**

  Define the write transaction as:

  ```text
  validate redacted marker
  -> stage content
  -> InnoDB transaction: insert immutable trace/span + content reference + outbox
  -> on duplicate key: read existing digest and return DUPLICATE or SPAN_CONFLICT
  -> commit
  -> finalize content object
  ```

  Keep `trace`, `span`, `request_idempotency`, `content_reference`, and `retention_job` as table-level drafts. Change `RetentionJob` work units from partition/object batches to row-cursor/object batches. State that identifiers and digests need binary types or explicit binary collations.

- [ ] **Step 3: Rewrite tasks, traceability, readiness, and quickstart**

  - T010: fresh MySQL migration and first write.
  - T080: composite-index query-plan, bounded retention, and migration-upgrade tests.
  - Traceability FR-TS-007: Flyway/index/retention tests.
  - Quickstart: Testcontainers MySQL, Flyway, duplicate/conflict behavior, bounded retention, preserved evaluation summary.
  - Readiness: retain pending Flyway Schema validation without claiming a completed database implementation.
  - Clarification: object storage and MySQL have no distributed transaction; keep stage/commit/finalize compensation.

- [ ] **Step 4: Verify Trace Storage semantics**

  Run:

  ```powershell
  rg -n "PostgreSQL|Postgres|partition routing|partitions/migration|分区表|按时间分区" specs/004-trace-storage
  rg -n "MySQL|InnoDB|复合索引|有界|DUPLICATE|SPAN_CONFLICT|Testcontainers" specs/004-trace-storage
  ```

  Expected: the first command has no matches; the second shows MySQL migration, uniqueness, index, retention, and test coverage across the Feature artifacts.

- [ ] **Step 5: Commit Trace Storage changes**

  ```powershell
  git add -- specs/004-trace-storage
  git commit -m "Redesign trace storage for MySQL"
  ```

### Task 4: Align dependent Feature specifications

**Files:**
- Modify: `specs/002-spring-boot-starter/spec.md`
- Modify: `specs/003-trace-ingestion/spec.md`
- Modify: `specs/005-trace-query-api/spec.md`
- Modify: `specs/007-dataset-management/plan.md`
- Modify: `specs/007-dataset-management/spec.md`
- Modify: `specs/008-evaluation-runner/plan.md`
- Modify: `specs/015-open-source-documentation/plan.md`

**Interfaces:**
- Consumes: MySQL storage and concurrency rules from Tasks 1–3.
- Produces: Consistent boundaries and integration-test expectations for every Feature that names the database.

- [ ] **Step 1: Update database names without expanding Feature scope**

  - Starter remains database-free; its non-goals name MySQL instead of PostgreSQL.
  - Ingestion remains Schema-independent and delegates persistence to the storage port.
  - Trace Query uses MySQL Testcontainers with authorization fakes.
  - Dataset uses InnoDB transactions and MySQL HTTP integration tests.
  - Open-source Compose contains the app, MySQL, and local ContentStore.

- [ ] **Step 2: Make Evaluation worker locking explicit**

  In `specs/008-evaluation-runner/plan.md`, use MySQL/InnoDB plus ADR-0004. Claim cases with `SELECT ... FOR UPDATE SKIP LOCKED` or a proven equivalent atomic lease, retain attempt keys, and state the row-based-replication requirement when replication is enabled.

- [ ] **Step 3: Verify dependent Feature boundaries**

  Run:

  ```powershell
  rg -n "PostgreSQL|Postgres|PostgreSql" specs/002-spring-boot-starter specs/003-trace-ingestion specs/005-trace-query-api specs/007-dataset-management specs/008-evaluation-runner specs/015-open-source-documentation
  rg -n "MySQL|InnoDB|SKIP LOCKED|row-based" specs/002-spring-boot-starter specs/003-trace-ingestion specs/005-trace-query-api specs/007-dataset-management specs/008-evaluation-runner specs/015-open-source-documentation
  ```

  Expected: the first command has no matches; the second shows MySQL only where the Feature boundary legitimately depends on the storage technology.

- [ ] **Step 4: Commit dependent Feature updates**

  ```powershell
  git add -- specs/002-spring-boot-starter/spec.md specs/003-trace-ingestion/spec.md specs/005-trace-query-api/spec.md specs/007-dataset-management/plan.md specs/007-dataset-management/spec.md specs/008-evaluation-runner/plan.md specs/015-open-source-documentation/plan.md
  git commit -m "Update feature specs for MySQL"
  ```

### Task 5: Run repository-wide consistency and regression verification

**Files:**
- Modify only if verification finds a missed current-baseline reference.

**Interfaces:**
- Consumes: All documentation changes from Tasks 1–4.
- Produces: Evidence that MySQL is the sole current baseline and existing executable contracts remain green.

- [ ] **Step 1: Scan all tracked project content**

  Run:

  ```powershell
  rg -n -i "postgresql|postgres|jdbc:postgresql|postgresqltrace|0003-postgresql" -g "!target" .
  ```

  Expected: matches exist only in `docs/superpowers/specs/2026-07-21-mysql-storage-baseline-design.md`, the implementation plan, and the rejected-alternative/history section of ADR-0003. Every other match must be corrected.

- [ ] **Step 2: Scan partition and MySQL invariants**

  Run:

  ```powershell
  rg -n -i "分区表|按时间分区|partition routing|partitions/migration" -g "!target" .
  rg -n "MySQL 8\.0\+|InnoDB|MySqlTraceStore|SKIP LOCKED|有界批" README.md adr docs specs
  ```

  Expected: old mandatory-partition wording appears only in design history/alternatives; MySQL, InnoDB, worker locking, and bounded-retention requirements appear in their intended documents.

- [ ] **Step 3: Run contract validation**

  Run:

  ```powershell
  .\.venv\Scripts\python tools\contract-validation\validate_contracts.py
  ```

  Expected: all contract, semantic case, OpenAPI, and repository-link validations pass. If `.venv` is unavailable, use an already-installed Python environment containing `tools/contract-validation/requirements.txt`; do not modify project dependencies merely to validate documentation.

- [ ] **Step 4: Run Maven regression tests**

  Run:

  ```powershell
  .\mvnw.cmd test
  ```

  Expected: Maven exits with `BUILD SUCCESS`; current SDK/Starter modules still have no JDBC, JPA, Flyway, or database-driver runtime dependency.

- [ ] **Step 5: Review the final diff and commit any verification fixes**

  Run:

  ```powershell
  git diff --check
  git status --short
  git log -5 --oneline
  ```

  Expected: no whitespace errors; only the implementation plan may remain uncommitted if it was intentionally kept separate; unrelated user files remain untouched. If verification required fixes, stage only those exact files and commit with `git commit -m "Complete MySQL documentation migration"`.
