plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
}

// Target JVM 11 for maximum Gradle daemon compatibility.
// Gradle 7.x+ runs on JVM 11+, Gradle 8.5+ on JVM 17+.
// JVM 11 covers the widest range.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

val sdkGroup = project.findProperty("SDK_GROUP") as String
val sdkVersion = project.findProperty("SDK_VERSION") as String

dependencies {
    // compileOnly — KSP gradle plugin is only needed for type reference (KspExtension).
    // The consumer project provides the actual KSP plugin at runtime.
    compileOnly(libs.ksp.gradle)

    // Gson is used by the merge task for JSON parsing
    implementation(libs.gson)
}

gradlePlugin {
    plugins {
        create("schemifyModule") {
            id = "com.codeint.schemify.module"
            implementationClass = "com.codeint.schemify.gradle.SchemifyModulePlugin"
            displayName = "Schemify Module Plugin"
            description = "Configures a module for Schemify JSON Schema generation"
        }
        create("schemifyRoot") {
            id = "com.codeint.schemify.root"
            implementationClass = "com.codeint.schemify.gradle.SchemifyRootPlugin"
            displayName = "Schemify Root Plugin"
            description = "Registers the generateSchemas merge task"
        }
    }
}

publishing {
    publications {
        afterEvaluate {
            publications.withType<MavenPublication>().configureEach {
                groupId = sdkGroup
                version = sdkVersion
            }
        }
    }
}
