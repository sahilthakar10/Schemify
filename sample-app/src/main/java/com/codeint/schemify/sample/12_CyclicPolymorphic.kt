/**
 * ── Use Case 12: Cyclic Polymorphic Reference ────────────────────────────────
 *
 * A base class with its own properties, annotated with @SchemaUnion. Child
 * variants inherit the base properties AND one variant references the base
 * class again — creating a cycle.
 *
 * Tests 3 things:
 *   1. Base class properties (id, isVisible, margin) appear in every variant
 *   2. children: List<UIComponent> emits $ref instead of infinite recursion
 *   3. No StackOverflowError
 *
 *   UIComponent (base, has id/isVisible/margin)
 *     ├── TextUIComponent       → has text, font_size + inherited props
 *     ├── ImageUIComponent      → has url, alt_text + inherited props
 *     └── ContainerUIComponent  → has direction, children: List<UIComponent> ← CYCLIC
 *
 * Expected: children produces { "type": "array", "items": { "$ref": "#ui_component_schema" } }
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo
import com.codeint.schemify.annotations.SchemaUnion
import com.codeint.schemify.annotations.SchemaVariant

@SchemaUnion(schemaId = "ui_component_schema")
@SchemaInfo(description = "Recursive UI component tree")
open class UIComponent(
    val id: String,
    val isVisible: Boolean,
    val margin: Int?,
)

@SchemaVariant(parentClass = UIComponent::class, type = "text")
data class TextUIComponent(
    val text: String,
    @SchemaField(key = "font_size", min = 8.0, max = 72.0)
    val fontSize: Int,
) : UIComponent()

@SchemaVariant(parentClass = UIComponent::class, type = "image")
data class ImageUIComponent(
    val url: String,
    @SchemaField(key = "alt_text")
    val altText: String?,
) : UIComponent()

@SchemaVariant(parentClass = UIComponent::class, type = "container")
data class ContainerUIComponent(
    val direction: String,
    val children: List<UIComponent>,  // ← Cyclic: $ref to #ui_component_schema
) : UIComponent()
