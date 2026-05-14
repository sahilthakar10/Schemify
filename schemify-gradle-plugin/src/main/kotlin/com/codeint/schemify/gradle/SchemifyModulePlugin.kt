package com.codeint.schemify.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Applied to individual modules that contain Schemify-annotated classes.
 *
 * What it does:
 *  1. Applies the KSP Gradle plugin (if not already applied).
 *  2. Adds `schemify-annotations` as an `implementation` dependency.
 *  3. Adds `schemify-processor` as a `ksp` dependency.
 *  4. Passes `intermediateDir` to the KSP processors.
 *
 * Usage in a module's build.gradle.kts:
 * ```kotlin
 * plugins {
 *     id("com.codeint.schemify.module")
 * }
 * ```
 */
class SchemifyModulePlugin : Plugin<Project> {

    companion object {
        private const val SDK_GROUP = "com.codeint.schemify"
        private const val SDK_VERSION = "1.0.0"
    }

    override fun apply(project: Project) {
        if (!project.plugins.hasPlugin("com.google.devtools.ksp")) {
            project.plugins.apply("com.google.devtools.ksp")
        }

        val schemifyOutputDir = project.rootProject.layout.buildDirectory
            .dir("generated/schemify/${project.name}")
            .get().asFile

        project.afterEvaluate {
            val kspExtension = project.extensions.findByName("ksp")
            if (kspExtension != null) {
                val argMethod = kspExtension.javaClass.getMethod("arg", String::class.java, String::class.java)
                argMethod.invoke(kspExtension, "intermediateDir", schemifyOutputDir.absolutePath)
            }

            val annotationsDep = project.rootProject.findProject(":schemify-annotations")
                ?.let { project.dependencies.project(mapOf("path" to ":schemify-annotations")) }
                ?: project.dependencies.create("$SDK_GROUP:schemify-annotations:$SDK_VERSION")

            val processorDep = project.rootProject.findProject(":schemify-processor")
                ?.let { project.dependencies.project(mapOf("path" to ":schemify-processor")) }
                ?: project.dependencies.create("$SDK_GROUP:schemify-processor:$SDK_VERSION")

            project.dependencies.add("implementation", annotationsDep)

            val kspConfigs = project.configurations.names.filter { name ->
                name == "ksp" || (name.startsWith("ksp") && !name.contains("Test") &&
                    !name.contains("AndroidTest") && !name.endsWith("Kotlin") &&
                    name != "kspProcessorClasspath")
            }
            if (kspConfigs.isEmpty()) {
                project.dependencies.add("ksp", processorDep)
            } else {
                kspConfigs.forEach { configName ->
                    try {
                        project.dependencies.add(configName, processorDep)
                    } catch (_: Exception) {}
                }
            }
        }

        project.extensions.extraProperties.set("isSchemifyModule", true)
    }
}
