// LANGUAGE: +RichErrors
// DUMP_IR
// IGNORE_IR_DESERIALIZATION_TEST: ANY
//   ^^^ KT-91653 IR: add serialization support for rich errors
// IGNORE_BACKEND: JS_IR, JS_IR_ES6, WASM, WASM_JS, WASM_WASI, NATIVE
//   ^^^ KT-91653 IR: add serialization support for rich errors

interface Reader<T> {
    fun read(x: T | RichError)
}

fun interface StringReader : Reader<String> {
    override fun read(x: String | RichError)
}

error class Err

var result = ""

fun box(): String {
    val reader = StringReader { if (it is String) result += it }
    reader.read("O")
    reader.read(Err())
    reader.read("K")
    return result
}
