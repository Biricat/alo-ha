package app.marumaru

// shortcut: llama.cpp isn't linked into the iOS app yet (its XCFramework comes next); iPhones use Apple Intelligence.
actual fun openModelsRun() = false

actual suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit): Unit = error("Open models aren't on iPhone yet.")
