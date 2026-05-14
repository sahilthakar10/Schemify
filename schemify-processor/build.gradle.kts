plugins {
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
}

// Target JVM 11 — the processor runs inside KSP which runs in the Gradle daemon,
// but targeting 11 avoids bytecode compatibility issues when the annotations jar
// is pulled transitively.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    withSourcesJar()
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    // The processor needs annotations + PropertyType at runtime for reflection lookups.
    // This is safe because the annotations jar has zero transitive dependencies (no kotlin-stdlib forced).
    implementation(project(":schemify-annotations"))

    // compileOnly — KSP provides these at runtime. Using compileOnly avoids
    // forcing a specific KSP version on consumers.
    compileOnly(libs.ksp.api)
    compileOnly(libs.kotlinpoet.ksp)

    // Gson is used by the processor for JSON I/O
    implementation(libs.gson)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            groupId = project.findProperty("SDK_GROUP") as String
            artifactId = "schemify-processor"
            version = project.findProperty("SDK_VERSION") as String
            from(components["java"])
        }
    }
}
