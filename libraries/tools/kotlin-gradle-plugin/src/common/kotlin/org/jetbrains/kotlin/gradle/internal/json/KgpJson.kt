/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * Pre-configured [Json] instances for use inside the Kotlin Gradle Plugin.
 *
 * Note: kotlinx-serialization is relocated to
 * `org.jetbrains.kotlin.gradle.internal.kotlinx.serialization` in the fat jar.
 * All KGP code should use these instances rather than creating its own [Json] objects,
 * so that serialization configuration is centralized.
 * The exception is a published format whose exact bytes older Kotlin versions depend on, such as
 * `kotlin-project-structure-metadata.json`: its instance sits next to its DTOs and sets every option itself,
 * so a change here can't alter it.
 */
@OptIn(ExperimentalSerializationApi::class)
internal object KgpJson {
    /**
     * Default instance: lenient parser that ignores unknown JSON keys and coerces invalid
     * enum/primitive values to their defaults.
     * Produces compact (non-pretty) JSON output.
     *
     * Use for reading JSON from external/cached sources where forward-compatibility matters.
     */
    val default: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
    }

    /**
     * As [default], but also accepts unquoted keys and values, comments and trailing commas. For files written by
     * people or other tools, such as a `package.json`, where a quirk the format's own tooling tolerates must not
     * fail the build.
     */
    val lenient: Json = Json(default) {
        isLenient = true
        allowComments = true
        allowTrailingComma = true
    }

    /**
     * Pretty-printed instance for human-readable output (config files, diagnostics, etc.).
     * Inherits all leniency settings from [default].
     */
    val prettyPrinted: Json = Json(default) {
        prettyPrint = true
    }

    /**
     * As [prettyPrinted], with the two-space indent of the npm ecosystem. npm writes `package-lock.json` with the
     * indent it finds in `package.json`, so another indent here would change a lock file the user has committed.
     */
    val prettyPrintedTwoSpaceIndent: Json = Json(prettyPrinted) {
        prettyPrintIndent = "  "
    }
}

/** kotlinx-serialization fails on a leading byte order mark. */
internal fun String.removeBom(): String = removePrefix("\uFEFF")

/**
 * Converts the values build authors pass to `PackageJson.customField` as `Any?`, which can only be written at runtime.
 *
 * Only JSON-like values are accepted: maps, collections, arrays and primitives. A null, nested ones included, is kept
 * as the build author set it. Anything else fails, so a typo or private state never ends up in a generated file.
 */
internal fun anyToJsonElement(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Char -> JsonPrimitive(value.toString())
    is Map<*, *> -> buildJsonObject {
        value.forEach { (k, v) -> put(k.toString(), anyToJsonElement(v)) }
    }
    is Iterable<*> -> buildJsonArray {
        value.forEach { add(anyToJsonElement(it)) }
    }
    is Array<*> -> anyToJsonElement(value.asList())
    is Enum<*> -> JsonPrimitive(value.name)
    is CharSequence -> JsonPrimitive(value.toString())
    else -> primitiveArrayToJsonElement(value)
        ?: error("Cannot write ${value.javaClass.name} to package.json as a custom field. Pass a Map, a list or a primitive value instead.")
}

/** `null` unless [value] is an IntArray, BooleanArray or another primitive array, which are not `Array<*>`. */
private fun primitiveArrayToJsonElement(value: Any): JsonElement? {
    if (!value.javaClass.isArray) return null
    return buildJsonArray {
        for (i in 0 until java.lang.reflect.Array.getLength(value)) {
            add(anyToJsonElement(java.lang.reflect.Array.get(value, i)))
        }
    }
}

