import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.api.tasks.testing.Test
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.plugins.signing.SigningExtension

plugins {
    base
}

// Version catalog accessors are per-script. Inside `subprojects` the receiver is
// the child project, so resolve the catalog once from the root project.
val versionCatalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalog(alias: String) = versionCatalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing version catalog library '$alias'")
}

allprojects {
    group = "org.kobol-lang.rules"
    version = property("kobolVersion") as String
    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    apply(plugin = "signing")

    // Rule contracts stay on the Java 8 floor. The Drools adapter raises the
    // floor only in its own module.
    val javaRelease = when (project.name) {
        "kobol-rules-drools" -> 17
        else -> 8
    }
    val maxBytecodeMajor = if (javaRelease == 8) 52 else 61
    val toolchains = project.extensions.getByType<JavaToolchainService>()

    fun launcher(version: Int) = toolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(version))
    }

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
        withSourcesJar()
        withJavadocJar()
    }

    dependencies {
        add("testImplementation", platform(catalog("junit-bom")))
        add("testImplementation", catalog("junit-jupiter"))
        add("testRuntimeOnly", catalog("junit-platform-launcher"))
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release.set(javaRelease)
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-options", "-Werror"))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    tasks.named<Test>("test") {
        javaLauncher.set(launcher(javaRelease))
    }

    val extraTestTasks = (if (javaRelease == 8) listOf(17, 21) else listOf(21)).map { jvm ->
        tasks.register<Test>("testJava$jvm") {
            description = "Run tests on Java $jvm."
            group = "verification"
            val sourceSets = project.extensions.getByType<SourceSetContainer>()
            testClassesDirs = sourceSets.getByName("test").output.classesDirs
            classpath = sourceSets.getByName("test").runtimeClasspath
            javaLauncher.set(launcher(jvm))
        }
    }

    tasks.named("check") {
        dependsOn(extraTestTasks)
    }

    tasks.register("verifyJarContents") {
        description = "Fail if the module jar contains forbidden entries."
        group = "verification"
        dependsOn(tasks.named("jar"))

        doLast {
            val archive = tasks.named<Jar>("jar").get().archiveFile.get().asFile
            check(archive.isFile) { "Jar not found: $archive" }

            val forbidden = java.util.zip.ZipFile(archive).use { zip ->
                zip.entries().asSequence()
                    .map { it.name }
                    .filter { name ->
                        name.startsWith("org/springframework/") ||
                            name.startsWith("kotlin/") ||
                            name.startsWith("ru/nsk/") ||
                            name == "module-info.class"
                    }
                    .toList()
            }

            check(forbidden.isEmpty()) {
                "${project.name} jar has forbidden entries: $forbidden"
            }
            println("${project.name}: jar content gate passed.")
        }
    }

    tasks.register("verifyDependencies") {
        description = "Fail if rule modules resolve forbidden or transitive stacks."
        group = "verification"

        doLast {
            val configuration = configurations.getByName("runtimeClasspath")
            val artifacts = configuration.resolvedConfiguration.resolvedArtifacts
            val ids = artifacts.map { it.moduleVersion.id }

            val forbidden = ids.filter { id ->
                id.group.startsWith("org.springframework") ||
                    id.group.startsWith("org.jetbrains.kotlin") ||
                    id.group == "ru.nsk" ||
                    id.group.startsWith("ru.nsk.")
            }
            check(forbidden.isEmpty()) {
                "${project.name} has forbidden runtime dependencies: $forbidden"
            }

            if (project.name == "kobol-rules-core") {
                val external = ids.filter { !it.group.startsWith("org.kobol-lang.rules") }
                check(external.isEmpty()) {
                    "kobol-rules-core must have no external runtime dependencies: $external"
                }
                val drools = ids.filter {
                    it.group.startsWith("org.drools") || it.group.startsWith("org.kie")
                }
                check(drools.isEmpty()) {
                    "kobol-rules-core must not resolve Drools or KIE: $drools"
                }
            }

            if (project.name == "kobol-rules-drools") {
                val crossCapability = ids.filter { id ->
                    id.group == "org.kobol-lang.data" ||
                        id.group == "org.kobol-lang.messaging" ||
                        id.group == "org.kobol-lang.rules" && id.name != "kobol-rules-core" ||
                        id.group.startsWith("org.hibernate") ||
                        id.group == "jakarta.persistence" ||
                        id.group == "com.zaxxer" ||
                        id.group == "org.apache.kafka" ||
                        id.group == "com.rabbitmq" ||
                        id.group == "org.postgresql" ||
                        id.group == "org.apache.camel"
                }
                check(crossCapability.isEmpty()) {
                    "kobol-rules-drools must stay a rules-only adapter: $crossCapability"
                }

                val expected = versionCatalog.findVersion("drools").orElseThrow {
                    IllegalStateException("Missing version catalog entry 'drools'")
                }.requiredVersion
                val droolsCore = ids.filter { it.group == "org.drools" && it.name == "drools-core" }
                check(droolsCore.size == 1) {
                    "kobol-rules-drools must resolve exactly one drools-core: $droolsCore"
                }
                check(droolsCore[0].version == expected) {
                    "kobol-rules-drools must resolve drools-core $expected; found ${droolsCore[0].version}."
                }
            }

            println("${project.name}: dependency gate passed.")
        }
    }

    tasks.register("verifyBytecode") {
        description = "Fail if any shipped class exceeds the module bytecode floor."
        group = "verification"
        dependsOn(tasks.named("classes"))

        doLast {
            val dirs = project.extensions.getByType<SourceSetContainer>().getByName("main").output.classesDirs
            val classFiles = dirs.files.flatMap { dir ->
                if (!dir.exists()) {
                    emptyList()
                } else {
                    dir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
                }
            }

            check(classFiles.isNotEmpty()) { "No compiled classes found in ${project.name}." }

            classFiles.forEach { file ->
                check(file.name != "module-info.class") {
                    "module-info.class is not allowed: $file"
                }

                val bytes = file.readBytes()
                check(bytes.size >= 8) { "Truncated class file: $file" }
                check(
                    bytes[0] == 0xCA.toByte() &&
                        bytes[1] == 0xFE.toByte() &&
                        bytes[2] == 0xBA.toByte() &&
                        bytes[3] == 0xBE.toByte()
                ) { "Bad class magic: $file" }

                val major = (bytes[6].toInt() and 0xFF) * 256 + (bytes[7].toInt() and 0xFF)
                check(major <= maxBytecodeMajor) {
                    "$file has major $major; ${project.name} requires $maxBytecodeMajor or lower."
                }
            }

            println("${project.name}: bytecode gate passed (${classFiles.size} classes, major <= $maxBytecodeMajor).")
        }
    }

    tasks.withType<Javadoc>().configureEach {
        options.encoding = "UTF-8"
        if (JavaVersion.current().isJava9Compatible) {
            (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:none", true)
        }
    }

    tasks.named<Jar>("jar") {
        manifest {
            attributes("Automatic-Module-Name" to project.name.replace('-', '.'))
        }
    }

    extensions.configure<PublishingExtension> {
        publications {
            create<MavenPublication>("mavenJava") {
                from(components["java"])
                pom {
                    name.set("${project.group}:${project.name}")
                    description.set("Kobol rule policy contract and adapter module.")
                    url.set("https://kobol-lang.org/")
                    licenses {
                        license {
                            name.set("Eclipse Public License - v 2.0")
                            url.set("https://www.eclipse.org/legal/epl-2.0/")
                        }
                    }
                    developers {
                        developer {
                            id.set("mrtinkz")
                            name.set("Kobol Lang")
                            url.set("https://github.com/mrtinkz")
                        }
                    }
                    scm {
                        url.set("https://github.com/kobol-lang/kobol-rules")
                        connection.set("scm:git:git://github.com/kobol-lang/kobol-rules.git")
                        developerConnection.set(
                            "scm:git:ssh://git@github.com/kobol-lang/kobol-rules.git",
                        )
                    }
                }
            }
        }
    }

    val signingKey = providers.gradleProperty("signingInMemoryKey").orNull
    val signingPassword = providers.gradleProperty("signingInMemoryKeyPassword").orNull
    if (!signingKey.isNullOrBlank()) {
        extensions.configure<SigningExtension> {
            useInMemoryPgpKeys(
                providers.gradleProperty("signingInMemoryKeyId").orNull,
                signingKey,
                signingPassword,
            )
            sign(
                extensions.getByType<PublishingExtension>().publications,
            )
        }
    }
}

tasks.register("verifyRulesBoundary") {
    description = "Keep Drools and KIE types out of the Java 8 rule contracts."
    group = "verification"
    dependsOn(subprojects.map { it.tasks.named("jar") })

    doLast {
        fun jarFile(path: String): java.io.File = project(path)
            .tasks.named<Jar>("jar")
            .get()
            .archiveFile
            .get()
            .asFile

        fun jarMajor(jar: java.io.File): Int {
            check(jar.isFile) { "Rules jar was not built: $jar" }
            return java.util.zip.ZipFile(jar).use { zip ->
                val entry = zip.entries().asSequence().firstOrNull {
                    it.name.endsWith(".class") && !it.name.endsWith("module-info.class")
                }
                check(entry != null) { "Rules jar has no classes: $jar" }
                zip.getInputStream(entry).use { input ->
                    val header = ByteArray(8)
                    check(input.read(header) == 8) { "Truncated class in $jar" }
                    (header[6].toInt() and 0xFF) * 256 + (header[7].toInt() and 0xFF)
                }
            }
        }

        val coreJar = jarFile(":kobol-rules-core")
        check(jarMajor(coreJar) == 52) {
            "kobol-rules-core must ship Java 8 bytecode (major 52); found ${jarMajor(coreJar)}."
        }

        val coreReferences = java.util.zip.ZipFile(coreJar).use { zip ->
            zip.entries().asSequence()
                .filter { it.name.endsWith(".class") }
                .mapNotNull { entry ->
                    val text = zip.getInputStream(entry).use { it.readBytes() }
                        .toString(Charsets.ISO_8859_1)
                    if (text.contains("org/drools") || text.contains("org/kie")) entry.name else null
                }
                .toList()
        }
        check(coreReferences.isEmpty()) {
            "kobol-rules-core must not reference Drools or KIE types: $coreReferences"
        }

        val droolsJar = jarFile(":kobol-rules-drools")
        check(jarMajor(droolsJar) == 61) {
            "kobol-rules-drools must ship Java 17 bytecode (major 61); found ${jarMajor(droolsJar)}."
        }

        val coreDependents = project(":kobol-rules-drools")
            .configurations
            .flatMap { it.dependencies }
            .filterIsInstance<org.gradle.api.artifacts.ProjectDependency>()
            .filter { it.path == ":kobol-rules-core" }
        check(coreDependents.isNotEmpty()) {
            "kobol-rules-drools must depend on kobol-rules-core."
        }

        println("kobol-rules-core: Java 8 rule boundary gate passed.")
        println("kobol-rules-drools: Java 17 rule boundary gate passed.")
    }
}

tasks.register("verifyBytecode") {
    description = "Run bytecode, jar content, dependency, and rules boundary gates for all modules."
    group = "verification"
    dependsOn("verifyRulesBoundary")
    dependsOn(subprojects.flatMap {
        listOf(
            it.tasks.named("verifyBytecode"),
            it.tasks.named("verifyJarContents"),
            it.tasks.named("verifyDependencies")
        )
    })
}
