/**
 * ── Use Case 4: Enum Properties ──────────────────────────────────────────────
 *
 * Kotlin enum classes map to `{ "type": "string", "enum": ["A", "B", ...] }`.
 *
 * Expected output:
 * ```json
 * "theme": { "type": "string", "enum": ["LIGHT", "DARK", "SYSTEM"] }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema

enum class WidgetTheme { LIGHT, DARK, SYSTEM }

@DataSchema(schemaId = "theme_config")
data class ThemeConfig(
    val theme: WidgetTheme,
    val fallback: WidgetTheme?,  // nullable → not required
)
