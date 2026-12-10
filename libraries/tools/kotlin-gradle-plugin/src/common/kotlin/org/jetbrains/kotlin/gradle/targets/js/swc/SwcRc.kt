/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.swc

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import org.jetbrains.kotlin.js.config.ModuleKind

/**
 * The `.swcrc` written by [GenerateSwcConfig].
 *
 * It has the shape of `SwcConfig.getConfigWhen`, which the JS compiler tests use too, but typed so that its serializer
 * is generated at compile time. `SwcRcTest` fails when the two differ.
 *
 * @see <a href="https://swc.rs/docs/configuration/swcrc">.swcrc reference</a>
 */
@Serializable
internal data class SwcRc(
    @SerialName("\$schema") val schema: String,
    val sourceMaps: Boolean,
    val inputSourceMap: Boolean,
    val exclude: List<String>,
    val jsc: Jsc,
    /** Set for ES modules only. */
    val module: Module?,
    /**
     * `false` for any other module kind: the Kotlin compiler already emits the final module system (AMD/UMD/CommonJS
     * wrappers), so SWC must treat the input as a script and not wrap it into a module once again.
     */
    val isModule: Boolean?,
) {
    @Serializable
    data class Jsc(
        val parser: Parser,
        /**
         * `loose: false` increases the bundle size, but makes interop with `external` code safer (e.g. extending
         * ES6-based `external` classes, where `loose: true` strips the `new` keyword and causes runtime errors).
         */
        val loose: Boolean,
        val externalHelpers: Boolean,
        val target: String,
    )

    @Serializable
    data class Parser(
        val syntax: String,
        val dynamicImport: Boolean,
        val functionBind: Boolean,
        val importMeta: Boolean,
    )

    @Serializable
    data class Module(
        val resolveFully: Boolean,
        val type: String,
        val outFileExtension: String,
    )

    fun toJson(): String = KgpJson.prettyPrintedTwoSpaceIndent.encodeToString(serializer(), this)

    companion object {
        fun create(
            sourceMapEnabled: Boolean,
            target: String,
            includeExternalHelpers: Boolean,
            moduleKind: ModuleKind,
        ): SwcRc {
            val isEsModule = moduleKind === ModuleKind.ES
            return SwcRc(
                schema = "https://swc.rs/schema.json",
                sourceMaps = sourceMapEnabled,
                inputSourceMap = sourceMapEnabled,
                exclude = listOf(".*\\.d\\.m?ts$"),
                jsc = Jsc(
                    parser = Parser(syntax = "ecmascript", dynamicImport = true, functionBind = true, importMeta = true),
                    loose = false,
                    externalHelpers = includeExternalHelpers,
                    target = target,
                ),
                module = if (isEsModule) {
                    Module(resolveFully = true, type = "nodenext", outFileExtension = moduleKind.jsExtension.removePrefix("."))
                } else null,
                isModule = if (isEsModule) null else false,
            )
        }
    }
}
