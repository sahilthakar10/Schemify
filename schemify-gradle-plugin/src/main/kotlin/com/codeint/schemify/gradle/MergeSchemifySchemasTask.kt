package com.codeint.schemify.gradle

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Merges per-module `schemify_schemas.json` files into a single unified output.
 *
 * Cross-module polymorphic schemas (same `schemaId` with `oneOf`) are automatically
 * merged by unioning their `oneOf` arrays. Duplicate `schemaId` values for
 * non-polymorphic schemas cause a build failure.
 */
abstract class MergeSchemifySchemasTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:Optional
    abstract val schemifyOutputDir: DirectoryProperty

    @get:OutputFile
    abstract val mergedOutputFile: RegularFileProperty

    @get:Input
    abstract val schemifyModuleNames: SetProperty<String>

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun merge() {
        val outputDir = schemifyOutputDir.get().asFile
        val activeModules = schemifyModuleNames.get()
        val gson = GsonBuilder().create()
        val listType = object : TypeToken<List<Map<String, Any?>>>() {}.type

        val entriesBySchemaId = linkedMapOf<String, MutableList<Pair<String, Map<String, Any?>>>>()

        outputDir.listFiles()
            ?.filter { it.isDirectory && it.name in activeModules }
            ?.sorted()
            ?.forEach { moduleDir ->
                val file = File(moduleDir, "schemify_schemas.json")
                if (file.exists()) {
                    val parsed: List<Map<String, Any?>> = gson.fromJson(file.readText(), listType)
                    parsed.forEach { entry ->
                        val id = entry["schemaId"] as? String ?: return@forEach
                        entriesBySchemaId.getOrPut(id) { mutableListOf() }
                            .add(moduleDir.name to entry)
                    }
                    logger.lifecycle("  Collected ${parsed.size} schema(s) from :${moduleDir.name}")
                }
            }

        if (entriesBySchemaId.isEmpty()) {
            throw GradleException(
                "No schemify_schemas.json files found in any subproject.\n" +
                    "Make sure at least one module applies the 'com.codeint.schemify.module' plugin " +
                    "and has classes annotated with @DataSchema or @SchemaUnion."
            )
        }

        val merged = mutableListOf<Map<String, Any?>>()

        entriesBySchemaId.forEach { (schemaId, moduleEntries) ->
            if (moduleEntries.size == 1) {
                merged.add(moduleEntries.first().second)
                return@forEach
            }

            @Suppress("UNCHECKED_CAST")
            val allHaveOneOf = moduleEntries.all { (_, entry) ->
                (entry["schemaDefinition"] as? Map<String, Any?>)?.containsKey("oneOf") == true
            }
            if (!allHaveOneOf) {
                val modules = moduleEntries.joinToString { it.first }
                throw GradleException(
                    "Duplicate schemaId '$schemaId' detected across modules: $modules\n" +
                        "Fix: ensure each @DataSchema uses a unique schemaId, or use " +
                        "@SchemaUnion + @SchemaVariant for intentional cross-module polymorphism."
                )
            }

            val combinedOneOf = mutableListOf<Any>()
            val seenDiscriminators = mutableMapOf<String, String>()
            var description = ""

            moduleEntries.forEach { (moduleName, entry) ->
                @Suppress("UNCHECKED_CAST")
                val def = entry["schemaDefinition"] as? Map<String, Any?>
                @Suppress("UNCHECKED_CAST")
                val oneOf = (def?.get("oneOf") as? List<Map<String, Any?>>) ?: emptyList()

                oneOf.forEach { variant ->
                    @Suppress("UNCHECKED_CAST")
                    val constValue = (variant["properties"] as? Map<String, Any?>)
                        ?.values?.filterIsInstance<Map<String, Any?>>()
                        ?.mapNotNull { it["const"] as? String }
                        ?.firstOrNull()

                    if (constValue != null) {
                        val previousModule = seenDiscriminators[constValue]
                        if (previousModule != null) {
                            throw GradleException(
                                "Duplicate variant '$constValue' for schemaId '$schemaId' " +
                                    "contributed by both '$previousModule' and '$moduleName'.\n" +
                                    "Fix: each @SchemaVariant type value must be unique across all modules."
                            )
                        }
                        seenDiscriminators[constValue] = moduleName
                    }
                    combinedOneOf.add(variant)
                }

                if (description.isEmpty()) {
                    @Suppress("UNCHECKED_CAST")
                    val desc = (entry["metaData"] as? Map<String, Any?>)?.get("description") as? String
                    if (!desc.isNullOrEmpty()) description = desc
                }
            }

            merged.add(
                linkedMapOf(
                    "schemaId" to schemaId,
                    "schemaDefinition" to linkedMapOf(
                        "\$id" to "#$schemaId",
                        "\$schema" to "https://json-schema.org/draft/2020-12/schema",
                        "type" to "object",
                        "oneOf" to combinedOneOf,
                        "additionalProperties" to false,
                    ),
                    "status" to "APPROVED",
                    "associatedKeys" to emptyList<String>(),
                    "metaData" to linkedMapOf("description" to description),
                )
            )
            logger.lifecycle(
                "  Merged ${combinedOneOf.size} variant(s) into schemaId '$schemaId' " +
                    "from modules: ${moduleEntries.map { it.first }}"
            )
        }

        val outputFile = mergedOutputFile.get().asFile
        outputFile.parentFile?.mkdirs()
        outputFile.writeText(
            GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(merged)
        )
        logger.lifecycle("Merged ${merged.size} schema(s) -> ${outputFile.path}")
    }
}
