package org.kobol_lang.rules.drools;

import org.kobol_lang.rules.PolicyVersion;
import org.kobol_lang.rules.RuleCodes;
import org.kobol_lang.rules.RuleDiagnostic;
import org.kobol_lang.rules.RuleErrorCategory;
import org.kobol_lang.rules.RuleException;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort source guard for policy I/O.
 *
 * <p>This is not a security sandbox. It rejects obvious database, network, and
 * broker entry points before compilation: forbidden package imports, fully
 * qualified I/O class names, process and classloader escapes, and service
 * globals other than the Kobol output context. The adapter module also omits
 * JDBC, HTTP, Kafka, and RabbitMQ dependencies, so a rule has no supported way
 * to reach them.
 */
final class DrlGuard {
    private static final Pattern GLOBAL = Pattern.compile(
        "^\\s*global\\s+([\\w.]+)\\s+(\\w+)\\s*;?\\s*$"
    );

    private static final String[] FORBIDDEN_TOKENS = {
        "java.sql.",
        "javax.sql.",
        "java.net.",
        "javax.naming.",
        "java.nio.file.",
        "java.io.",
        "javax.mail.",
        "java.util.ServiceLoader",
        "java.lang.Runtime",
        "java.lang.reflect.",
        "Runtime.getRuntime",
        "getRuntime",
        "ClassLoader",
        "loadClass",
        "ScriptEngine",
        "java.lang.ProcessBuilder",
        "System.exit",
        "Class.forName",
        "DriverManager",
        "DataSource",
        "EntityManager",
        "EntityTransaction",
        "SessionFactory",
        "KafkaProducer",
        "KafkaConsumer",
        "RabbitMq",
        "HttpClient",
        "HttpURLConnection",
        "URLConnection",
        "ServerSocket",
        "SocketChannel",
        "Files.",
        "Paths.",
        "ProcessHandle"
    };

    private DrlGuard() {
    }

    static void check(PolicyVersion version, List<DrlSource> sources) {
        if (sources.isEmpty()) {
            throw RuleException.of(
                RuleCodes.POLICY_MISSING,
                RuleErrorCategory.CONFIGURATION,
                "Policy " + version + " has no DRL source."
            );
        }

        boolean contextDeclared = false;
        for (DrlSource source : sources) {
            String text = withoutComments(source.getContent());
            contextDeclared = contextDeclared || checkGlobals(version, source, text);
            checkTokens(version, source, text);
        }

        if (!contextDeclared) {
            throw RuleException.of(
                RuleCodes.POLICY_INVALID,
                RuleErrorCategory.CONFIGURATION,
                "Policy " + version + " must declare " +
                    "global org.kobol_lang.rules.RuleContext kobolContext;"
            );
        }
    }

    private static boolean checkGlobals(
        PolicyVersion version,
        DrlSource source,
        String text
    ) {
        boolean declared = false;
        for (String line : text.split("\\r?\\n")) {
            Matcher matcher = GLOBAL.matcher(line);
            if (!matcher.matches()) {
                continue;
            }
            String type = matcher.group(1);
            String name = matcher.group(2);
            if (!"org.kobol_lang.rules.RuleContext".equals(type) || !"kobolContext".equals(name)) {
                throw denied(
                    version,
                    source,
                    "global " + type + " " + name
                );
            }
            declared = true;
        }
        return declared;
    }

    private static void checkTokens(
        PolicyVersion version,
        DrlSource source,
        String text
    ) {
        for (String token : FORBIDDEN_TOKENS) {
            if (text.contains(token)) {
                throw denied(version, source, token);
            }
        }
    }

    private static RuleException denied(
        PolicyVersion version,
        DrlSource source,
        String token
    ) {
        RuleDiagnostic diagnostic = RuleDiagnostic.of(
            RuleCodes.POLICY_IO_DENIED,
            RuleErrorCategory.CONFIGURATION,
            "Policy " + version + " source " + source.getName() +
                " attempts forbidden I/O through '" + token + "'.",
            "Remove database, network, broker, process, or reflective access from the policy. " +
                "Pass data in through Facts and return decisions through RuleContext."
        );
        return new RuleException(diagnostic);
    }

    private static String withoutComments(String text) {
        String noBlock = text.replaceAll("(?s)/\\*.*?\\*/", " ");
        return noBlock.replaceAll("(?m)//.*$", " ");
    }
}
