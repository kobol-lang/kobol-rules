package org.kobol_lang.rules.drools;

import org.kobol_lang.rules.PolicyVersion;
import org.kobol_lang.rules.RuleCodes;
import org.kobol_lang.rules.RuleDiagnostic;
import org.kobol_lang.rules.RuleErrorCategory;
import org.kobol_lang.rules.RuleException;
import org.kobol_lang.rules.RulePolicy;
import org.kobol_lang.rules.RulePolicyLoader;
import org.kie.api.KieBase;
import org.kie.api.KieServices;
import org.kie.api.builder.KieBuilder;
import org.kie.api.builder.KieFileSystem;
import org.kie.api.builder.Message;
import org.kie.api.builder.ReleaseId;
import org.kie.api.builder.Results;
import org.kie.api.runtime.KieContainer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Compiles DRL sources into an immutable Drools policy at controlled startup.
 *
 * <p>Compilation is explicit: the loader verifies sources, builds an in-memory
 * KIE module, and fails closed with {@link RuleCodes#POLICY_INVALID} when any
 * DRL error exists. Warnings do not block startup. Callers normally wrap this
 * loader in a {@code RulePolicyRegistry} to swap versions atomically.
 */
public final class DrlPolicyLoader implements RulePolicyLoader {
    /** Global name every policy must declare for decision output. */
    public static final String CONTEXT_GLOBAL = "kobolContext";

    private static final String RESOURCE_ROOT = "src/main/resources/";
    private static final String INTERNAL_GROUP = "org.kobol_lang.rules.internal";
    private static final String INTERNAL_VERSION = "1.0.0";

    private final PolicyVersion version;
    private final List<DrlSource> sources;
    private final ClassLoader factClassLoader;

    public DrlPolicyLoader(PolicyVersion version, Collection<DrlSource> sources) {
        this(version, sources, DrlPolicyLoader.class.getClassLoader());
    }

    /**
     * Creates a loader that resolves fact types through {@code factClassLoader}.
     *
     * <p>Drools resolves DRL imports against the thread context class loader
     * during compilation. The loader sets it to this value for the build, then
     * restores the caller's loader.
     */
    public DrlPolicyLoader(
        PolicyVersion version,
        Collection<DrlSource> sources,
        ClassLoader factClassLoader
    ) {
        if (version == null) {
            throw new IllegalArgumentException("Policy version is required");
        }
        if (sources == null) {
            throw new IllegalArgumentException("DRL sources are required");
        }
        if (factClassLoader == null) {
            throw new IllegalArgumentException("Fact class loader is required");
        }
        this.version = version;
        this.factClassLoader = factClassLoader;
        List<DrlSource> copy = new ArrayList<DrlSource>();
        for (DrlSource source : sources) {
            if (source == null) {
                throw new IllegalArgumentException("DRL source is required");
            }
            copy.add(source);
        }
        this.sources = Collections.unmodifiableList(copy);
    }

    public PolicyVersion getVersion() {
        return version;
    }

    @Override
    public RulePolicy load() {
        DrlGuard.check(version, sources);

        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(factClassLoader);
        try {
            KieServices services = KieServices.Factory.get();
            KieFileSystem files = services.newKieFileSystem();
            ReleaseId releaseId = services.newReleaseId(
                INTERNAL_GROUP,
                artifactId(version),
                INTERNAL_VERSION
            );
            files.generateAndWritePomXML(releaseId);
            for (DrlSource source : sources) {
                files.write(RESOURCE_ROOT + source.getName(), source.getContent());
            }

            KieBuilder builder = services.newKieBuilder(files, factClassLoader).buildAll();
            Results results = builder.getResults();
            if (results.hasMessages(Message.Level.ERROR)) {
                throw invalid(version, results.getMessages(Message.Level.ERROR));
            }

            KieContainer container = services.newKieContainer(releaseId, factClassLoader);
            KieBase kieBase = container.getKieBase();
            return new DroolsRulePolicy(version, kieBase);
        } catch (RuleException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            RuleDiagnostic diagnostic = RuleDiagnostic.of(
                RuleCodes.POLICY_INVALID,
                RuleErrorCategory.CONFIGURATION,
                "Policy " + version + " failed to compile.",
                "Fix the DRL imports, globals, and rule syntax, then reload the policy."
            );
            throw new RuleException(diagnostic, failure);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private static RuleException invalid(PolicyVersion version, List<Message> errors) {
        StringBuilder detail = new StringBuilder();
        for (Message error : errors) {
            if (detail.length() > 0) {
                detail.append("; ");
            }
            String path = error.getPath();
            if (path != null) {
                detail.append(path).append(':');
            }
            detail.append(error.getLine())
                .append(':').append(error.getColumn())
                .append(' ').append(error.getText());
        }
        RuleDiagnostic diagnostic = RuleDiagnostic.of(
            RuleCodes.POLICY_INVALID,
            RuleErrorCategory.CONFIGURATION,
            "Policy " + version + " does not compile: " + detail,
            "Fix the reported DRL errors, then reload the policy."
        );
        return new RuleException(diagnostic);
    }

    private static String artifactId(PolicyVersion version) {
        String raw = version.getName() + "-" + version.getVersion();
        String safe = raw.replaceAll("[^A-Za-z0-9_.-]", "-");
        return safe.isEmpty() ? "policy" : safe;
    }
}
