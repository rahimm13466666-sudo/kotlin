// LANGUAGE: +MultiPlatformProjects

// IGNORE_IR_DESERIALIZATION_TEST: JS_IR
// ISSUE: KT-91417
// ^^^ `JsAdditionalSourceProvider` contributes the same helper functions to each compiled module. Now, due to the changes in IR linking,
//      only the helper function `fail()` from `friend` remains in the deserialized IR, and the one from `common`
//      becomse shadowed. Thus, difference in IR dumps before serialization and after deserialization.


// MODULE: common
// FILE: commonMain.kt
internal annotation class AnnInCommon

// MODULE: friend
// FILE: friendMain.kt
internal annotation class AnnInFriend

// MODULE: main()(friend)(common)
// FILE: main.kt
@AnnInCommon
@AnnInFriend
class A

fun box() = "OK"
