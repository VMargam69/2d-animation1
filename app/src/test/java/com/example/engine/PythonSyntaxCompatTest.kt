package com.example.engine

import com.example.model.CharacterCategory
import com.example.model.CharacterRigDefinition
import com.example.model.ProjectDocument
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies the PocketPy v2.2.0 upgrade and Bulletproof Syntax Compat Rewriter
 * (`PythonSyntaxCompatRewriter` + C++ `pk_compat_rewriter.hpp` parity):
 *  - 2-level & 3-level nested `for` loops, single-line loops, trailing commas, 1-tuples
 *  - Standalone multi-level assignment unpacking (`(...)` & `[...]`)
 *  - List, dict, set, and generator comprehensions (1-level, 2-level, `if` filters, multi-`for`)
 *  - f-String comprehension interpolation rewriting (`{x:.1f}` -> `{_pk_c0[0]:.1f}`)
 *  - Strict negative guards (`.x`, `x=val`, `"x"`, `#` comments, `x_pos`, malformed parens)
 *  - End-to-end `FrameCraftPythonEngine.dryRun` & `NativePythonBridge` verification
 */
class PythonSyntaxCompatTest {

    @After
    fun tearDown() {
        NativePythonBridge.testExecutorOverride = null
    }

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from CWD=${File(".").absolutePath}")
    }

    @Test
    fun rewritesEnumerateNestedTupleWithExactBodyIndentation() {
        val input = """
            pts = [(0.2, 0.6, 1.0), (0.8, 0.6, 1.2)]
            for idx, (cx, cz, ch) in enumerate(pts):
                fpy.add_keyframe("Hero", t=idx * 1.5, x=cx, y=cz, scale=ch)
                print(idx, cx)
        """.trimIndent()

        val expected = """
            pts = [(0.2, 0.6, 1.0), (0.8, 0.6, 1.2)]
            for idx, _pk_u0 in enumerate(pts):
                cx, cz, ch = _pk_u0
                fpy.add_keyframe("Hero", t=idx * 1.5, x=cx, y=cz, scale=ch)
                print(idx, cx)
        """.trimIndent()

        val actual = PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(input)
        assertEquals(expected, actual)
        assertEquals(actual, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(actual))
    }

    @Test
    fun rewritesTwoAndThreeLevelNestedForLoopsAndSingleLineNestedLoop() {
        val threeLevel = """
            for i, (a, (b, (c, d))) in items:
                fpy.move("Hero", x=a + b, y=c + d)
        """.trimIndent()

        val expectedThreeLevel = """
            for i, _pk_u0 in items:
                a, _pk_u1 = _pk_u0
                b, _pk_u2 = _pk_u1
                c, d = _pk_u2
                fpy.move("Hero", x=a + b, y=c + d)
        """.trimIndent()

        assertEquals(expectedThreeLevel, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(threeLevel))

        val singleLineDeep = "for i, (a, (b, c)) in items: do_work(a, b, c)"
        val expectedSingleLine = """
            for i, _pk_u0 in items:
                a, _pk_u1 = _pk_u0
                b, c = _pk_u1
                do_work(a, b, c)
        """.trimIndent()

        assertEquals(expectedSingleLine, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(singleLineDeep))

        val trailingAndSingleTuple = """
            for idx, (a, b,) in enumerate(pairs):
                print(idx, a, b)
            for (solo,) in ones:
                print(solo)
        """.trimIndent()

        val expectedTrailing = """
            for idx, _pk_u0 in enumerate(pairs):
                a, b = _pk_u0
                print(idx, a, b)
            for _pk_u1 in ones:
                solo, = _pk_u1
                print(solo)
        """.trimIndent()

        assertEquals(expectedTrailing, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(trailingAndSingleTuple))
    }

    @Test
    fun rewritesMultipleNestedGroupsAndDeepNesting() {
        val multiGroup = """
            for (a, b), (c, d) in pairs:
                fpy.move("Hero", x=a + c, y=b + d)
        """.trimIndent()

        val expectedMulti = """
            for _pk_u0, _pk_u1 in pairs:
                a, b = _pk_u0
                c, d = _pk_u1
                fpy.move("Hero", x=a + c, y=b + d)
        """.trimIndent()

        assertEquals(expectedMulti, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(multiGroup))

        val deep = """
            for idx, (name, (x, y)) in enumerate(actors):
              fpy.add_character(name=name, x=x, y=y)
        """.trimIndent()

        val expectedDeep = """
            for idx, _pk_u0 in enumerate(actors):
              name, _pk_u1 = _pk_u0
              x, y = _pk_u1
              fpy.add_character(name=name, x=x, y=y)
        """.trimIndent()

        assertEquals(expectedDeep, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(deep))
    }

    @Test
    fun rewritesStandaloneMultiLevelAssignmentUnpackingAndSkipsNonAssignments() {
        val input = """
            if True:
                a, (b, (c, d)) = row
                (x, y), z = pair
                head, [m, n] = seq
                fn(pos=(1, 2), color="cyan")
                flag = a == (1, 2)
                ok = a != (3, 4)
                arr[0] = (5, 6)
                total += (1, 2)
        """.trimIndent()

        val expected = """
            if True:
                a, _pk_u0 = row
                b, _pk_u1 = _pk_u0
                c, d = _pk_u1
                _pk_u2, z = pair
                x, y = _pk_u2
                head, _pk_u3 = seq
                m, n = _pk_u3
                fn(pos=(1, 2), color="cyan")
                flag = a == (1, 2)
                ok = a != (3, 4)
                arr[0] = (5, 6)
                total += (1, 2)
        """.trimIndent()

        val actual = PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(input)
        assertEquals(expected, actual)
        assertEquals(actual, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(actual))
    }

    @Test
    fun rewritesListDictSetAndGeneratorComprehensionsWithFiltersAndMultiFor() {
        val listComp = "xs = [x + y for i, (x, y) in enumerate(pts) if x > 0.2 and y == 0.6]"
        assertEquals(
            "xs = [_pk_c0[0] + _pk_c0[1] for i, _pk_c0 in enumerate(pts) if _pk_c0[0] > 0.2 and _pk_c0[1] == 0.6]",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(listComp)
        )

        val twoLevelDict = "lookup = {k: a + c for k, (a, (b, c)) in rows if b != 0}"
        assertEquals(
            "lookup = {k: _pk_c0[0] + _pk_c0[1][1] for k, _pk_c0 in rows if _pk_c0[1][0] != 0}",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(twoLevelDict)
        )

        val setComp = "uniq = {x * 2 for (x, y) in pairs}"
        assertEquals(
            "uniq = {_pk_c0[0] * 2 for _pk_c0 in pairs}",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(setComp)
        )

        val genComp = "total = sum(x * y for i, (x, y) in enumerate(pts))"
        assertEquals(
            "total = sum(_pk_c0[0] * _pk_c0[1] for i, _pk_c0 in enumerate(pts))",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(genComp)
        )

        val multiFor = "grid = [(i, x, z) for i, (x, y) in enumerate(groups) for (z, w) in y if z > x]"
        assertEquals(
            "grid = [(i, _pk_c0[0], _pk_c1[0]) for i, _pk_c0 in enumerate(groups) for _pk_c1 in _pk_c0[1] if _pk_c1[0] > _pk_c0[0]]",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(multiFor)
        )
    }

    @Test
    fun rewritesFStringComprehensionsWhileProtectingLiteralTextAndFormatSpecs() {
        val fstrComp = """labels = [f"Node_{i}_{x:.1f}" for i, (x, y) in enumerate(pts)]"""
        assertEquals(
            """labels = [f"Node_{i}_{_pk_c0[0]:.1f}" for i, _pk_c0 in enumerate(pts)]""",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(fstrComp)
        )

        // Ensure literal "x", escaped "{{x}}", and hex format spec ":x" are NEVER corrupted
        val hexAndEscaped = """tags = [f"x={{x}}_{n:x}_{x + y}" for n, (x, y) in enumerate(pts)]"""
        assertEquals(
            """tags = [f"x={{x}}_{n:x}_{_pk_c0[0] + _pk_c0[1]}" for n, _pk_c0 in enumerate(pts)]""",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(hexAndEscaped)
        )
    }

    @Test
    fun preservesNegativeGuardsAttributesKwargsStringsCommentsAndMalformedInputs() {
        val guardedComp = """res = [make(x=x, color=y, tag="x", dot=obj.x, other=x_pos + max_x) for i, (x, y) in enumerate(pts)]"""
        assertEquals(
            """res = [make(x=_pk_c0[0], color=_pk_c0[1], tag="x", dot=obj.x, other=x_pos + max_x) for i, _pk_c0 in enumerate(pts)]""",
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(guardedComp)
        )

        val untouched = """
            # for i, (a, b) in enumerate(items):
            note = "for i, (a, b) in enumerate(items):"
            doc = ""${'"'}
            for i, (a, b) in enumerate(items):
                vals = [f"{a}" for (a, b) in pts]
            ""${'"'}
            doc2 = '''
            for (x, y), z in nested_pairs:
                a, (b, c) = row
            '''
            for i, item in enumerate(list(zip(xs, ys))):
                print(i, item)
        """.trimIndent()

        assertEquals(
            "Strings, comments, and flat loops must pass through untouched",
            untouched,
            PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(untouched)
        )

        // Malformed / unbalanced parens and extreme depth (>16) must never hang or throw
        val malformed = "for i, ((a, b in items:\n    pass\nxs = [x for i, ((x, y in pts]"
        assertEquals(malformed, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(malformed))

        val extremeDepth = "for " + "(".repeat(22) + "a, b" + ")".repeat(22) + " in items:\n    pass"
        val out = PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(extremeDepth)
        assertTrue(out.isNotEmpty())
    }

    @Test
    fun handlesCrlfTabsTrailingCommentsAndNestedLoopsWithoutCollision() {
        val crlfInput =
            "for i, (ax, ay) in enumerate(zip(xs, ys)):  # outer\r\n" +
            "\t# inner comment\r\n" +
            "\tfor j, (bx, by) in enumerate(pts):\r\n" +
            "\t\tprint(i, ax, ay, j, bx, by)"

        val expected =
            "for i, _pk_u0 in enumerate(zip(xs, ys)):  # outer\n" +
            "\tax, ay = _pk_u0\n" +
            "\t# inner comment\n" +
            "\tfor j, _pk_u1 in enumerate(pts):\n" +
            "\t\tbx, by = _pk_u1\n" +
            "\t\tprint(i, ax, ay, j, bx, by)"

        assertEquals(expected, PythonSyntaxCompatRewriter.rewriteNestedTupleForLoops(crlfInput))
    }

    @Test
    fun verifyPocketPyV220HeadersCppWiringAndDryRunEndToEnd() {
        val headerSrc = resolveAppFile("src/main/cpp/pocketpy/pocketpy.h").readText()
        assertTrue("pocketpy.h must be upgraded to PK_VERSION 2.2.0", headerSrc.contains("""#define PK_VERSION""") && headerSrc.contains(""""2.2.0""""))

        val jniSrc = resolveAppFile("src/main/cpp/pocketpy_jni.cpp").readText()
        assertTrue("pocketpy_jni.cpp must include pk_compat_rewriter.hpp", jniSrc.contains("""#include "pk_compat_rewriter.hpp""""))
        assertTrue("pocketpy_jni.cpp must invoke pk_compat::rewriteNestedTupleForLoops", jniSrc.contains("pk_compat::rewriteNestedTupleForLoops("))

        val rewriterCpp = resolveAppFile("src/main/cpp/pk_compat_rewriter.hpp").readText()
        assertTrue("C++ rewriter must define kMaxNestingDepth = 16", rewriterCpp.contains("kMaxNestingDepth = 16"))
        assertTrue("C++ rewriter must include comprehension rewriter", rewriterCpp.contains("rewriteComprehensions("))
        assertTrue("C++ rewriter must include f-string interpolation rewriter", rewriterCpp.contains("rewriteFStringInterpolation("))

        assertFalse("JNI must not reference removed linalg module", jniSrc.contains("import linalg"))
        assertFalse("JNI must not reference removed colorcvt module", jniSrc.contains("import colorcvt"))
        for (tpl in FpyApiRegistry.proTemplates) {
            assertFalse("Template ${tpl.id} must not import removed linalg", tpl.code.contains("linalg"))
            assertFalse("Template ${tpl.id} must not import removed colorcvt", tpl.code.contains("colorcvt"))
        }

        // End-to-end Dry-Run check through FrameCraftPythonEngine + NativePythonBridge
        var capturedScript = ""
        NativePythonBridge.testExecutorOverride = { script, _, _ ->
            capturedScript = script
            """
            {
              "ok": true,
              "engine": "PocketPy 2.2.0",
              "opCount": 2,
              "budgetExceeded": false,
              "stdout": "Node_0_0.3",
              "error": "",
              "ops": [
                {"op":"add_character","args":{"name":"Hero","x":0.3,"y":0.65,"scale":1.0,"orientation":"FRONT","preset":"IDLE","expression":"HAPPY","start":0.0,"duration":0.0,"character_id":""}},
                {"op":"add_text","args":{"text":"Node_0_0.3","x":0.5,"y":0.85,"start":0.0,"duration":2.0,"style":"SUBTITLE","color":"#FFFFFF","font_size":1.0}}
              ]
            }
            """.trimIndent()
        }

        val combinedScript = """
            import fpy
            pts = [(0.3, 0.65), (0.7, 0.65)]
            labels = [f"Node_{i}_{x:.1f}" for i, (x, y) in enumerate(pts)]
            first_x, (first_y, scale) = (0.3, (0.65, 1.0))
            for idx, (cx, (cy, sc)) in enumerate([(0.3, (0.65, 1.0))]):
                fpy.add_character("Hero", x=cx, y=cy, scale=sc)
            fpy.add_text(labels[0])
        """.trimIndent()

        val report = FrameCraftPythonEngine.dryRun(
            rawScript = combinedScript,
            currentProject = ProjectDocument(name = "Compat Test"),
            existingCharacters = listOf(CharacterRigDefinition(id = "r1", name = "Hero", category = CharacterCategory.DESI)),
            existingMediaAssets = emptyList()
        )
        assertTrue("Dry-run should succeed with zero false red errors: ${report.error}", report.isValid)
        assertEquals("PocketPy 2.2.0", report.engineName)
        assertTrue("Comprehension f-string must rewrite to _pk_c0[0]", capturedScript.contains("""f"Node_{i}_{_pk_c0[0]:.1f}" for i, _pk_c0 in enumerate(pts)"""))
        assertTrue("Standalone assignment must flatten cleanly", capturedScript.contains("first_x, _pk_u0 = (0.3, (0.65, 1.0))"))
        assertTrue("Nested for loop must use non-colliding _pk_u1/_pk_u2", capturedScript.contains("for idx, _pk_u1 in enumerate"))
    }
}
