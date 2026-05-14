plugins {
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
}

// Target JVM 11 — the lowest common denominator for Android projects.
// This ensures the annotations jar works in any project regardless of their JVM target.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    withSourcesJar()
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        // Use Kotlin 1.9 API level for maximum backward compatibility.
        // Annotations are simple enough that they don't need newer Kotlin features.
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_9)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_9)
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            groupId = project.findProperty("SDK_GROUP") as String
            artifactId = "schemify-annotations"
            version = project.findProperty("SDK_VERSION") as String
            from(components["java"])

            // Remove kotlin-stdlib from published dependencies.
            // Every Kotlin project already has kotlin-stdlib — forcing a version would
            // create conflicts for projects using older Kotlin versions.
            pom.withXml {
                val depsNode = asNode().get("dependencies") as? groovy.util.NodeList ?: return@withXml
                val toRemove = mutableListOf<groovy.util.Node>()
                (depsNode.firstOrNull() as? groovy.util.Node)?.children()?.forEach { child ->
                    val dep = child as? groovy.util.Node ?: return@forEach
                    val artifactId = (dep.get("artifactId") as? groovy.util.NodeList)?.text()
                    if (artifactId == "kotlin-stdlib") {
                        toRemove.add(dep)
                    }
                }
                toRemove.forEach { it.parent().remove(it) }
            }

            // Suppress Gradle module metadata so only the clean POM is used.
            // This prevents .module file from re-adding kotlin-stdlib as a dependency.
            suppressPomMetadataWarningsFor("runtimeElements")
        }
    }
}

tasks.withType<GenerateModuleMetadata>().configureEach {
    // Don't publish Gradle module metadata for annotations — the POM is sufficient.
    // This ensures consumers only see the POM (with no kotlin-stdlib dependency).
    enabled = false
}
