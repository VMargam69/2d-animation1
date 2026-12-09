package com.example.engine

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Strongly-typed JNI bridge to the embedded C++ PocketPy v2.2.0 (MIT) engine (`libframecraft_py.so`).
 *
 * Maintains strict 4-way synchronization with:
 *  - `app/src/main/cpp/pocketpy_jni.cpp`
 *  - `FpyApiRegistry.kt`
 *  - `FrameCraftPythonEngine.kt`
 */
object NativePythonBridge {

    data class FpyOperation(
        val op: String = "",
        val args: Map<String, Any?> = emptyMap()
    ) {
        fun str(key: String, default: String = ""): String =
            when (val v = args[key]) {
                null -> default
                is String -> v
                else -> v.toString()
            }

        fun num(key: String, default: Float = 0f): Float =
            when (val v = args[key]) {
                is Number -> v.toFloat()
                is String -> v.toFloatOrNull() ?: default
                else -> default
            }

        fun intVal(key: String, default: Int = 0): Int =
            when (val v = args[key]) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull() ?: default
                else -> default
            }

        fun bool(key: String, default: Boolean = false): Boolean =
            when (val v = args[key]) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> v.equals("true", ignoreCase = true) || v == "1"
                else -> default
            }
    }

    data class PythonExecutionResult(
        val ok: Boolean = false,
        val engine: String = "PocketPy 2.2.0",
        val opCount: Int = 0,
        val budgetExceeded: Boolean = false,
        val stdout: String = "",
        val error: String = "",
        val ops: List<FpyOperation> = emptyList()
    )

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val resultAdapter = moshi.adapter(PythonExecutionResult::class.java)

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    var nativeLoadError: String? = null
        private set

    /**
     * Optional test-only executor hook so host JVM unit tests can feed or verify PocketPy results
     * when Android's ARM/x86_64 `.so` library cannot be loaded on a desktop JVM.
     */
    @Volatile
    internal var testExecutorOverride: ((script: String, summary: String, charsCsv: String) -> String)? = null

    @Volatile
    internal var lastAnimationsCatalogCsvForTest: String = ""

    init {
        try {
            System.loadLibrary("framecraft_py")
            isNativeLoaded = true
        } catch (t: Throwable) {
            isNativeLoaded = false
            nativeLoadError = t.message ?: t.javaClass.simpleName
        }
    }

    private external fun nativeGetVersion(): String
    private external fun nativeGetBoundCommandCount(): Int
    private external fun nativeExecuteScript(
        script: String,
        sceneSummary: String,
        characterListCsv: String,
        animationsCatalogCsv: String
    ): String

    fun engineVersion(): String =
        if (isNativeLoaded) {
            runCatching { nativeGetVersion() }.getOrDefault("PocketPy 2.2.0 (MIT)")
        } else {
            "PocketPy 2.2.0 (NDK)"
        }

    fun nativeBoundCommandCount(): Int =
        if (isNativeLoaded) {
            runCatching { nativeGetBoundCommandCount() }.getOrDefault(FpyApiRegistry.commands.size)
        } else {
            FpyApiRegistry.commands.size
        }

    /**
     * Strips optional Markdown ```python ... ``` fences pasted straight from AI chats
     * so users never hit syntax errors on pasted Markdown code blocks.
     */
    fun sanitizePythonInput(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.contains("```")) return trimmed
        val fenceRegex = Regex("```(?:python|py)?\\s*\\n([\\s\\S]*?)\\n```", RegexOption.IGNORE_CASE)
        val match = fenceRegex.find(trimmed)
        if (match != null) {
            return match.groupValues[1].trim()
        }
        return trimmed
            .removePrefix("```python")
            .removePrefix("```py")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    /**
     * Executes [rawScript] inside PocketPy v2.2.0 (MIT) with 3s watchdog & 500-op sandbox budget.
     */
    fun execute(
        rawScript: String,
        sceneSummary: String = "",
        characterListCsv: String = "",
        animationsCatalogCsv: String = FpyApiRegistry.buildAnimationCatalogCsv()
    ): PythonExecutionResult {
        val cleaned = sanitizePythonInput(rawScript)
        if (cleaned.isBlank()) {
            return PythonExecutionResult(
                ok = false,
                engine = engineVersion(),
                error = "Script is empty. Write or paste a Python `fpy` script first."
            )
        }
        val compatScript = PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(cleaned)
        lastAnimationsCatalogCsvForTest = animationsCatalogCsv

        val rawJson = try {
            val override = testExecutorOverride
            when {
                override != null -> override(compatScript, sceneSummary, characterListCsv)
                isNativeLoaded -> nativeExecuteScript(compatScript, sceneSummary, characterListCsv, animationsCatalogCsv)
                else -> return PythonExecutionResult(
                    ok = false,
                    engine = engineVersion(),
                    error = "Native PocketPy engine (libframecraft_py.so) is not loaded on this runtime: ${nativeLoadError ?: "unknown"}"
                )
            }
        } catch (t: Throwable) {
            return PythonExecutionResult(
                ok = false,
                engine = engineVersion(),
                error = "Native PocketPy JNI failure: ${t.message ?: t.javaClass.simpleName}"
            )
        }

        return runCatching {
            resultAdapter.fromJson(rawJson) ?: PythonExecutionResult(
                ok = false,
                engine = engineVersion(),
                error = "Failed to decode PocketPy execution response."
            )
        }.getOrElse { err ->
            PythonExecutionResult(
                ok = false,
                engine = engineVersion(),
                error = "PocketPy result JSON parse error: ${err.message}"
            )
        }
    }
}
