/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.json

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AnyToJsonElementTest {

    private data class PlainOptions(val modules: Boolean, val exportName: String?)

    @Serializable
    private data class SerializableOptions(val modules: Boolean)

    @Test
    fun `null map values are kept`() {
        assertEquals(
            buildJsonObject {
                put("modules", true)
                put("exportName", JsonNull)
            },
            anyToJsonElement(mapOf("modules" to true, "exportName" to null)),
        )
    }

    @Test
    fun `a primitive array is written as a JSON array`() {
        assertEquals(
            buildJsonArray { add(80); add(443) },
            anyToJsonElement(intArrayOf(80, 443)),
        )
    }

    @Test
    fun `any other object is rejected with its type named`() {
        val message = assertFailsWith<IllegalStateException> { anyToJsonElement(PlainOptions(modules = true, exportName = null)) }.message
        assertEquals(
            "Cannot write ${PlainOptions::class.java.name} to package.json as a custom field. Pass a Map, a list or a primitive value instead.",
            message,
        )
    }

    @Test
    fun `a Serializable class is rejected too`() {
        // its serializer is not looked up at runtime: a typed value belongs in a typed model, not in an `Any` field
        assertFailsWith<IllegalStateException> { anyToJsonElement(SerializableOptions(modules = true)) }
    }
}
