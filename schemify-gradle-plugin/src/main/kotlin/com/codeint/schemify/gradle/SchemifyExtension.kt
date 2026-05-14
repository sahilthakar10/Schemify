package com.codeint.schemify.gradle

import org.gradle.api.provider.Property

/**
 * Optional DSL for configuring the Schemify root plugin.
 *
 * ```kotlin
 * schemify {
 *     kspTaskName.set("kspAppProductionDebugKotlin")
 * }
 * ```
 */
abstract class SchemifyExtension {
    /**
     * The KSP task name to depend on in each schemify module.
     * Default: `kspDebugKotlin`.
     */
    abstract val kspTaskName: Property<String>
}
