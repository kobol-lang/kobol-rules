pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("com.gradleup.nmcp.settings") version "1.6.2"
}

rootProject.name = "kobol-rules"

nmcpSettings {
    centralPortal {
        username = System.getenv("MAVEN_CENTRAL_USERNAME").orEmpty()
        password = System.getenv("MAVEN_CENTRAL_PASSWORD").orEmpty()
        publicationName = "kobol-rules"
    }
}

include("kobol-rules-core")
include("kobol-rules-drools")
