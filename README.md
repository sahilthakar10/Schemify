# Schemify

**Generate JSON Schema from Kotlin data classes at compile time.**

Schemify is a KSP (Kotlin Symbol Processing) annotation processor that turns annotated Kotlin classes into [JSON Schema Draft 2020-12](https://json-schema.org/draft/2020-12/schema) files automatically. No manual JSON authoring required.

---

## Why Schemify?

- **Code is the source of truth** -- schemas are derived from your Kotlin models, not maintained separately
- **Compile-time generation** -- schemas are produced during the build, not at runtime
- **Backend validation** -- generated schemas can be pushed to your backend to validate configurations before they reach production
- **Backward compatibility enforcement** -- type changes or removed mandatory fields require a new schema version
- **Zero runtime overhead** -- annotations are `SOURCE` retention, processor runs only at compile time

---

## Table of Contents

1. [Installation](#installation)
2. [Quick Start](#quick-start)
3. [Annotations Reference](#annotations-reference)
4. [Common Patterns](#common-patterns)
5. [Output Format](#output-format)
6. [Type Mapping Reference](#type-mapping-reference)
7. [Multi-Module Support](#multi-module-support)
8. [Gradle Plugin Reference](#gradle-plugin-reference)
9. [Compatibility](#compatibility)
10. [Sample App](#sample-app)
11. [Common Mistakes](#common-mistakes)
12. [License](#license)

---

## Installation

### Step 1: Add the Schemify plugin to your root `build.gradle.kts`

```kotlin
buildscript {
    repositories {
        mavenCentral()  // or mavenLocal() for local development
    }
    dependencies {
        classpath("com.codeint.schemify:schemify-gradle-plugin:1.0.0")
        classpath("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:<your-ksp-version>")
    }
}

apply(plugin = "com.codeint.schemify.root")
```

### Step 2: Apply the module plugin in each module that has schema classes

```kotlin
// app/build.gradle.kts or any feature module
apply(plugin = "com.codeint.schemify.module")
```

That's it. The plugin automatically:
- Applies KSP
- Adds `schemify-annotations` as an `implementation` dependency
- Adds `schemify-processor` as a `ksp` dependency
- Configures the output directory

### Step 3: Add `mavenCentral()` to your repositories (if not already present)

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}
```

---

## Quick Start

Annotate a Kotlin data class and build:

```kotlin
import com.codeint.schemify.annotations.DataSchema

@DataSchema(schemaId = "product_widget")
data class ProductWidget(
    val title: String,
    val price: Double,
    val inStock: Boolean,
)
```

Run the build:

```bash
./gradlew generateSchemas
```

Generated output (`schemify_schemas.json`):

```json
{
  "schemaId": "product_widget",
  "schemaDefinition": {
    "$id": "#product_widget",
    "$schema": "https://json-schema.org/draft/2020-12/schema",
    "type": "object",
    "properties": {
      "title":   { "type": "string"  },
      "price":   { "type": "number"  },
      "inStock": { "type": "boolean" }
    },
    "required": ["title", "price", "inStock"],
    "additionalProperties": false
  },
  "status": "APPROVED",
  "associatedKeys": [],
  "metaData": { "description": "" }
}
```

**Key rule:** Non-nullable properties go into `required` automatically. Make a field nullable (`String?`) and it disappears from `required`.

---

## Annotations Reference

### `@DataSchema`

Marks a class for JSON Schema generation.

```kotlin
@DataSchema(schemaId = "product_widget")
data class ProductWidget(...)
```

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `schemaId` | `String` | Yes | Unique identifier. Written as `#<schemaId>` in the `$id` field. |

**Rules:**
- `schemaId` must be unique across the entire project -- duplicates cause a compile error.
- Multiple classes may share a `schemaId` -- their properties are merged into one schema.

---

### `@SchemaField`

Customizes an individual property. Properties without this annotation are included using their variable name and inferred type.

```kotlin
@SchemaField(
    key          = "base_url",
    description  = "Primary API base URL",
    regex        = ["^https://.*"],
    min          = 1.0,
    max          = 100.0,
    defaultValue = "https://api.example.com",
    deprecated   = true,
)
val baseUrl: String
```

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `key` | `String` | field name | Override the JSON key name. |
| `type` | `String` | `""` (inferred) | Explicitly override the schema type. |
| `description` | `String` | `""` | Human-readable description. |
| `deprecated` | `Boolean` | `false` | Marks the property as deprecated. |
| `regex` | `Array<String>` | `[]` | Regex patterns for string validation. |
| `min` | `Double` | unset | Minimum value constraint (numeric types). |
| `max` | `Double` | unset | Maximum value constraint (numeric types). |
| `defaultValue` | `String` | `""` | Default value hint in the schema. |

**Key name priority:**
1. `@SchemaField(key = "...")` (highest)
2. `@SerializedName("...")` (Gson)
3. `@SerialName("...")` (kotlinx.serialization)
4. Kotlin property name (fallback)

---

### `@SchemaInfo`

Adds a human-readable description to a schema's `metaData` block.

```kotlin
@DataSchema(schemaId = "network_config")
@SchemaInfo(description = "Controls all outbound network settings")
data class NetworkConfig(...)
```

| Parameter | Type | Description |
|-----------|------|-------------|
| `description` | `String` | Written to `metaData.description` in the output. |

Works with both `@DataSchema` and `@SchemaUnion`. Without it, `description` defaults to an empty string.

---

### `@SchemaUnion` + `@Variant`

Generates discriminator-based `oneOf` schemas for polymorphic types.

#### Pattern A: Sealed interface with inline variants

```kotlin
@SchemaUnion(
    schemaId = "payment_method_schema",
    variants = [
        Variant("credit_card",   CreditCard::class),
        Variant("paypal",        PayPal::class),
        Variant("bank_transfer", BankTransfer::class),
    ],
)
sealed interface PaymentMethod

data class CreditCard(
    @SchemaField(key = "card_number", regex = ["^[0-9]{16}$"])
    val cardNumber: String,
    @SchemaField(regex = ["^[0-9]{3}$"])
    val cvv: String,
) : PaymentMethod

data class PayPal(val email: String) : PaymentMethod

data class BankTransfer(val iban: String, val bic: String) : PaymentMethod
```

#### Pattern B: Open class with `@SchemaVariant` (cross-module)

```kotlin
// In core/shared module:
@SchemaUnion(schemaId = "delivery_method_schema")
open class DeliveryMethod

// In any feature module:
@SchemaVariant(parentClass = DeliveryMethod::class, type = "standard")
data class StandardDelivery(
    @SchemaField(key = "estimated_days") val estimatedDays: Int,
) : DeliveryMethod()

@SchemaVariant(parentClass = DeliveryMethod::class, type = "express")
data class ExpressDelivery(
    @SchemaField(key = "estimated_hours") val estimatedHours: Int,
    val priority: String,
) : DeliveryMethod()
```

**`@SchemaUnion` Parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `schemaId` | `String` | -- | Unique schema identifier. |
| `discriminator` | `String` | `"type"` | JSON field name for variant selection. |
| `variants` | `Array<Variant>` | `[]` | Inline variant declarations. |
| `generateGsonAdapter` | `Boolean` | `false` | Auto-generate a Gson TypeAdapter. |

**`@Variant` Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `type` | `String` | Discriminator value, e.g. `"credit_card"`. |
| `clazz` | `KClass<*>` | The concrete variant class. |

**`@SchemaVariant` Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `type` | `String` | Discriminator value. |
| `parentClass` | `KClass<*>` | The base class annotated with `@SchemaUnion`. |

> **WARNING:** The discriminator field (`"type": { "const": "..." }`) is auto-injected into every variant. Do NOT define a `type` field in variant classes manually.

---

## Common Patterns

### Simple flat schema

```kotlin
@DataSchema(schemaId = "banner_config")
data class BannerConfig(
    val title: String,
    val subtitle: String?,
    val imageUrl: String,
)
```

Output: `required: ["title", "imageUrl"]` -- `subtitle` excluded because it's nullable.

### Nested objects

```kotlin
@DataSchema(schemaId = "store_page")
data class StorePage(
    val storeId: String,
    val details: StoreDetails,  // auto-inlined recursively
)

data class StoreDetails(
    val name: String,
    val address: StoreAddress,
)

data class StoreAddress(val city: String, val pincode: String)
```

Nested types are inlined automatically. No annotation needed on nested classes.

### Lists and arrays

```kotlin
@DataSchema(schemaId = "product_feed")
data class ProductFeed(
    val tags: List<String>,       // { "type": "array", "items": { "type": "string" } }
    val scores: List<Double>,     // { "type": "array", "items": { "type": "number" } }
    val items: List<ProductItem>, // { "type": "array", "items": { "type": "object", ... } }
)
```

### Enum properties

```kotlin
enum class WidgetTheme { LIGHT, DARK, SYSTEM }

@DataSchema(schemaId = "theme_config")
data class ThemeConfig(val theme: WidgetTheme)
// Output: { "type": "string", "enum": ["LIGHT", "DARK", "SYSTEM"] }
```

### Map properties

```kotlin
@DataSchema(schemaId = "settings")
data class Settings(
    val config: Map<String, String>,  // { "type": "object", "additionalProperties": { "type": "string" } }
    val scores: Map<String, Int>,     // { "type": "object", "additionalProperties": { "type": "integer" } }
)
```

### Map-based root schema

When your class extends `HashMap<K, V>`, the schema uses `additionalProperties` at the root:

```kotlin
@DataSchema(schemaId = "slot_action_map")
@SchemaInfo(description = "Map of slot names to actions")
class SlotActionMap : HashMap<String, NotificationAction>()
```

### Polymorphic as inline property

Reference a `@SchemaUnion` type as a property and its `oneOf` is inlined automatically:

```kotlin
@DataSchema(schemaId = "checkout_config")
data class CheckoutConfig(
    val orderId: String,
    val paymentMethod: PaymentMethod,  // oneOf inlined here
)
```

---

## Output Format

Every entry in `schemify_schemas.json` follows this envelope:

```json
{
  "schemaId": "<schemaId>",
  "schemaDefinition": {
    "$id": "#<schemaId>",
    "$schema": "https://json-schema.org/draft/2020-12/schema",
    "type": "object",
    "properties": { ... },
    "required": [ ... ],
    "additionalProperties": false
  },
  "status": "APPROVED",
  "associatedKeys": [],
  "metaData": {
    "description": "<from @SchemaInfo or empty string>"
  }
}
```

| Field | Value |
|-------|-------|
| `$id` | `"#<schemaId>"` -- the `#` prefix is added automatically. |
| `$schema` | Always `"https://json-schema.org/draft/2020-12/schema"`. |
| `status` | Always `"APPROVED"`. |
| `associatedKeys` | Always `[]` -- reserved for future use. |
| `metaData` | Always present. `description` is empty string if `@SchemaInfo` is absent. |

The root `schemify_schemas.json` is a JSON array of these envelope objects.

---

## Type Mapping Reference

### Kotlin to JSON Schema

| Kotlin Type | JSON Schema Output |
|-------------|-------------------|
| `String`, `Char` | `{ "type": "string" }` |
| `Int`, `Long`, `Short`, `Byte`, `Number` | `{ "type": "integer" }` |
| `Float`, `Double` | `{ "type": "number" }` |
| `Boolean` | `{ "type": "boolean" }` |
| `List<T>`, `Array<T>` | `{ "type": "array", "items": <T schema> }` |
| `Map<K, V>`, `HashMap<K, V>` | `{ "type": "object", "additionalProperties": <V schema> }` |
| Enum class | `{ "type": "string", "enum": ["A", "B", ...] }` |
| Nested data class | `{ "type": "object", "properties": { ... } }` |
| `Color` | `{ "type": "string" }` |
| `JsonObject` | `{ "type": "object" }` |
| Sealed type with `@SchemaUnion` | `{ "type": "object", "oneOf": [ ... ] }` |

---

## Multi-Module Support

Schemify supports multi-module Android/Kotlin projects. Each module runs KSP independently, and the root `generateSchemas` task merges all per-module outputs into one file.

### How it works

```
Module A (KSP) --> build/generated/schemify/moduleA/schemify_schemas.json
Module B (KSP) --> build/generated/schemify/moduleB/schemify_schemas.json
Module C (KSP) --> build/generated/schemify/moduleC/schemify_schemas.json
                            |
                    generateSchemas (merge task)
                            |
                            v
                build/generated/schemify/schemify_schemas.json
```

### Cross-module polymorphism

When multiple modules contribute entries with the same `schemaId` (via `@SchemaVariant`), the merge task unions their `oneOf` arrays:

```
:core       --> @SchemaUnion(schemaId = "action_schema") on base class
:feature-a  --> @SchemaVariant(type = "deep_link") 
:feature-b  --> @SchemaVariant(type = "web_url")
                            |
                    merge task unions oneOf
                            |
              "action_schema" with oneOf: [deep_link, web_url]
```

### Validation

- Duplicate `schemaId` across modules for non-polymorphic schemas causes a build failure.
- Duplicate discriminator values (`type`) within the same polymorphic schema causes a build failure.

---

## Gradle Plugin Reference

### `com.codeint.schemify.root`

Applied to the root project. Registers the `generateSchemas` merge task.

```kotlin
apply(plugin = "com.codeint.schemify.root")
```

**DSL:**

```kotlin
schemify {
    kspTaskName.set("kspAppProductionDebugKotlin")  // default: "kspDebugKotlin"
}
```

**Task: `generateSchemas`**

```bash
# Default output
./gradlew generateSchemas
# Output: build/generated/schemify/schemify_schemas.json

# Custom output path (for CI/CD pipelines)
./gradlew generateSchemas -PschemifyOutputFile=/path/to/output.json

# Custom KSP task name
./gradlew generateSchemas -PschemifyKspTask=kspAppProductionDebugKotlin
```

### `com.codeint.schemify.module`

Applied to individual modules that contain annotated classes.

```kotlin
apply(plugin = "com.codeint.schemify.module")
```

This automatically:
- Applies the KSP Gradle plugin
- Adds `schemify-annotations` as `implementation`
- Adds `schemify-processor` as `ksp`
- Configures `intermediateDir` for the KSP processor

---

## Compatibility

| Dependency | Supported Versions |
|------------|-------------------|
| Kotlin | 1.9+ |
| KSP | Any version matching your Kotlin version |
| AGP (Android Gradle Plugin) | 7.x, 8.x, 9.x |
| Gradle | 7.x, 8.x, 9.x |
| JVM | 11+ |
| Android minSdk | 21+ |

### How compatibility is achieved

- **`schemify-annotations`**: Compiled with JVM 11 target + Kotlin API 1.9. Zero transitive dependencies (no forced `kotlin-stdlib` version). Works with any Kotlin version.
- **`schemify-processor`**: KSP API is `compileOnly` -- your project's KSP version is used, not ours.
- **`schemify-gradle-plugin`**: No AGP dependency. Uses only standard Gradle APIs.

---

## Sample App

The `sample-app/` module demonstrates every annotation pattern:

| File | Pattern |
|------|---------|
| `01_SimpleFlatSchema.kt` | Basic `@DataSchema` with auto-inferred types |
| `02_NestedObjects.kt` | Recursive object inlining |
| `03_ListsAndArrays.kt` | `List<T>` to `array` with typed items |
| `04_EnumProperties.kt` | Kotlin enum to `string` + `enum` values |
| `05_NullableProperties.kt` | Nullable types excluded from `required` |
| `06_CustomKeysAndValidation.kt` | `@SchemaField` with key, regex, min/max, description, deprecated, defaultValue |
| `07_MapProperties.kt` | `Map<K,V>` to `additionalProperties` |
| `08_PolymorphicSealed.kt` | `@SchemaUnion` with inline `Variant(...)` |
| `09_PolymorphicOpenClass.kt` | `@SchemaUnion` + `@SchemaVariant` (cross-module) |
| `10_MapBasedRootSchema.kt` | Class extending `HashMap` with polymorphic values |
| `11_FullEndToEnd.kt` | All annotations combined in one realistic config |

Build the sample:

```bash
./gradlew :sample-app:kspDebugKotlin
# Output: sample-app/build/generated/schemify/sample-app/schemify_schemas.json
```

---

## Schema Lifecycle

### New schema creation

1. Annotate your data class with `@DataSchema`.
2. Build -- the schema is extracted automatically.
3. Upload the generated JSON to your backend.
4. Map the configuration key to the schema in your console.

### Modifying existing schemas

| Change | Allowed? | Action |
|--------|----------|--------|
| Add optional field (`val x: String?`) | Yes | Safe -- older versions ignore unknown fields. |
| Add mandatory field (`val x: String`) | No | Older app versions can't handle the new required field. |
| Remove optional field | Yes | Safe -- the field was never required. |
| Remove mandatory field | No | Existing app versions expect it and will crash. |
| Change field type (e.g. `String` to `Int`) | No | Create a new schema with a new `schemaId`. |

---

## Common Mistakes

### Duplicate schemaId

```kotlin
// Compile error -- duplicate schemaId
@DataSchema(schemaId = "widget_config")
data class WidgetConfigV1(...)

@DataSchema(schemaId = "widget_config")  // same id
data class SomethingElse(...)
```

**Fix:** Use a unique `schemaId` per conceptually distinct schema.

### Defining the discriminator field manually

```kotlin
// Do NOT add 'type' to variant classes
data class CreditCard(
    val type: String,         // causes duplicate -- processor auto-injects this
    val cardNumber: String,
) : PaymentMethod
```

**Fix:** Remove the `type` field. The processor injects `"type": { "const": "..." }` automatically.

### Adding mandatory fields to existing schemas

```kotlin
// Old schema
@DataSchema(schemaId = "feature_v1")
data class FeatureConfig(val isEnabled: Boolean)

// Adding a mandatory field -- BREAKS older app versions
data class FeatureConfig(
    val isEnabled: Boolean,
    val threshold: Int,       // mandatory -- old apps don't know about this
)
```

**Fix:** Add only nullable/optional fields: `val threshold: Int? = null`.

---

## License

MIT License. See [LICENSE](LICENSE) for details.
