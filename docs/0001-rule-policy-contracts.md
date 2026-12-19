# Rule policy contracts and Drools adapter (Priority 6)

Status: implemented
Scope: `kobol-rules-core` (Java 8) and `kobol-rules-drools` (Java 17) over Drools 10.2.0

## Problem

A business rule is a versioned decision, not a method call. Calling an engine
directly leaves five problems unresolved:

- a result cannot be tied to the policy revision that produced it;
- a matching explanation is engine-specific or absent;
- a missing or broken policy fails late and unnamed;
- rule code can reach a database, socket, file, or broker;
- a reload can mix two policy versions inside one evaluation.

The adapter must make each of those choices explicit without leaking Drools
types into the core contract.

## Containment

- Contract types stay vendor-neutral in `kobol-rules-core`.
- Drools and KIE types stay inside `kobol-rules-drools`.
- The core module compiles for Java 8 and has no external runtime dependency.
- The adapter compiles for Java 17 and depends only on the core module and the
  Drools 10.2.0 BOM.
- Evaluation is stateless by default: one session and one output context per
  request.
- Facts are assembled before evaluation and frozen by name.
- A load either returns a fully compiled policy or throws a typed diagnostic.
- A reload swaps the active policy after the new policy compiles.

## Root cause

A rule engine holds compiled policy state, working memory, and an agenda. If a
caller shares a stateful session, concurrent requests see each other's facts.
If a caller reloads by mutating a container, a request can observe a mix of old
and new rules. If a consequence can call arbitrary application code, the rule
author gains the application's data, network, and broker access. If the result
does not carry a policy version, a later reload destroys the audit trail.

## Corrective choice

### Contract boundary

`kobol-rules-core` publishes:

- `PolicyVersion`: name plus revision;
- `Facts`: frozen, ordered name-to-value map;
- `RuleRequest`: optional correlation id plus facts;
- `RuleContext`: mutable per-evaluation output port for `emit` and `warn`;
- `RuleResult`: policy version, output, normalized warnings, normalized trace,
  and a stable `explain()` rendering;
- `RuleWarning` and `RuleTrace`: immutable, attributable output records;
- `RulePolicy`: compiled policy with `version()` and `evaluate()`;
- `RulePolicyLoader`: compile or load a policy;
- `RulePolicyRegistry`: atomic active-policy holder;
- `RuleDiagnostic`, `RuleException`, `RuleCodes`, and `RuleErrorCategory`:
  named, fail-closed failures.

No type in this list references Drools or KIE.

### Compilation

`DrlPolicyLoader` accepts one policy version and one or more named DRL sources.
It validates the sources, writes them into an in-memory KIE file system, builds
all artifacts, rejects any error-level message, and returns an immutable policy
backed by a `KieBase`.

The loader sets the fact class loader on the KIE builder and container. The
default is the adapter's class loader; callers can pass an application loader.
Compilation fails closed with `POLICY_INVALID` and reports path, line, column,
and engine text for every error.

An empty source set fails with `POLICY_MISSING`. A missing context global fails
with `POLICY_INVALID`. A forbidden source pattern fails with `POLICY_IO_DENIED`.

### Evaluation

Each `evaluate` call creates a fresh stateless session and a fresh
`RuleContext`. The caller's facts are inserted as an `Iterable`. An agenda
listener records every fired rule and maps the matched objects back to their
external fact names.

Warnings and traces are normalized before `RuleResult` construction: warnings
sort by code, rule name, message; traces sort by rule name, matched facts; the
explanation sorts output keys. A policy version and fact set therefore produce
the same result and the same printed explanation even when the agenda order
varies.

When two rules emit the same key, firing order still decides the winner. That
is a policy authoring error, not an adapter guarantee. Use one rule, salience,
or distinct keys.

### Atomic reload

`RulePolicyRegistry` holds the active policy in an `AtomicReference`. `reload()`
is synchronized, compiles the next policy outside the evaluation path, then
publishes it with one reference swap. `evaluate()` reads the reference once, so
one request never mixes policy versions.

A failed reload throws and leaves the previous policy active. A loader that
throws an unexpected runtime failure is wrapped as `RELOAD_FAILED`. A loader
that returns `null` fails as `POLICY_MISSING`. Evaluating before the first
successful load fails closed as `POLICY_MISSING`.

### Policy I/O prohibition

The adapter uses layered defenses:

1. the runtime classpath has no JDBC, JPA, Hibernate, HTTP, Kafka, RabbitMQ,
   Camel, or process library;
2. `DrlGuard` strips comments, then rejects forbidden imports and tokens for
   SQL, JNDI, sockets, files, processes, reflection, class loaders, scripting,
   and known broker and ORM entry points;
3. globals are limited to `RuleContext kobolContext`;
4. the dependency gate rejects a cross-capability runtime dependency and pins
   `drools-core` to the catalog version.

The guard is a source check, not a Java sandbox. A malicious policy author can
still reach JDK behavior the token list does not name. Policies are trusted
code. Untrusted authors require a separate process with a restricted classpath.
The repository claims the no-I/O contract for its own adapter classpath and the
rejected source patterns, not containment of arbitrary hostile bytecode.

### Dependency and bytecode gates

- `kobol-rules-core` has an empty external runtime dependency set and no
  `org/drools` or `org/kie` string in its jar.
- `kobol-rules-drools` resolves exactly one `drools-core` at `10.2.0` and no
  cross-capability dependency.
- Core jar major is 52; adapter jar major is 61.
- Neither jar carries Spring, Kotlin, `ru.nsk`, or `module-info.class`.

## Rejected alternatives

- **Put Drools types in the core contract.** Rejected: it forces every consumer
  onto Drools and breaks the Java 8 floor.
- **Share one stateful session.** Rejected: concurrent callers share working
  memory and output state.
- **Reload by mutating a container.** Rejected: an evaluation can observe a mix
  of revisions.
- **Rely on `KieHelper` and TCCL defaults.** Rejected: fact type resolution
  becomes implicit. The loader passes an explicit class loader.
- **Sandbox DRL with a token list alone.** Rejected as a security claim. The
  list stays as defense in depth; process isolation owns hostile authors.
- **Defer the adapter until the first end-to-end slice passes.** The plan holds
  this gate. The product owner directed Priority 6 now. The first-slice gate
  remains open and this ADR does not claim it passed.

## Consequences

- A caller gets a typed decision, warnings, a trace, and the producing version
  without importing Drools.
- Two policies can share one loader, registry, and result contract.
- A broken policy cannot silently replace a working one.
- The adapter carries a large engine dependency; only applications that need
  rules pay for it.
- A policy update requires a compile; there is no remote hot deploy.
- Rule output keys are a policy design concern; conflicting emits are not
  normalized.

## Acceptance evidence

| Acceptance | Test |
| --- | --- |
| Deterministic result | `DrlPolicyTest.evaluationIsDeterministicForSameFactsAndVersion` |
| Trace names rules and facts | `DrlPolicyTest.loadsAndEvaluatesEligibilityPolicy` |
| Missing policy fails closed | `DrlPolicyTest.emptyPolicyFailsClosed`, `RuleContractsTest.registryFailsClosedBeforeFirstLoad` |
| Invalid policy fails closed | `DrlPolicyTest.missingContextGlobalFailsClosed`, `invalidDrlFailsClosedWithPolicyDiagnostic` |
| No I/O | `DrlPolicyTest.forbiddenDatabaseImportIsRejected`, `forbiddenServiceGlobalIsRejected`, `forbiddenNetworkTokenInsideRuleBodyIsRejected`, `classLoaderEscapeIsRejected`, plus `verifyDependencies` |
| Atomic reload | `DrlPolicyTest.registryReloadSwapsVersionAtomically`, `failedReloadKeepsPreviousCompiledPolicy` |
| Concurrent isolation | `DrlPolicyTest.concurrentEvaluationsDoNotShareState` |
| Two workloads | `eligibility.drl` and `pricing.drl` fixtures |
| Bytecode floors | root `verifyBytecode` and `verifyRulesBoundary` |
