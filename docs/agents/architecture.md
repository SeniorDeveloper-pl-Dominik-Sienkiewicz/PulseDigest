# Architecture and code rules

Read before changing production Java. The reasons are in the [ADRs](../adr/README.md).

## Module structure (hexagonal)

Every business module lives under `src/main/java/.../modules/{context}/`:

| Path | Holds |
|---|---|
| `domain/model/` | Domain models and value objects |
| `domain/port/out/` | Output port interfaces, implemented in infrastructure |
| `application/` | Use-case and collaborator services (`@Service` beans live here) |
| `application/command/` | Command handlers |
| `application/query/` | Read-side handlers and views; does not exist today |
| `application/policy/` | `*Policy` records built from configuration |
| `application/error/` | The sealed module error interface |
| `infrastructure/adapter/out/` | Outbound adapters: AI, datasets, email, persistence, archive and others |
| `infrastructure/config/` | Module-specific `@Configuration` classes |

Every port in `domain/port/out/` has one implementation in the production context; `PulseDigestContextIT` asserts it for
part of the ports, so add the assertion with a new port. The `preview` profile adds `@Primary` no-ops.

`@ConfigurationProperties` records live in `shared/infrastructure/config/` and never reach `application/`:
`MarketIntelBootstrap` turns them into the narrow `application/policy/` records.

`query/` is a convention, not a claim that a read-side use case exists. The package was removed on 2026-10-18 because
its services had no production caller. Add it again only when something actually queries.

## Naming

| Component | Pattern | Example |
|---|---|---|
| Command input | `{Action}Command` | `GenerateMarketReportCommand` |
| Query input | `{Action}Query` | none today |
| Use case impl | `{Action}Service` | `GenerateMarketReportService` |
| Module errors | `{Module}Error` | `MarketIntelError` |
| Read projections | `{Entity}View` | none today |
| Output port | `*Port` in `domain/port/out` | `ReportStoragePort` |
| Adapter | provider-prefixed `*Adapter` | `SupabaseReportStorageAdapter` |
| Configuration value | `*Policy` in `application/policy` | `SourceFloorPolicy` |
| Bound configuration | `*Properties` in `shared/infrastructure/config` | `HackerNewsProperties` |
| Renderer | `*Builder` | `ReportEmailBuilder` |
| Tests | `{Component}Test` (unit), `{Component}IT` (integration) | `MarketResearchServiceTest` |

## Result pattern

Every use-case entry point that `DigestRunner` dispatches returns the sealed `Result<T, E>`: the edition run and the
`--replay`, `--replay-prompt`, `--dry-run`, `--publish-archive`, `--retrospective` and `--discover-sources` modes. An
entry point never throws a checked exception and never returns `Optional` to signal failure. Collaborators inside
`application/` may return plain domain values or `Optional`.

```java
return Result.success(jobId);
return Result.failure(new MarketIntelError.JobVanished(jobId));
```

Callers use an exhaustive `switch` that matches each specific error case, not a catch-all
`Result.Failure(var error)`, which discards the type information:

```java
return switch (service.handle(command)) {
    case Result.Success(var jobId) -> 0;
    case Result.Failure(MarketIntelError.PipelineFailed failed) -> 1;
    case Result.Failure(MarketIntelError.JobVanished vanished) -> 1;
};
```

`useCaseHandlersReturnResult` covers `*Service.handle` in `application/command` and `application/query`;
`digestRunnerUseCasesReturnResult` covers the CLI dispatch boundary. The two void replay logging helpers are
diagnostics, not entry points. Empty source discovery is a success; missing replay data, a failed dry run, an empty
archive and an empty retrospective are typed failures.

Exceptional conditions (a dead socket, an exhausted quota) throw unchecked exceptions defined in `infrastructure/`;
`GenerateMarketReportProcessor` is the one boundary that maps them to a terminal job status. Optional enrichments
catch, log a WARN with the consequence and return a neutral value; a catch that swallows an HTTP failure calls
`QuotaErrors.rethrowIfQuota(e)` first.

## Error hierarchy

Each module has one sealed error interface, `application/error/{Module}Error.java`:

```java
public sealed interface MarketIntelError extends DomainError
        permits MarketIntelError.PipelineFailed, MarketIntelError.JobVanished /* , ... */ {

    default String code() {
        return "MARKET_INTEL_ERROR";
    }

    record JobVanished(String jobId) implements MarketIntelError {
        public String message() {
            return "Digest run " + jobId + " left no job in the tracker";
        }
    }
}
```

- All error cases are `record`s inside the sealed interface.
- No inheritance chains, a flat hierarchy only.
- Delete a case that becomes unreachable: an error type whose cases cannot occur is a gate that cannot fail.

## Domain model

- Value objects are always `record`s.
- No Spring or Jakarta annotations in `domain/`; only Jackson schema annotations may supply serialization metadata.
- Port interfaces are in `domain/port/out/`, implementations in `infrastructure/adapter/out/`.

## Lombok

| Annotation | Status |
|---|---|
| `@Slf4j` | Allowed |
| `@RequiredArgsConstructor` | Allowed, the default for beans |
| `@Builder` | Allowed on application-layer DTOs only |
| `@Data`, `@UtilityClass`, `@SneakyThrows` | Forbidden |

Checkstyle enforces the ban, not ArchUnit: these annotations have source retention and never reach bytecode. Prefer
`record`s for immutable DTOs and value objects over any Lombok annotation.

Inject through the constructor only, never field `@Autowired`. `@RequiredArgsConstructor` over `private final` fields is
the norm; `lombok.config` copies `@Qualifier` and `@Value` onto the generated constructor.

## Concurrency

- Source fetches fan out with `CompletableFuture.supplyAsync()` on the `dataFetchExecutor` (virtual threads, defined in
  `AsyncConfig`, injected with `@Qualifier(AsyncQualifiers.DATA_FETCH_EXECUTOR)`).
- Each source future in `MarketResearchService` and each article fetch in `ShortlistArticleEnricher` has an explicit
  `orTimeout`. The inner fan-outs of the Hacker News and web search adapters rely on the HTTP client timeouts
  (`ExternalRestClients`).
- No `parallelStream`, no `new Thread`, no `synchronized` around a blocking call.
- The pipeline runs synchronously on the application-runner thread (`DigestRunner` -> `GenerateMarketReportService` ->
  `GenerateMarketReportProcessor`), so the terminal job status maps deterministically to the exit code: 0 only on
  `DELIVERED`.
