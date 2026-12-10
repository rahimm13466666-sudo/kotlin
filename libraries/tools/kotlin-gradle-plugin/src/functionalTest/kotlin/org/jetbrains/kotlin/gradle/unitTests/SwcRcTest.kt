/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.kotlin.gradle.targets.js.swc.SwcRc
import org.jetbrains.kotlin.js.config.ModuleKind
import org.jetbrains.kotlin.platform.js.SwcConfig
import kotlin.test.Test
import kotlin.test.assertEquals

class SwcRcTest {

    @Test
    fun `SwcRc matches SwcConfig for every input`() {
        // The JS compiler tests write `.swcrc` from SwcConfig. A change there has to be made in SwcRc too.
        for (moduleKind in ModuleKind.entries) {
            for (sourceMapEnabled in listOf(true, false)) {
                for (includeExternalHelpers in listOf(true, false)) {
                    val expected = SwcConfig.getConfigWhen(sourceMapEnabled, "es2015", includeExternalHelpers, moduleKind)
                    val actual = SwcRc.create(sourceMapEnabled, "es2015", includeExternalHelpers, moduleKind)
                    // compared as text, so the key order has to match as well
                    assertEquals(
                        expected.toJsonElement().toString(),
                        Json.parseToJsonElement(actual.toJson()).toString(),
                        "moduleKind=$moduleKind, sourceMapEnabled=$sourceMapEnabled, includeExternalHelpers=$includeExternalHelpers",
                    )
                }
            }
        }
    }

    @Test
    fun `an ES module config keeps its JSON shape`() {
        assertEquals(
            """
            {
              "${'$'}schema": "https://swc.rs/schema.json",
              "sourceMaps": true,
              "inputSourceMap": true,
              "exclude": [
                ".*\\.d\\.m?ts$"
              ],
              "jsc": {
                "parser": {
                  "syntax": "ecmascript",
                  "dynamicImport": true,
                  "functionBind": true,
                  "importMeta": true
                },
                "loose": false,
                "externalHelpers": true,
                "target": "es2015"
              },
              "module": {
                "resolveFully": true,
                "type": "nodenext",
                "outFileExtension": "mjs"
              }
            }
            """.trimIndent(),
            SwcRc.create(sourceMapEnabled = true, target = "es2015", includeExternalHelpers = true, moduleKind = ModuleKind.ES).toJson(),
        )
    }

    @Test
    fun `a non-ES config is a script`() {
        val json = SwcRc.create(sourceMapEnabled = false, target = "es5", includeExternalHelpers = true, moduleKind = ModuleKind.UMD)
            .toJson()
        val config = Json.parseToJsonElement(json) as JsonObject
        assertEquals(JsonPrimitive(false), config["isModule"])
        assertEquals(null, config["module"])
    }

    /** Only the value types SwcConfig builds its map from. */
    private fun Any.toJsonElement(): JsonElement = when (this) {
        is Map<*, *> -> JsonObject(entries.associate { (key, value) -> key as String to value!!.toJsonElement() })
        is Array<*> -> JsonArray(map { it!!.toJsonElement() })
        is Boolean -> JsonPrimitive(this)
        is String -> JsonPrimitive(this)
        else -> error("Unexpected ${javaClass.name} in SwcConfig")
    }
}
