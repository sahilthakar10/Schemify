package com.codeint.schemify.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Applied to the root project. Registers a `generateSchemas` task that:
 *  1. Auto-detects all subprojects that applied `com.codeint.schemify.module`.
 *  2. Triggers their KSP tasks.
 *  3. Merges all per-module `schemify_schemas.json` into one unified file.
 *
 * Usage in root build.gradle.kts:
 * ```kotlin
 * plugins {
 *     id("com.codeint.schemify.root")
 * }
 * ```
 */
class SchemifyRootPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val extension = project.extensions.create("schemify", SchemifyExtension::class.java)

        val mergeTask = project.tasks.register("generateSchemas", MergeSchemifySchemasTask::class.java) { task ->
            task.description = "Merges all per-module schemify_schemas.json into one file"
            task.group = "schemify"

            task.schemifyOutputDir.set(
                project.layout.buildDirectory.dir("generated/schemify")
            )

            val overridePath = project.findProperty("schemifyOutputFile") as? String
            if (overridePath != null) {
                task.mergedOutputFile.set(project.file(overridePath))
            } else {
                task.mergedOutputFile.set(
                    project.layout.buildDirectory.file("generated/schemify/schemify_schemas.json")
                )
            }
        }

        project.gradle.projectsEvaluated {
            val kspTaskName = (project.findProperty("schemifyKspTask") as? String)
                ?: extension.kspTaskName.getOrElse("kspDebugKotlin")

            val schemifyModules = project.subprojects.filter { sub ->
                sub.extensions.extraProperties.has("isSchemifyModule") &&
                    sub.extensions.extraProperties.get("isSchemifyModule") == true
            }

            val moduleNames = schemifyModules.map { it.name }.toSet()

            mergeTask.configure { task ->
                task.schemifyModuleNames.set(moduleNames)

                schemifyModules.forEach { sub ->
                    val kspTask = sub.tasks.findByName(kspTaskName)
                        ?: sub.tasks.findByName("kspDebugKotlin")
                    if (kspTask != null) {
                        task.dependsOn(kspTask)
                    }
                }
            }
        }
    }
}
