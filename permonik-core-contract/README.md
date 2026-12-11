# Core Export Contract

`permonik/core/v1/core_export.proto` is the internal read-only boundary between
`permonik-api` (server) and `permonik-export-api` (caller). Data flows
from core to export; RPC requests flow in the opposite direction. This module
contains generated Java messages and gRPC stubs usable from both Java and Kotlin.
It has no Spring runtime, transport, handlers, client beans, Solr access or domain
calculations. The HTTP contract is implemented by the export service; barcode lookup
is intentionally kept in the public integration repository rather than added as an
internal core RPC.

## Build and Spring Integration

From the repository root:

```sh
./gradlew :permonik-core-contract:build
./gradlew :permonik-api:compileJava :permonik-export-api:compileKotlin
```

The protobuf Gradle plugin generates sources under `build/generated/sources/proto/main`
and automatically includes them in Java compilation. The ordinary library JAR
contains the messages, stubs and `.proto` resource; generated files are not committed.
The protobuf Gradle plugin version is centralized in the root `build.gradle`.
The contract imports `SpringBootPlugin.BOM_COORDINATES` using Spring's dependency
management plugin, without applying the Boot application plugin or adding Spring
runtime dependencies. Runtime dependencies are versionless; `protoc` and
`protoc-gen-grpc-java` use the imported BOM's `protobuf-java.version` and
`grpc-java.version` properties directly. No separately pinned gRPC BOM is needed.

Verified against the official [Spring Boot 4.1 gRPC documentation](https://docs.spring.io/spring-boot/4.1/reference/io/grpc.html)
and [Boot 4.1.1 BOM](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.1.1/spring-boot-dependencies-4.1.1.pom):
Boot 4.1.1 manages Spring gRPC 1.1.1, gRPC Java 1.83.1 and protobuf 4.35.1.
Dependency resolution and clean generation verified these versions with protobuf
Gradle plugin 0.9.6.
Do not select an older community starter or add a separate Spring gRPC BOM override.

Core now includes `org.springframework.boot:spring-boot-starter-grpc-server` and
export includes `org.springframework.boot:spring-boot-starter-grpc-client`, both
resolved to 4.1.1 by existing Boot dependency management. Neither starter belongs
in this contract-only library. `CoreExportGrpcService` implements
`BatchGetVolumeContents`, `SearchReplacementVolumes`, `QueryPlanningVolumes`,
`BatchGetPlanningSpecimens` and `QueryPlanningFacets`; other RPCs are denied by the global
`CoreExportSecurityConfiguration` native Spring gRPC security chain, including for authenticated callers.
Reflection and health services are explicitly disabled. Netty listens on 9090,
separate from HTTP 8080; servlet gRPC is disabled and Compose does not publish 9090.

The handler uses `ReferenceDataService` and `SpecimenService`, with private wire-conversion methods.
The full content RPC loads complete active volumes and cursor-paged specimens
(1000 records/page, ID ascending), without existence filtering or field projections.
Planning uses separate projections, never the full content read. Core does not
run any fill-index calculation. Owner labels come from the required
denormalized volume fields, just like mutation names, not an optional active-owner
join. They reflect stored metadata; no separate guarantee of current reference names
or referential integrity is made, including when an owner has been deleted.

`CoreVolumeClient` uses Boot's managed named `core` channel and Spring's
`BearerTokenAuthenticationInterceptor`. Its target is mandatory. Calls get a fresh
10-second deadline; there are no application retries or automatic batch splitting.
The client maps every field to pure `StoredVolumeSnapshot`/`StoredSpecimenSnapshot`
values without protobuf or Spring dependencies. These retain raw required flags,
exact instants, unknown codes, list order and duplicate damage/page values.
These data classes live beside the client, not in the calculation package. Reusing
`VolumeSnapshot` would lose timestamp precision, metadata, unknown mark types and
duplicate damage codes.

`VolumeCalculationService` connects this client to the pure replacement calculator
for a primary volume and explicit replacement IDs in priority order. It splits reads
into batches of at most 20; a failed read fails the entire calculation, without partial
results. Separate batches are not a transactional snapshot of Solr.
Boundary conversion uses UTC calendar days, retains raw flags/page lists, and treats
damage codes as a set for calculation. Unsupported mutation-mark types fail explicitly
rather than changing matching semantics. The result contains recorded coverage and
data warnings, not a certified ideal-list coverage. This internal service performs no
end-user authorization; export HTTP entry points require the global `TEMPLATE_MANAGE` permission, not an owner check.
Its `findReplacementCandidates` operation drains the metadata stream, excludes selected
source IDs, loads candidate contents and invokes the existing `evaluateCandidates`
calculation once. Candidates are ranked against the same prioritized baseline, not
independently against the untouched primary volume. Failures propagate rather than
returning an incomplete ranking.
The client never generates missing issues or certifies historical completeness. Mock endpoints do not use this
client and remain unchanged. Jib/Distroless settings remain unchanged.

### Internal Service Authentication

This is an explicitly trusted, cross-owner service read, not a delegated user
operation. Both services require the same `CORE_EXPORT_GRPC_TOKEN`: exactly 64 random
hexadecimal characters, generated locally with `openssl rand -hex 32`. There is no
fallback credential. `.env.example` has a blank entry; never commit the populated
`.env`, log the token or pass it to the gateway/frontend. Compose supplies it only
to core and export. Rotate it by replacing the value in both services and applying
the configuration together; old and new tokens are not accepted simultaneously.

The client sends `authorization: Bearer <token>`, parsed by Spring's standard bearer
extractor. The global server interceptor uses `MessageDigest.isEqual` and permits only
the exact batch, replacement-search and planning methods. Missing, wrong or user-JWT credentials return `UNAUTHENTICATED`;
other declared RPCs with valid credentials return `PERMISSION_DENIED`. There is no
service JWT issuer, audience or user-role claim here. Existing audience-specific
HTTP JWT security is unchanged and its tokens are not service credentials.

This deployment uses **plaintext on the trusted internal Compose network**. The
token authenticates the caller but does not encrypt traffic or authenticate the
server. Network access must remain restricted to trusted services; do not publish
or publicly route this port. TLS and other deployment platforms are not configured
by this change. No token is ever placed in a URL.

Trusted core source reads intentionally span owners. Export/template HTTP handlers
enforce the single global `TEMPLATE_MANAGE` permission, without primary-owner checks.
This user authorization is separate from RPC service authentication.
This service credential must never be treated as an end-user permission grant.

### Configuration and Verification

| Setting | Meaning |
| --- | --- |
| `CORE_EXPORT_GRPC_TOKEN` | Mandatory shared credential in core and export only. |
| `CORE_EXPORT_GRPC_TARGET` | Mandatory export target; Compose sets `static://permonik-api:9090`. Standalone callers must explicitly supply their reachable target. |
| `permonik.core-export.grpc.deadline` | Export per-call timeout, 10s by default; positive and at most 5 minutes. |
| `permonik.core-export.grpc.max-response-bytes` | Core per-message protobuf budget, 4194304 bytes by default; not a total stream limit. |
| `spring.grpc.client.channel.core.inbound.message.max-size` | Export receive limit, 4MB by default; align with the server if increased. |

`BatchGetVolumeContents` uses native gRPC server streaming: one metadata message per
volume in request order, then one message per specimen with its `volume_id`.
Each message fits the configured budget, including its protobuf envelope. The batch
and an individual volume's total specimen contents may exceed that budget. A single
indivisible metadata record or specimen that cannot fit still fails with
`RESOURCE_EXHAUSTED`. The server sends records with `StreamObserver.onNext`, ends
successful reads with `onCompleted` and failures with `onError`. The generated blocking
stub returns an iterator; only successful exhaustion permits returning assembled
snapshots. There is no application-level completion marker or custom send scheduler.
The client cancels rejected streams through the standard gRPC context.
There are no failed-request retries or adaptive batch splitting.
Core and export must be deployed together for this unary-to-streaming contract change.
Cursor exhaustion and result counts are checked; partial or incomplete Solr
responses fail with `UNAVAILABLE`, not `NOT_FOUND` or an empty list. Malformed source
periodicity/timestamps fail visibly with `INTERNAL`. Cross-core transactional or
immutable snapshot guarantees are not provided.

The export adapter rejects invalid caller batches locally with
`IllegalArgumentException`. Remote failures retain native gRPC statuses rather than
a parallel exception hierarchy. Missing/reordered volume responses, duplicate/blank
specimen IDs, absent required fields (including nested owner/name/mark members),
and invalid timestamps produce `DATA_LOSS`. Missing required stored fields also
fail on the server with `DATA_LOSS` and the Solr field name. Future HTTP handlers own
safe HTTP translation; no new global HTTP behavior is installed on mocks.

Run the Docker-free boundary verification and export/contract tests with:

```sh
./gradlew :permonik-api:test --tests '*CoreVolumeGrpcIntegrationTest'
./gradlew :permonik-export-api:test :permonik-core-contract:build
./gradlew :permonik-api:bootJar :permonik-export-api:bootJar
```

`CoreVolumeGrpcIntegrationTest` lives in the normal core `src/test/java` tree. Its
non-transitive export-project dependency plus explicit Kotlin/gRPC test dependencies
keep export's JDBC/Liquibase runtime out of core test contexts, without disabling
their auto-configuration. It starts actual Boot-managed gRPC servers, runs
authenticated generated stubs and the export adapter in-process and over loopback,
and mocks only Solr at the read boundary. It checks auth denial (including signed
user JWTs), method denial, ordered complete cursor reads, optional/unknown source data,
required-field rejection on both sides, zero versus absent page counts,
whole-batch errors, response limits and deadlines. Test credentials are ephemeral.
Boot 4.1.1 requires a test-only virtual-target customizer for named in-process
channels; the production Netty named channel uses Boot's normal target resolution.
These tests do not verify a live Solr schema, deployment networking or a running
Compose stack. Existing Solr integration tests require Docker and are separate.

It runs with the standard `test` and `check` tasks and is not packaged in the
application JAR. There is no separate gRPC source set or test task.

The shared development image copies this module. Compose synchronizes it (excluding
build output) and restarts services, so Gradle regenerates/recompiles the library.
The gateway has no dependency on the contract but configures the same root build.
Alpine requires `gcompat` for the Maven-distributed native code generators.

## RPC Semantics

Batch reads, replacement search and planning are implemented. Public integration resolves
the requested barcode against finalized PostgreSQL template snapshots, so the core/export
boundary does not expose a separate barcode-to-volume-ID RPC.
All IDs are opaque nonblank strings, not parsed integers. All reads exclude soft
deletes. References are server-owned; callers cannot provide authoritative volume,
owner or specimen data. No RPC accepts arbitrary Solr queries or field masks.

| RPC | Purpose and result |
| --- | --- |
| `BatchGetVolumeContents` | Load 1..20 distinct volume IDs, including a single primary ID. Return complete metadata and all stored non-deleted specimens in request volume order. Missing or deleted IDs fail the entire RPC with `NOT_FOUND`; no silent omission or partial success. |
| `SearchReplacementVolumes` | Load the primary by ID, exclude it, and require equal metatitle and inclusive overlap. Optionally require the same owner and an existing specimen matching the explicitly selected variant. Stream volume metadata, never scores. |
| `QueryPlanningVolumes` | Filter by exact metatitle ID and optional inclusive calendar-year overlap bounds. An active variant filter requires an existing specimen matching all selected criteria. No owner filter. Stream just the volume ID, barcode, owner ID and shorthand, and date bounds. |
| `BatchGetPlanningSpecimens` | For 1..20 active volume IDs, stream only existing or explicitly missing specimens, with IDs, recorded variants, existence flags, page count and defects. Missing or deleted volume IDs fail with `NOT_FOUND`. |
| `QueryPlanningFacets` | Count distinct matching volumes per specimen variant under the opposite facet selection and the same volume date bounds. |

Batch reads deliberately replace separate primary-volume, owner-lookup and
single-volume-content APIs. `Volume.owner` includes ID, name, shorthand and sigla;
`Volume.mutation_name` carries all three locales without a transport locale option.
Owner data is required stored denormalized metadata, not caller input. A missing
required owner field is invalid data, not a nullable reference or an invented label.
No separate ideal-list, fill-index or generic reference-data RPC is justified yet.

### Replacement Search

Metatitle equality and time overlap cannot be disabled. The owner filter compares
the primary and candidate volume owners. The optional mutation ID and edition
are explicit choices; they must match **the same existing, non-deleted specimen**
in the candidate. The primary volume's header is not a fallback. The edition
uses the same rules as planning below.

Date comparisons use UTC calendar days (see below). Both stored boundaries are required:

```text
candidate.from <= primary.to AND candidate.to >= primary.from
```

A missing boundary is invalid source data, not an unbounded interval. An inverted
interval is invalid source data, not something to repair silently.

Search intentionally does not accept issues, source priorities or previously
computed indexes: core cannot rank a projected combined volume. Export drains all
streamed metadata, excludes already selected internal IDs, batch-loads contents and evaluates
each remaining candidate against the primary plus prior sources in priority order.
Only then does it sort by `dependentFillIndex` descending and volume ID ascending.
Specimen-level natural-number/attachment matching and ambiguity detection remain
in export. Ranking, fill-index preview and template generation use the same
variant for primary and source specimens. Template creation still retains the
other primary specimens and includes the recorded identity of calculated replacements.

In the export REST API, `replacementSourcesParameters.mutation` is now an object
with `id` and `mutationalEdition` an object with `type` and optional `mark`.
Null means unrestricted. `GET /api/export/volume/{volumeId}/template/replacement-variants`
lists the primary volume's observed options. `replacement-candidates` returns a
`source` plus `matchingSpecimens` and `existingSpecimens` for each candidate;
`fill-index` accepts the same replacement source parameters. The optional
`sourceSpecimen` on a generated replacement is absent when no actual source
specimen was recorded, rather than copied from the candidate volume's header.

### Planning Filter

Both planning REST endpoints require numeric year bounds in `1–9999`, in
ascending order. The internal `QueryPlanningVolumes` RPC still allows missing bounds.

Absent mutation ID means no filter; a present blank ID is invalid. An absent
`mutational_edition` means no filter. A nonblank mark is matched exactly, with an
optional `MARK` or `NUMBER` type constraint. An absent mark requires
`UNMARKED` (explicitly unmarked edition, matched by type alone) or `NONE`
(`MARK` with a missing or empty stored mark, meaning no mutational edition).
Description never participates. At the REST boundary, use `null` or omit the
field for no edition filter; an empty object returns HTTP 400. Invalid gRPC
filter combinations return `INVALID_ARGUMENT`.

`QueryPlanningFacets` uses the same volume overlap filters and requires both year
bounds. A single Solr request over existing specimens counts each eligible volume
once per bucket. Mutation counts apply the
selected edition, and edition counts apply the selected mutation. Editions are
distinguished by the same type and mark rules as the planning results.
Mutation buckets include the localized names already stored on the matching
specimens. If stored names differ, the most frequent value per language is used.
Core returns no volume or specimen records and rejects partial counts.

Export drains the volume metadata query and loads projected specimen facts in batches
of up to 20 volumes. A batch is released after calculating its results; the full
template snapshots are never fetched or persisted by planning. Export computes each volume's
recorded fill index for the selected specimen variant (or the whole volume when
unrestricted). It does not infer a variant for missing numbers. The observed
matched/total counts both count existing specimens and are not the coverage index.
Export groups by owner and every selected UTC calendar year the stored date range
overlaps, clipping the inclusive month range to each row's year. The page total
always describes the whole volume. Core neither sums indexes nor returns a
combined index. Public planning exposes the stored `Volume.barCode` as `barCode`;
it is not a specimen number, first/last issue number, signature or computed ordinal.

### Streaming and Completeness

Both volume queries use native server streaming and send one volume per message in
ascending unique volume ID order (`GrpcVolume` for replacement search and
`GrpcPlanningVolume` for planning). Requests contain only search criteria; there is
no gRPC page size, continuation token or page envelope. Core traverses Solr cursor
pages of 100 records internally and checks cursor progress and incomplete responses.
Each outgoing metadata record is checked against the per-message size limit.
Export drains the generated iterator and accepts results only after successful RPC
completion; a failure after some records never becomes partial planning or ranking.
The configured deadline covers the whole RPC, including internal cursor traversal.
The client cancels rejected streams. Solr traversal is not an immutable snapshot.

The full content RPC returns all stored specimens within each volume; the planning
batch returns only existing or explicitly missing specimens. Both traverse specimens
in ascending specimen ID order;
export applies presentation ordering from volume metadata and specimen identity.
Do not reuse the existing `rows=100000` read without checking completeness. Batch
size bounds the ID query, not the total byte size. The content stream sends individual
records without truncation or repeated Solr reads. An indivisible record
that exceeds the per-message budget fails with `RESOURCE_EXHAUSTED`.
There is no fabricated Solr revision, cross-core transaction or snapshot guarantee.

## Source Data and the Ideal List Gap

Stored-field nullability comes from the current volume, specimen and owner
`managed-schema.xml` files. Unannotated mutable Java beans do not override the schemas,
and speculative historical sparsity is not a reason to weaken the validated model.
The contract's field selection was derived from `Volume`, `VolumeDTO`, `VolumePeriodicityDTO`, `Owner`,
`Specimen`, their services, export `VolumeSnapshot`/`SpecimenSnapshot` and sections
3, 5, 6 and 7 of `../exportni-modul-backend.md`.

`SpecimenService.getSpecimensForVolumeDetail` reads stored records. With `onlyPublic`
it filters `numExists=true OR numMissing=true`; without that option it returns all
non-deleted records. `getSpecimensForVolumeOverviewStats` uses the same existence
predicate for its list. Neither calculates a theoretical ideal publication schedule.
The frontend has generation logic in `useGenerateVolume.ts`, not a core service.

`GrpcVolumeContents.specimens` therefore means **stored records**, not a promised
complete theoretical ideal list. Both flags are required, including explicit false
values. For calculations, the existing expected-list
projection is records where either flag is true. Valid template items require exactly
one true flag; both true is inconsistent and both false is not an expected item.
The transport does not coerce missing flags into false or infer existence from a
damage code. Absent flags or attachment type are rejected before snapshot construction.

Whether the stored expected records fully represent the desired ideal list still
needs confirmation for production generation. If missing records must be derived
from periodicity/date bounds, core needs a separately agreed algorithm and stable
identity rules. This change does not invent that algorithm, synthesize IDs or label
stored data as calculated ideal data. This gap does not block a raw-data contract.

## Presence, Codes and Dates

- Proto3 `optional` also preserves presence for required-field validation; it does
  not imply Kotlin nullability. Missing, false, zero and empty string are not interchangeable.
- Required volume metadata: ID, barcode, date bounds, metatitle ID/name, mutation
  ID/all localized names, mutation-mark type, all owner fields, year, first/last
  number, attachment sort, periodicity, created and created-by. Optional: subname,
  signature, note, mutation-mark text/description, updated and updated-by.
- Required specimen metadata: ID, publication date, attachment flag, edition and
  mutation IDs, mutation-mark type, existence/missing flags and page count. Optional:
   number, attachment number, name, subname, note and mutation-mark text/description.
   Source specimen notes prefill new template item notes; regeneration preserves
   existing template notes, including user edits and deliberate clearing.
- Message fields have native presence. Required timestamps, owner, localized name,
  mutation mark and periodicity must be present. Empty periodicity is valid; missing
   or malformed JSON is not an empty schedule. Periodicity entries require all seven
   members per the frontend contract, confirmed by a full local data audit on
   2026-09-11 (1,469 volumes / 11,234 entries, none missing or null). Both gRPC
   boundaries validate their presence; false flags, zero page counts and empty text
   remain valid. Solr itself does not enforce this nested JSON structure.
- `pages_count=0` is a present stored value, never absence. Calculations retain the
  existing nonpositive-count warning and omit ratios that require a positive count.
  The nullable page-normalization bound is a derived calculation value, not nullable
  stored page count.
- Existing REST getters normalize some null strings/lists to empty. Internal mapping
  uses explicit raw text accessors so absent source text is not normalized. Existing
  REST getter behavior is unchanged.
- Damage/page lists follow core's existing null-to-empty collection semantics.
  Page lists retain invalid numbers and duplicates for calculation warnings; transport
  does not normalize, sort, deduplicate or discard their contents.
- `damage_types` contains exact `permonik-domain` `SpecimenDamageType.code` values:
  `OK`, `ChCC`, `ChS`, `PP`, `Deg`, `ChPag`, `ChCis`, `ChSv`, `Cz`, `NS`, `CzV`,
  `ChDatum`. Preserve unknown strings losslessly and let export issue warnings.
  No protobuf damage enum or parallel damage vocabulary is introduced.
- Mutation-mark types and attachment-sort values are source strings so unknown
  historical values survive transport. Requests, unlike source data, validate their
  accepted filter values. Unknown types must not silently become a known enum value.
- Every `Timestamp` preserves the exact source `java.util.Date.toInstant()` value,
  including milliseconds and dates before 1970. Audit timestamps are instants.
  Publication and coverage timestamps retain source precision on the wire; calculation
  adapters use `instant.atZone(ZoneOffset.UTC).toLocalDate()`, never the JVM default
  timezone or the deployment's `TZ=Europe/Prague`. Calendar overlap is inclusive.
  Non-midnight source values are not rewritten to midnight in transport.
- Genuinely optional metadata remains nullable even where the current FE model is
  stricter. No layer invents zero, empty or today's-date values for missing required data.

## Errors, Security and Evolution

Handlers use native gRPC statuses: `INVALID_ARGUMENT` for invalid requests,
`NOT_FOUND` for absent/deleted requested volumes, `FAILED_PRECONDITION` for ambiguous
barcode or unusable required reference data, `RESOURCE_EXHAUSTED` for response limits,
`UNAVAILABLE` for temporary core/Solr outages and `INTERNAL` for unexpected failures.
Outages never become empty results. HTTP error translation belongs to export.

This is not a public API. The implemented batch read has explicit service-token
authentication and trusted cross-owner authorization as described above. An owner
ID in a response does not authorize an end user. Candidates and planning may cross
owners; template operations require global `TEMPLATE_MANAGE`, not primary-owner access.
Public barcode integration must not expose private templates or internal identifiers.

The `v1` package is the evolution boundary. Add fields with new tags; reserve removed
tags and names rather than reusing them. Do not change field types or presence
semantics in place. This contract is independent of the direct FE/HTTP models; it
does not introduce parallel `*Dto`/`*Form` layers inside the export HTTP API.
