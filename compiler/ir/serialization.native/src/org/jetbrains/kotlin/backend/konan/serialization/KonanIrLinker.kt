/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageIssueSink
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageSupportForLinker
import org.jetbrains.kotlin.backend.common.linkage.partial.createPartialLinkageSupportForLinker
import org.jetbrains.kotlin.backend.common.overrides.IrLinkerFakeOverrideProvider
import org.jetbrains.kotlin.backend.common.serialization.DeserializationStrategyResolver
import org.jetbrains.kotlin.backend.common.serialization.IrModuleDeserializerWithBuiltIns
import org.jetbrains.kotlin.backend.common.serialization.KotlinIrLinker
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.common.serialization.loadableInlineFunctionBodyIndex
import org.jetbrains.kotlin.backend.common.serialization.loadableInlineFunctionParameterBodyIndex
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.IrDiagnosticReporter
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.objcinterop.isObjCClass
import org.jetbrains.kotlin.ir.overrides.IrExternalOverridabilityCondition
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.KotlinMangler
import org.jetbrains.kotlin.ir.util.SymbolTable
import org.jetbrains.kotlin.ir.util.moduleFragment
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.metadata.isForwardDeclarationModule
import org.jetbrains.kotlin.utils.pollFirst
import java.util.LinkedHashMap

class KonanIrLinker(
    configuration: CompilerConfiguration,
    symbolTable: SymbolTable,
    friendModules: Map<KotlinLibrary, Collection<KotlinLibrary>>,
    private val cInteropModuleDeserializerFactory: CInteropModuleDeserializerFactory<*>,
    irDiagnosticReporter: IrDiagnosticReporter,
    private val librariesBeingCached: Map<KotlinLibrary, PartialCacheInfo>,
    externalOverridabilityConditions: List<IrExternalOverridabilityCondition>,
    partialLinkageIssueSink: PartialLinkageIssueSink? = null,
) : KotlinIrLinker(configuration, symbolTable, friendModules) {
    override fun isBuiltInModule(module: IrModuleFragment): Boolean {
        val klib = module.kotlinLibrary ?: return false
        return klib.isNativeStdlib
    }

    override val irMangler: KotlinMangler.IrMangler = KonanManglerIr

    override val partialLinkageSupport: PartialLinkageSupportForLinker = createPartialLinkageSupportForLinker(
        irFactory = symbolTable.irFactory,
        anyClass = anyClass,
        nothingClass = nothingClass,
        diagnosticReporter = irDiagnosticReporter,
        issueSink = partialLinkageIssueSink,
    )

    private val globalDeclarationTable = KonanGlobalDeclarationTable(null)

    override val fakeOverrideBuilder = IrLinkerFakeOverrideProvider(
        fileLocalSymbolProvider = fileLocalSymbolProvider,
        symbolTable = symbolTable,
        mangler = irMangler,
        partialLinkageSupport = partialLinkageSupport,
        platformSpecificClassFilter = K1LazyFakeOverrideClassFilter,
        fakeOverrideDeclarationTable = KonanDeclarationTable(globalDeclarationTable),
        externalOverridabilityConditions = externalOverridabilityConditions,
        isMultipleInheritedImplementationsAllowed = {
            // Properties of ObjC protocols are serialized as final, along with their getters and setters.
            // In case of intersection override, the usual logic of IrLinkerFakeOverrideBuilderStrategy.postProcessGeneratedFakeOverride()
            // will raise AMBIGUOUS_NON_OVERRIDDEN_CALLABLE_MEMBER, since properties in protocols are non-abstract.
            // So such properties are allowed to form intersection overrides without a partial linkage error. Native backend will handle them correctly.
            // However, this predicate is much wider to cover also other similar usecases.
            it.parentAsClass.isObjCClass()
        },
    )

    override fun createModuleDeserializer(
        moduleFragment: IrModuleFragment,
        klib: KotlinLibrary?,
        strategyResolver: DeserializationStrategyResolver,
    ) = when {
        moduleFragment.descriptor.isForwardDeclarationModule -> {
            KonanForwardDeclarationModuleDeserializer(moduleFragment, this)
        }
        klib == null -> {
            error("Expecting kotlin library for module fragment ${moduleFragment.name}")
        }
        klib.isCInteropLibrary() -> {
            cInteropModuleDeserializerFactory.createIrModuleDeserializer(
                moduleFragment,
                klib,
                this,
            )
        }
        else -> {
            val deserializationStrategy = librariesBeingCached[klib]?.strategy ?: CacheDeserializationStrategy.WholeModule
            KonanPartialModuleDeserializer(
                this, moduleFragment, klib, strategyResolver, deserializationStrategy
            )
        }
    }

    fun findKonanModuleDeserializer(library: KotlinLibrary): KonanPartialModuleDeserializer? {
        return when (val deserializer = klibDeserializers[library]) {
            is KonanPartialModuleDeserializer -> deserializer
            is IrModuleDeserializerWithBuiltIns -> deserializer.delegate as? KonanPartialModuleDeserializer
            else -> null
        }
    }

    fun loadInlineFunctionsFromCachedKlibs(compiledModules: List<IrModuleFragment>, intrinsicFunctionsToLoad: List<IrSimpleFunction>) {
        val functionsToLoad = mutableSetOf<IrSimpleFunction>()
        functionsToLoad.addAll(intrinsicFunctionsToLoad)

        for (module in compiledModules) {
            module.acceptVoid(LoadableInlineFunctionCallCollector(functionsToLoad))
        }

        while (true) {
            val function = functionsToLoad.pollFirst() ?: break
            val bodyIndex = function.loadableInlineFunctionBodyIndex ?: continue

            val library = function.moduleFragment.kotlinLibrary!!
            val deserializer = findKonanModuleDeserializer(library)!!
            val fileDeserializationState = deserializer.getFileDeserializationState(function.symbol.signature!!.topLevelSignature())
            with(fileDeserializationState.declarationDeserializer) {
                function.withDeserializeBodies {
                    body = deserializeStatementBody(bodyIndex, function.startOffset) as IrBody
                    function.loadableInlineFunctionBodyIndex = null

                    for (parameter in parameters) {
                        parameter.loadableInlineFunctionParameterBodyIndex?.let { bodyIndex ->
                            parameter.defaultValue = deserializeExpressionBody(bodyIndex, parameter.startOffset)
                            parameter.loadableInlineFunctionParameterBodyIndex = null
                        }
                    }
                }
            }

            deserializeAllReachableTopLevels()
            function.acceptVoid(LoadableInlineFunctionCallCollector(functionsToLoad))
        }
    }

    private class LoadableInlineFunctionCallCollector(
        private val list: MutableSet<IrSimpleFunction>,
    ) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitCall(expression: IrCall) {
            visitInlineableReference(expression.symbol)
            super.visitCall(expression)
        }

        override fun visitFunctionReference(expression: IrFunctionReference) {
            (expression.symbol as? IrSimpleFunctionSymbol)?.let {
                visitInlineableReference(it)
            }
            super.visitFunctionReference(expression)
        }

        private fun visitInlineableReference(symbol: IrSimpleFunctionSymbol) {
            if (!symbol.isBound) return
            val function = symbol.owner
            if (function.isInline && function.body == null && function.loadableInlineFunctionBodyIndex != null) {
                list.add(function)
            }
        }
    }
}
