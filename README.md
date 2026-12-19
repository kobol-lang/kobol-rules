# kobol-rules

Vendor-neutral rule contracts and an optional Drools adapter for Kobol projects. No Spring, no CDI, and no container.

This repository owns the sixth capability in the Kobol enterprise plan. It publishes a Java 8 contract module and a Java 17 Drools adapter. A policy compiles once, evaluates statelessly per request, returns normalized decisions, warnings, and a trace, and reloads atomically.

## Strategy

One policy version per decision. Vendor types stay outside every public contract. A result records the policy version that produced it, so a reload never makes a past decision unexplainable.

| Module | JVM floor | Job |
| --- | ---: | --- |
| `kobol-rules-core` | Java 8 | Policy version, facts, request, result, warning, trace, context, policy, loader, registry, and diagnostics |
| `kobol-rules-drools` | Java 17 | DRL compilation, source guard, stateless evaluation, and agenda trace listener on Drools 10.2.0 |

`kobol-rules-core` has no external runtime dependency and references no Drools or KIE type. Drools types stay inside `kobol-rules-drools`.

## Module rules

1. `kobol-rules-core` stays Java 8 bytecode and must have an empty external runtime dependency set.
2. `kobol-rules-core` must not reference `org.drools` or `org.kie` bytecode.
3. `kobol-rules-drools` stays a rules-only adapter. It must not resolve JDBC, JPA, Hibernate, Kafka, RabbitMQ, or Camel.
4. A policy declares `global org.kobol_lang.rules.RuleContext kobolContext;`. That is the only global the guard accepts.
5. Rules read facts and write decisions through `RuleContext`. They do not open a database, socket, file, process, or broker.
6. A failed load or reload leaves the previous policy active and fails closed with a named diagnostic.
7. A result carries the policy version that produced it.
8. The same policy version and the same facts produce the same normalized result and explanation.

## Compatibility rule

Use the latest artifact that still supports the target JVM.

| Artifact | Version | Why |
| --- | ---: | --- |
| Drools BOM | `10.2.0` | Current stable line; Java 17 module floor |
| Drools engine | `10.2.0` | Compiler, KIE builder, and RETE runtime |
| Drools MVEL | `10.2.0` | DRL consequence dialect required by the engine |
| JUnit | `5.14.5` | Last JUnit line that runs on the Java 8 gate |
| Gradle | `9.5.1` | Build tooling on JDK 21 |

Pins live in `gradle/libs.versions.toml`. Gradle compiles `kobol-rules-core` with `options.release.set(8)` and `kobol-rules-drools` with release 17. The test matrix runs each module on its floor and on newer JVMs: 8, 17, and 21 for the contracts; 17 and 21 for the adapter.

## Build

```powershell
.\gradlew.bat clean build verifyBytecode --console=plain
```

## Maven Central

Published coordinates use `org.kobol-lang.rules`, for example
`org.kobol-lang.rules:kobol-rules-core`.
Release tags run `.github/workflows/publish-central.yml`.
The namespace, signing key, and Portal token must be configured before the first release.

`verifyBytecode` runs five gates:

1. class major version at or below the module floor;
2. jar entries free of Spring, Kotlin, `ru.nsk`, and `module-info.class`;
3. runtime dependencies free of Spring, Kotlin, and `ru.nsk`;
4. no external runtime dependency and no Drools or KIE reference in `kobol-rules-core`;
5. exactly one `drools-core`, pinned to `10.2.0`, and no cross-capability dependency in `kobol-rules-drools`.

`verifyRulesBoundary` asserts jar major 52 for `kobol-rules-core`, jar major 61 for `kobol-rules-drools`, rejects Drools and KIE strings in the core jar, and requires the adapter to depend on the core module.

Publish every module to the local Maven cache:

```powershell
.\gradlew.bat publishToMavenLocal
```

## Contracts

```java
PolicyVersion version = PolicyVersion.of("eligibility", "2026.12.0");

Facts facts = Facts.builder()
    .put("customer", customer)
    .put("order", order)
    .build();

RuleRequest request = RuleRequest.of("order-42", facts);
```

`Facts` freezes the name-to-value map and preserves insertion order. The values are caller-owned. Build or mutate them before evaluation and do not mutate them while a policy runs.

`RulePolicy` is the compiled policy port:

```java
public interface RulePolicy {
    PolicyVersion version();
    RuleResult evaluate(RuleRequest request);
}
```

`RuleRuntime` is the language-facing port shared by compiled policies and reloadable
registries:

```java
public interface RuleRuntime {
    RuleResult evaluate(RuleRequest request);
    RuleResult evaluate(PolicyVersion expected, RuleRequest request);
}
```

The expected-version overload validates the runtime result against the caller's exact
policy identity. A mismatch fails with `POLICY_VERSION_MISMATCH`; it never evaluates a
different revision and reports it as success. `RulePolicy` and `RulePolicyRegistry`
implement this port.

`RuleResult` carries the policy version, output facts, warnings, and trace. `explain()` renders a stable, human-readable decision:

```text
policy=eligibility@1.0.0 matched=true warnings=0 traces=1
trace=gold-discount facts=[customer, order]
output=discount=0.1
```

Warnings sort by code, rule name, then message. Traces sort by rule name, then matched facts. Explaining the same result twice produces the same text.

`RuleContext` is the only output port a rule sees:

```java
kobolContext.emit("discount", 0.10);
kobolContext.warn("age-review", "AGE_REVIEW", "Customer is under 18");
kobolContext.warn("VERIFY_CUSTOMER", "Customer is not verified");
```

`RuleWarning` and `RuleTrace` are immutable. A trace identifies the fired rule and the external fact names that matched it. An anonymous value is recorded by its simple class name, so callers should pass named facts.

## Drools adapter

```java
PolicyVersion version = PolicyVersion.of("eligibility", "2026.12.0");
DrlSource source = DrlSource.of("eligibility.drl", drlText);

RulePolicyRegistry policies = new RulePolicyRegistry(
    new DrlPolicyLoader(version, Collections.singletonList(source))
);
policies.reload();

RuleResult result = policies.evaluate(RuleRequest.of("order-42", facts));
System.out.println(result.explain());
```

`DrlPolicyLoader` validates the sources, compiles them into an in-memory KIE module, and fails closed when any DRL error exists. Warnings do not block startup. `RulePolicyRegistry` installs the compiled policy after a successful load and swaps it atomically. An evaluation reads the active policy once, so one request never mixes two policy versions.

### DRL contract

```drl
package org.kobol_lang.rules.policies.eligibility

import org.kobol_lang.rules.RuleContext
import com.acme.Customer
import com.acme.Order

global org.kobol_lang.rules.RuleContext kobolContext

rule "gold-discount"
when
    Customer(tier == "GOLD", verified == true)
    Order(total >= 100)
then
    kobolContext.emit("discount", 0.10);
end
```

The loader resolves imported fact types through its fact class loader. The default is the adapter's class loader; pass an explicit loader when the application loads fact classes elsewhere:

```java
new DrlPolicyLoader(version, sources, applicationClassLoader);
```

### Policy I/O prohibition

The adapter applies defense in depth:

- no database, broker, HTTP, or process client is on the adapter runtime classpath;
- `DrlGuard` rejects imports and tokens for JDBC, JNDI, sockets, files, processes, reflection, class loaders, scripting engines, and known broker or ORM entry points before compilation;
- globals are limited to `RuleContext kobolContext`.

The guard is a source check, not a Java sandbox. Treat a policy as trusted code. For policy authors outside your trust boundary, compile and evaluate in an isolated process with a restricted classpath. The repository proves the no-I/O contract for its own adapter classpath and the rejected source patterns; it does not claim to contain arbitrary hostile bytecode.

## Failure behavior

Every failure carries a stable code, a category, a message, and optional remediation.

| Code | Category | When |
| --- | --- | --- |
| `POLICY_MISSING` | `CONFIGURATION` | No source, no loaded policy, or a loader returned `null` |
| `POLICY_INVALID` | `CONFIGURATION` | Source is malformed, misses the context global, or does not compile |
| `POLICY_IO_DENIED` | `CONFIGURATION` | Source attempts a forbidden import, global, or token |
| `REQUEST_INVALID` | `CONFIGURATION` | A required request is missing |
| `RULE_EXECUTION_FAILED` | `TERMINAL` | A loaded policy throws while evaluating facts |
| `RELOAD_FAILED` | `TERMINAL` | The loader throws an unexpected runtime failure |
| `POLICY_VERSION_MISMATCH` | `CONFIGURATION` | The loaded policy differs from the requested name or version |

`RuleException` exposes `getCode()`, `getCategory()`, and `getDiagnostic()`. A failed reload never replaces the active policy.

## Determinism

The adapter creates one stateless session and one context per evaluation. Rules do not share engine or output state across requests. Normalized warnings and traces make the result stable when agenda order varies.

Two rules that emit the same output key still race on order. The last firing wins. Do not let independent rules overwrite one key; use one rule, salience, or distinct keys. `Facts` equality is map equality, and `explain()` sorts output keys.

## Acceptance evidence

| Plan acceptance | Evidence |
| --- | --- |
| Same policy version and facts produce the same result | `DrlPolicyTest.evaluationIsDeterministicForSameFactsAndVersion` compares result equality and explanation text; `concurrentEvaluationsDoNotShareState` runs 64 evaluations on 8 threads |
| Rule traces identify rule name and matched facts | `loadsAndEvaluatesEligibilityPolicy` asserts `gold-discount` matched `customer` and `order`; warning tests assert rule attribution |
| Missing or invalid policy fails closed with a named diagnostic | `emptyPolicyFailsClosed`, `missingContextGlobalFailsClosed`, `invalidDrlFailsClosedWithPolicyDiagnostic`, `registryFailsClosedBeforeFirstLoad` |
| Rules cannot perform database, network, or broker I/O | `forbiddenDatabaseImportIsRejected`, `forbiddenServiceGlobalIsRejected`, `forbiddenNetworkTokenInsideRuleBodyIsRejected`, `classLoaderEscapeIsRejected`, plus the dependency gate and empty adapter I/O classpath |
| Policy reload is atomic | `registryReloadSwapsVersionAtomically` and `failedReloadKeepsPreviousCompiledPolicy` |

Two representative workloads define the repository gate: `eligibility.drl` with a gold discount and two warning paths, and `pricing.drl` with two mutually exclusive price rules. They prove two independent policies can share one adapter, loader, registry, and trace contract. They are not production workloads.

## Scope

Implemented:

- immutable facts, request, result, warning, and trace contracts;
- policy versioning and stable explanations;
- stateless Drools evaluation with agenda trace;
- source guard and fail-closed diagnostics;
- atomic reload through a registry;
- two policy fixtures and a JVM test matrix;
- bytecode, jar content, dependency, and rules boundary gates.

Deferred:

- DMN and decision-table adapters;
- stateful sessions and long-lived working memory;
- remote policy repositories, signing, and hot deploy;
- a hard sandbox for untrusted policy authors;
- production workload validation beyond the two representative fixtures;
- Git remote, tags, and release publication.
