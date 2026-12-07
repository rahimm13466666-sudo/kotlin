// LANGUAGE: +ContextParameters
// WITH_STDLIB
// WITH_COROUTINES

// IGNORE_IR_DESERIALIZATION_TEST: JS_IR, NATIVE
// ISSUE: KT-91417
// ^^^ `WITH_COROUTINES` contributes the same helper functions to each compiled module. Now, due to the changes in IR linking,
//      only the helper function `handleResultContinuation()` from `lib` remains in the deserialized IR, and the one from `lib`
//      becomse shadowed. Thus, difference in IR dumps before serialization and after deserialization.

// MODULE: lib
// FILE: A.kt

package a

context(string: String)
suspend fun f() = string

// MODULE: main(lib)
// FILE: B.kt

import helpers.*
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

fun box(): String {
    var result: String = "fail"
    val block: suspend () -> String = {
        with("OK") { a.f() }
    }
    block.startCoroutine(handleResultContinuation { value ->
        result = value
    })
    return result
}
