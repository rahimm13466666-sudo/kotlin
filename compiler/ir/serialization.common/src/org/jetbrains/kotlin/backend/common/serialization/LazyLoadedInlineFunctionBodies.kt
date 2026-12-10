/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.irAttribute

class LoadableInlineFunctionBody(
    val bodyIndex: Int,
    val declarationDeserializer: IrDeclarationDeserializer,
)

var IrSimpleFunction.loadableInlineFunctionBody: LoadableInlineFunctionBody? by irAttribute(copyByDefault = false)
var IrValueParameter.loadableInlineFunctionParameterBody: LoadableInlineFunctionBody? by irAttribute(copyByDefault = false)
