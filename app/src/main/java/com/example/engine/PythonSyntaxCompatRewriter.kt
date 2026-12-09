package com.example.engine

/**
 * Pure-Kotlin parity implementation of the C++ PocketPy v2.2.0 Bulletproof Syntax Compat Rewriter
 * (`app/src/main/cpp/pk_compat_rewriter.hpp`).
 *
 * Handles:
 *  1. Bracket-scoped list (`[...]`), dict/set (`{...}`), and generator (`(...)`) comprehensions
 *     containing nested tuple/list unpacking (1-level, 2-level+, multi-`for`, `if` filters, and
 *     f-string `{...}` interpolation expressions) using unique `_pk_c0..` temps while protecting
 *     `.attr` accesses, keyword argument names (`color=x`), plain strings, `#` comments, and partial
 *     identifier matches (`x_pos`).
 *  2. Iterative multi-level `for` loop unpacking (2-level, 3-level+, single-line loops, trailing
 *     commas `(a, b,)`, 1-tuples `(a,)`, and trailing `#` comments) using unique `_pk_u0..` temps.
 *  3. Standalone multi-level assignment unpacking (`a, (b, (c, d)) = row`, `(x, y), z = pair`,
 *     `a, [b, c] = row`) while leaving comparisons (`==`), augmented assignments (`+=`), and
 *     function-call keyword arguments (`fn(a=(1, 2))`) untouched.
 */
object PythonSyntaxCompatRewriter {

    private const val MAX_NESTING_DEPTH = 16

    private class Counter(var value: Int = 0)

    private data class WorkItem(
        val tempVar: String,
        val innerExpr: String,
        val depth: Int,
        val forceSingleTuple: Boolean
    )

    private data class CompClause(
        val rawTarget: String,
        val iterableExpr: String,
        val ifTail: String,
        val hasNested: Boolean
    )

    fun rewriteNestedTupleForLoops(rawSource: String): String {
        if (rawSource.isEmpty()) return rawSource

        val normalized = rawSource.replace("\r\n", "\n").replace("\r", "\n")

        // Pass 1: Bracket-scoped comprehension & generator unpacking (including f-strings & multi-for)
        val compCounter = Counter(0)
        val afterComps = rewriteComprehensions(normalized, compCounter, 0)

        // Pass 2: Iterative multi-level `for` loops & standalone assignment unpacking
        val lines = afterComps.split("\n")
        val outLines = ArrayList<String>(lines.size + 12)

        var inTripleQuote: Char? = null
        val tempCounter = Counter(0)

        for (idx in lines.indices) {
            val line = lines[idx]

            if (inTripleQuote != null) {
                outLines.add(line)
                inTripleQuote = advanceTripleQuoteState(line, inTripleQuote)
                continue
            }

            val headerIndent = leadingWhitespace(line)
            val posAfterIndent = headerIndent.length
            var matchedFor = false
            var forPrefix = ""
            var targetStart = 0

            if (line.regionMatches(posAfterIndent, "for", 0, 3)) {
                val afterFor = posAfterIndent + 3
                if (afterFor < line.length && isForDelimiter(line[afterFor])) {
                    matchedFor = true
                    forPrefix = "for "
                    targetStart = skipSpacesAndTabs(line, afterFor)
                }
            } else if (line.regionMatches(posAfterIndent, "async", 0, 5)) {
                var p = posAfterIndent + 5
                if (p < line.length && (line[p] == ' ' || line[p] == '\t')) {
                    p = skipSpacesAndTabs(line, p)
                    if (line.regionMatches(p, "for", 0, 3)) {
                        val afterFor = p + 3
                        if (afterFor < line.length && isForDelimiter(line[afterFor])) {
                            matchedFor = true
                            forPrefix = "async for "
                            targetStart = skipSpacesAndTabs(line, afterFor)
                        }
                    }
                }
            }

            var rewroteLine = false
            if (matchedFor) {
                val inPos = findTopLevelInKeyword(line, targetStart)
                if (inPos >= 0) {
                    val rawTarget = line.substring(targetStart, inPos).trim()
                    val hasNestedSyntax = rawTarget.contains('(') || rawTarget.contains('[')

                    if (hasNestedSyntax && isValidUnpackTarget(rawTarget)) {
                        val colonPos = findHeaderColon(line, inPos + 2)
                        if (colonPos >= 0) {
                            val iterablePart = line.substring(inPos + 2, colonPos).trim()
                            val afterColon = line.substring(colonPos + 1)
                            val afterColonTrimmed = afterColon.trim()

                            val unpackLines = mutableListOf<String>()
                            val savedCounter = tempCounter.value
                            val (flatTarget, didRewrite) = flattenTargetIterative(rawTarget, tempCounter, unpackLines)

                            if (didRewrite) {
                                val isInlineBody = afterColonTrimmed.isNotEmpty() && !afterColonTrimmed.startsWith("#")
                                if (isInlineBody) {
                                    outLines.add("$headerIndent$forPrefix$flatTarget in $iterablePart:")
                                    val bodyIndent = "$headerIndent    "
                                    for (u in unpackLines) {
                                        outLines.add("$bodyIndent$u")
                                    }
                                    outLines.add("$bodyIndent$afterColonTrimmed")
                                } else {
                                    outLines.add("$headerIndent$forPrefix$flatTarget in $iterablePart:$afterColon")
                                    val bodyIndent = resolveBodyIndent(lines, idx, headerIndent)
                                    for (u in unpackLines) {
                                        outLines.add("$bodyIndent$u")
                                    }
                                }
                                rewroteLine = true
                            } else {
                                tempCounter.value = savedCounter
                            }
                        }
                    }
                }
            } else if (posAfterIndent < line.length && line[posAfterIndent] != '#') {
                val eqPos = findTopLevelSingleEquals(line, posAfterIndent)
                if (eqPos >= 0) {
                    val rawLhs = line.substring(posAfterIndent, eqPos).trim()
                    val rhsPart = line.substring(eqPos + 1)
                    val hasNestedSyntax = rawLhs.contains('(') || rawLhs.contains('[')

                    if (hasNestedSyntax &&
                        rhsPart.trim().isNotEmpty() &&
                        findTopLevelSingleEquals(rhsPart, 0) < 0 &&
                        isValidUnpackTarget(rawLhs) &&
                        isBracketBalanced(rhsPart)
                    ) {
                        val unpackLines = mutableListOf<String>()
                        val savedCounter = tempCounter.value
                        val (flatLhs, didRewrite) = flattenTargetIterative(rawLhs, tempCounter, unpackLines)

                        if (didRewrite && unpackLines.isNotEmpty()) {
                            outLines.add("$headerIndent$flatLhs =$rhsPart")
                            for (u in unpackLines) {
                                outLines.add("$headerIndent$u")
                            }
                            rewroteLine = true
                        } else {
                            tempCounter.value = savedCounter
                        }
                    }
                }
            }

            if (!rewroteLine) {
                outLines.add(line)
            }

            inTripleQuote = advanceTripleQuoteState(line, inTripleQuote)
        }

        return outLines.joinToString("\n")
    }

    private fun isIdentStart(c: Char): Boolean =
        (c in 'a'..'z') || (c in 'A'..'Z') || c == '_'

    private fun isIdentChar(c: Char): Boolean =
        isIdentStart(c) || (c in '0'..'9')

    private fun isValidIdentifier(s: String): Boolean {
        if (s.isEmpty() || !isIdentStart(s[0])) return false
        for (i in 1 until s.length) {
            if (!isIdentChar(s[i])) return false
        }
        return true
    }

    private fun isForDelimiter(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '(' || c == '['

    private fun skipSpacesAndTabs(s: String, start: Int): Int {
        var i = start
        while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
        return i
    }

    private fun leadingWhitespace(s: String): String {
        var i = 0
        while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
        return s.substring(0, i)
    }

    private data class StringPrefixMatch(val quotePos: Int, val isFString: Boolean)

    private fun matchStringPrefix(s: String, pos: Int): StringPrefixMatch? {
        val n = s.length
        if (pos >= n) return null
        if (pos > 0 && isIdentChar(s[pos - 1])) return null

        var isF = false
        var p = pos
        var prefixLen = 0
        while (p < n && prefixLen < 2) {
            when (s[p]) {
                'f', 'F' -> {
                    isF = true
                    p++
                    prefixLen++
                }
                'r', 'R', 'b', 'B', 'u', 'U' -> {
                    p++
                    prefixLen++
                }
                else -> break
            }
        }
        return if (p < n && (s[p] == '"' || s[p] == '\'')) {
            StringPrefixMatch(p, isF)
        } else {
            null
        }
    }

    private fun skipStringFromQuote(s: String, quotePos: Int): Int {
        val n = s.length
        if (quotePos >= n) return n
        val q = s[quotePos]
        val isTriple = quotePos + 2 < n && s[quotePos + 1] == q && s[quotePos + 2] == q
        var i = quotePos + if (isTriple) 3 else 1
        while (i < n) {
            if (s[i] == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (isTriple) {
                if (i + 2 < n && s[i] == q && s[i + 1] == q && s[i + 2] == q) {
                    return i + 3
                }
                i++
            } else {
                if (s[i] == q) return i + 1
                if (s[i] == '\n') return i
                i++
            }
        }
        return n
    }

    private fun advanceTripleQuoteState(line: String, initial: Char?): Char? {
        var state = initial
        var i = 0
        val n = line.length
        while (i < n) {
            if (state != null) {
                if (line[i] == '\\' && i + 1 < n) {
                    i += 2
                    continue
                }
                if (i + 2 < n && line[i] == state && line[i + 1] == state && line[i + 2] == state) {
                    state = null
                    i += 3
                    continue
                }
                i++
                continue
            }

            val c = line[i]
            if (c == '#') return null
            if (c == '"' || c == '\'') {
                if (i + 2 < n && line[i + 1] == c && line[i + 2] == c) {
                    state = c
                    i += 3
                    continue
                }
                i = skipStringFromQuote(line, i)
                continue
            }
            i++
        }
        return state
    }

    private fun isWrappedGroup(s: String): Boolean {
        if (s.length < 2) return false
        val open = s.first()
        val close = s.last()
        if (!((open == '(' && close == ')') || (open == '[' && close == ']'))) return false
        var depth = 0
        for (i in s.indices) {
            when (s[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> {
                    depth--
                    if (depth < 0) return false
                    if (depth == 0 && i + 1 < s.length) return false
                }
            }
        }
        return depth == 0
    }

    private data class SplitResult(
        val parts: List<String>,
        val hasTrailingComma: Boolean,
        val balanced: Boolean
    )

    private fun splitTopLevelCommas(target: String): SplitResult {
        val parts = mutableListOf<String>()
        var hasTrailingComma = false
        var depth = 0
        var start = 0
        for (i in target.indices) {
            when (target[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> {
                    depth--
                    if (depth < 0) return SplitResult(parts, hasTrailingComma = false, balanced = false)
                }
                ',' -> if (depth == 0) {
                    parts.add(target.substring(start, i).trim())
                    start = i + 1
                }
            }
        }
        if (depth != 0) return SplitResult(parts, hasTrailingComma = false, balanced = false)
        val tail = target.substring(start).trim()
        if (tail.isNotEmpty()) {
            parts.add(tail)
        } else if (parts.isNotEmpty()) {
            hasTrailingComma = true
        }
        return SplitResult(parts, hasTrailingComma, balanced = true)
    }

    private fun isValidSimpleTarget(s: String): Boolean {
        if (s.isEmpty() || !isIdentStart(s[0])) return false
        var bracketDepth = 0
        for (c in s) {
            when (c) {
                '[' -> bracketDepth++
                ']' -> {
                    bracketDepth--
                    if (bracketDepth < 0) return false
                }
                else -> if (bracketDepth == 0 && !isIdentChar(c) && c != '.') return false
            }
        }
        return bracketDepth == 0
    }

    private fun isValidUnpackTarget(expr: String, depth: Int = 0): Boolean {
        if (depth > MAX_NESTING_DEPTH) return false
        val t = expr.trim()
        if (t.isEmpty()) return false
        val split = splitTopLevelCommas(t)
        if (!split.balanced || split.parts.isEmpty()) return false

        for (p in split.parts) {
            if (p.isEmpty()) return false
            if (isWrappedGroup(p)) {
                val inner = p.substring(1, p.length - 1).trim()
                if (inner.isEmpty() || !isValidUnpackTarget(inner, depth + 1)) return false
            } else {
                if (!isValidSimpleTarget(p)) return false
            }
        }
        return true
    }

    private fun sequenceUnpackInner(part: String): String? {
        if (!isWrappedGroup(part)) return null
        val inner = part.substring(1, part.length - 1).trim()
        if (inner.isEmpty()) return null
        if (part.first() == '[') return inner
        val split = splitTopLevelCommas(inner)
        if (!split.balanced) return null
        if (split.parts.size > 1 || split.hasTrailingComma) return inner
        if (split.parts.size == 1 && isWrappedGroup(split.parts[0])) return inner
        return null
    }

    private fun flattenTargetIterative(
        targetExpr: String,
        tempCounter: Counter,
        unpackLines: MutableList<String>
    ): Pair<String, Boolean> {
        fun flattenOneLevel(
            expr: String,
            depth: Int,
            forceSingleTuple: Boolean,
            nextQueue: MutableList<WorkItem>
        ): Pair<String, Boolean> {
            val split = splitTopLevelCommas(expr)
            if (!split.balanced || split.parts.isEmpty()) return expr to false

            val flatParts = ArrayList<String>(split.parts.size)
            var levelRewrote = false

            for (part in split.parts) {
                if (isWrappedGroup(part) && depth < MAX_NESTING_DEPTH) {
                    val inner = sequenceUnpackInner(part)
                    if (inner != null) {
                        val isListGroup = part.first() == '['
                        val subSplit = splitTopLevelCommas(inner)
                        val singleSeqUnpack = (subSplit.parts.size == 1) && (isListGroup || subSplit.hasTrailingComma)
                        val tmp = "_pk_u${tempCounter.value++}"
                        flatParts.add(tmp)
                        nextQueue.add(WorkItem(tmp, inner, depth + 1, singleSeqUnpack))
                        levelRewrote = true
                        continue
                    } else {
                        val unwrapped = part.substring(1, part.length - 1).trim()
                        if (unwrapped.isNotEmpty()) {
                            flatParts.add(unwrapped)
                            levelRewrote = true
                            continue
                        }
                    }
                }
                flatParts.add(part)
            }

            val joined = buildString {
                flatParts.forEachIndexed { idx, p ->
                    if (idx > 0) append(", ")
                    append(p)
                }
                if ((split.hasTrailingComma || forceSingleTuple) && flatParts.size == 1) {
                    append(",")
                }
            }
            return joined to levelRewrote
        }

        val pending = mutableListOf<WorkItem>()
        val (flatTop, topRewrote) = flattenOneLevel(targetExpr, 0, false, pending)

        val stack = ArrayDeque<WorkItem>()
        for (item in pending.asReversed()) stack.addLast(item)

        var guardSteps = 0
        while (stack.isNotEmpty() && guardSteps < 256) {
            guardSteps++
            val item = stack.removeLast()
            val children = mutableListOf<WorkItem>()
            val (flatChild, _) = flattenOneLevel(item.innerExpr, item.depth, item.forceSingleTuple, children)
            unpackLines.add("$flatChild = ${item.tempVar}")
            for (c in children.asReversed()) stack.addLast(c)
        }

        return flatTop to topRewrote
    }

    // ============================================================================================
    // PASS 1: Bracket-Scoped Comprehension & Generator Unpack Rewriter (with f-String Support)
    // ============================================================================================

    private fun collectIndexMappings(
        innerExpr: String,
        baseAccess: String,
        outMap: MutableMap<String, String>,
        depth: Int
    ): Boolean {
        if (depth > MAX_NESTING_DEPTH) return false
        val split = splitTopLevelCommas(innerExpr)
        if (!split.balanced || split.parts.isEmpty()) return false

        for ((idx, p) in split.parts.withIndex()) {
            if (p.isEmpty()) return false
            val elemAccess = "$baseAccess[$idx]"
            if (isWrappedGroup(p)) {
                val subInner = sequenceUnpackInner(p)
                if (subInner != null) {
                    if (!collectIndexMappings(subInner, elemAccess, outMap, depth + 1)) return false
                } else {
                    val unwrapped = p.substring(1, p.length - 1).trim()
                    if (!isValidIdentifier(unwrapped)) return false
                    outMap[unwrapped] = elemAccess
                }
            } else {
                if (!isValidIdentifier(p)) return false
                outMap[p] = elemAccess
            }
        }
        return true
    }

    private fun rewriteFStringInterpolation(
        s: String,
        braceStart: Int,
        varMap: Map<String, String>,
        out: StringBuilder,
        depth: Int
    ): Int {
        val n = s.length
        if (braceStart >= n || s[braceStart] != '{') return braceStart
        if (depth > MAX_NESTING_DEPTH) {
            out.append('{')
            return braceStart + 1
        }

        var nest = 0
        var i = braceStart + 1
        var splitPos = -1
        var closePos = -1

        while (i < n) {
            val c = s[i]
            if (c == '"' || c == '\'') {
                i = skipStringFromQuote(s, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> {
                    nest++
                    i++
                    continue
                }
                ')', ']' -> {
                    if (nest > 0) nest--
                    i++
                    continue
                }
                '}' -> {
                    if (nest == 0) {
                        closePos = i
                        break
                    }
                    nest--
                    i++
                    continue
                }
            }
            if (nest == 0 && splitPos < 0) {
                if (c == ':' && !(i + 1 < n && s[i + 1] == '=')) {
                    splitPos = i
                } else if (c == '!' && i + 1 < n && s[i + 1] != '=' &&
                    (s[i + 1] == 'r' || s[i + 1] == 's' || s[i + 1] == 'a')
                ) {
                    splitPos = i
                }
            }
            i++
        }

        if (closePos < 0) {
            out.append(s.substring(braceStart))
            return n
        }

        out.append('{')
        if (splitPos < 0) {
            val exprPart = s.substring(braceStart + 1, closePos)
            out.append(substituteIdentifiers(exprPart, varMap, depth + 1))
        } else {
            val exprPart = s.substring(braceStart + 1, splitPos)
            val formatPart = s.substring(splitPos, closePos)
            out.append(substituteIdentifiers(exprPart, varMap, depth + 1))
            var f = 0
            while (f < formatPart.length) {
                if (formatPart[f] == '{') {
                    if (f + 1 < formatPart.length && formatPart[f + 1] == '{') {
                        out.append("{{")
                        f += 2
                    } else {
                        f = rewriteFStringInterpolation(formatPart, f, varMap, out, depth + 1)
                    }
                } else {
                    out.append(formatPart[f])
                    f++
                }
            }
        }
        out.append('}')
        return closePos + 1
    }

    private fun substituteIdentifiers(
        code: String,
        varMap: Map<String, String>,
        depth: Int = 0
    ): String {
        if (varMap.isEmpty() || code.isEmpty() || depth > MAX_NESTING_DEPTH) return code

        val out = StringBuilder(code.length + 32)
        val n = code.length
        var i = 0

        while (i < n) {
            val c = code[i]

            if (c == '#') {
                while (i < n && code[i] != '\n') out.append(code[i++])
                continue
            }

            val prefixMatch = matchStringPrefix(code, i)
            if (prefixMatch != null) {
                val qPos = prefixMatch.quotePos
                val q = code[qPos]
                val isTriple = qPos + 2 < n && code[qPos + 1] == q && code[qPos + 2] == q
                if (!prefixMatch.isFString) {
                    val endPos = skipStringFromQuote(code, qPos)
                    out.append(code, i, endPos)
                    i = endPos
                    continue
                }
                val qLen = if (isTriple) 3 else 1
                out.append(code, i, qPos + qLen)
                i = qPos + qLen

                while (i < n) {
                    if (code[i] == '\\' && i + 1 < n) {
                        out.append(code[i]).append(code[i + 1])
                        i += 2
                        continue
                    }
                    if (isTriple) {
                        if (i + 2 < n && code[i] == q && code[i + 1] == q && code[i + 2] == q) {
                            out.append(q).append(q).append(q)
                            i += 3
                            break
                        }
                    } else {
                        if (code[i] == q) {
                            out.append(q)
                            i++
                            break
                        }
                        if (code[i] == '\n') {
                            out.append('\n')
                            i++
                            break
                        }
                    }
                    if (code[i] == '{') {
                        if (i + 1 < n && code[i + 1] == '{') {
                            out.append("{{")
                            i += 2
                        } else {
                            i = rewriteFStringInterpolation(code, i, varMap, out, depth + 1)
                        }
                        continue
                    }
                    if (code[i] == '}' && i + 1 < n && code[i + 1] == '}') {
                        out.append("}}")
                        i += 2
                        continue
                    }
                    out.append(code[i++])
                }
                continue
            }

            if (isIdentStart(c)) {
                val start = i
                i++
                while (i < n && isIdentChar(code[i])) i++
                val ident = code.substring(start, i)
                val replacement = varMap[ident]
                if (replacement != null) {
                    var b = start
                    while (b > 0 && (code[b - 1] == ' ' || code[b - 1] == '\t')) b--
                    val isAttr = b > 0 && code[b - 1] == '.'

                    var f = i
                    while (f < n && (code[f] == ' ' || code[f] == '\t')) f++
                    val isKwargName = f < n && code[f] == '=' && !(f + 1 < n && code[f + 1] == '=')

                    if (!isAttr && !isKwargName) {
                        out.append(replacement)
                        continue
                    }
                }
                out.append(ident)
                continue
            }

            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun findMatchingBracket(s: String, openPos: Int): Int {
        val n = s.length
        if (openPos >= n) return -1
        val closeCh = when (s[openPos]) {
            '[' -> ']'
            '{' -> '}'
            else -> ')'
        }
        var depth = 1
        var i = openPos + 1
        while (i < n) {
            val c = s[i]
            if (c == '#') {
                while (i < n && s[i] != '\n') i++
                continue
            }
            val pm = matchStringPrefix(s, i)
            if (pm != null) {
                i = skipStringFromQuote(s, pm.quotePos)
                continue
            }
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> {
                    depth--
                    if (depth == 0) return if (c == closeCh) i else -1
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelKeyword(s: String, kw: String, from: Int): Int {
        val n = s.length
        val kwLen = kw.length
        var depth = 0
        var i = from
        while (i < n) {
            val c = s[i]
            if (c == '#') {
                while (i < n && s[i] != '\n') i++
                continue
            }
            val pm = matchStringPrefix(s, i)
            if (pm != null) {
                i = skipStringFromQuote(s, pm.quotePos)
                continue
            }
            when (c) {
                '(', '[', '{' -> {
                    depth++
                    i++
                    continue
                }
                ')', ']', '}' -> {
                    if (depth > 0) depth--
                    i++
                    continue
                }
            }
            if (depth == 0 && i + kwLen <= n && s.regionMatches(i, kw, 0, kwLen)) {
                val prevOk = i == 0 || !isIdentChar(s[i - 1])
                val nextOk = i + kwLen >= n || !isIdentChar(s[i + kwLen])
                if (prevOk && nextOk) return i
            }
            i++
        }
        return -1
    }

    private fun rewriteComprehensions(source: String, compCounter: Counter, depth: Int): String {
        if (source.isEmpty() || depth > MAX_NESTING_DEPTH) return source

        val out = StringBuilder(source.length + 32)
        val n = source.length
        var i = 0

        while (i < n) {
            val c = source[i]
            if (c == '#') {
                while (i < n && source[i] != '\n') out.append(source[i++])
                continue
            }
            val pm = matchStringPrefix(source, i)
            if (pm != null) {
                val endPos = skipStringFromQuote(source, pm.quotePos)
                out.append(source, i, endPos)
                i = endPos
                continue
            }

            if (c == '[' || c == '{' || c == '(') {
                val closePos = findMatchingBracket(source, i)
                if (closePos >= 0) {
                    val inner = source.substring(i + 1, closePos)
                    val firstForPos = findTopLevelKeyword(inner, "for", 0)

                    if (firstForPos >= 0) {
                        val forPositions = mutableListOf<Int>()
                        var scan = firstForPos
                        while (scan >= 0) {
                            forPositions.add(scan)
                            scan = findTopLevelKeyword(inner, "for", scan + 3)
                        }

                        val headExpr = inner.substring(0, firstForPos)
                        var validComp = true
                        val clauses = mutableListOf<CompClause>()
                        var anyNested = false

                        for (ci in forPositions.indices) {
                            val fPos = forPositions[ci]
                            val clauseEnd = if (ci + 1 < forPositions.size) forPositions[ci + 1] else inner.length
                            val inPos = findTopLevelKeyword(inner, "in", fPos + 3)
                            if (inPos < 0 || inPos >= clauseEnd) {
                                validComp = false
                                break
                            }
                            val rawTarget = inner.substring(fPos + 3, inPos).trim()
                            val afterIn = inner.substring(inPos + 2, clauseEnd)
                            val ifPos = findTopLevelKeyword(afterIn, "if", 0)
                            val iterPart = if (ifPos >= 0) afterIn.substring(0, ifPos) else afterIn
                            val ifTail = if (ifPos >= 0) afterIn.substring(ifPos) else ""
                            val hasNested = rawTarget.contains('(') || rawTarget.contains('[')
                            if (hasNested) anyNested = true
                            clauses.add(CompClause(rawTarget, iterPart, ifTail, hasNested))
                        }

                        if (validComp && anyNested) {
                            var workHead = rewriteComprehensions(headExpr, compCounter, depth + 1)
                            val activeMap = mutableMapOf<String, String>()
                            val rebuiltClauses = mutableListOf<String>()
                            var allClausesOk = true
                            val savedCounter = compCounter.value

                            for (cl in clauses) {
                                var iterRewritten = rewriteComprehensions(cl.iterableExpr, compCounter, depth + 1)
                                iterRewritten = substituteIdentifiers(iterRewritten, activeMap, depth + 1)

                                var targetRewritten = cl.rawTarget
                                if (cl.hasNested) {
                                    val split = splitTopLevelCommas(cl.rawTarget)
                                    if (!split.balanced || split.parts.isEmpty()) {
                                        allClausesOk = false
                                        break
                                    }
                                    val flatParts = mutableListOf<String>()
                                    val clauseNewMap = mutableMapOf<String, String>()
                                    for (part in split.parts) {
                                        if (isWrappedGroup(part)) {
                                            val subInner = sequenceUnpackInner(part)
                                            if (subInner != null) {
                                                val tmp = "_pk_c${compCounter.value++}"
                                                if (!collectIndexMappings(subInner, tmp, clauseNewMap, depth + 1)) {
                                                    allClausesOk = false
                                                    break
                                                }
                                                flatParts.add(tmp)
                                            } else {
                                                val unwrapped = part.substring(1, part.length - 1).trim()
                                                if (!isValidIdentifier(unwrapped)) {
                                                    allClausesOk = false
                                                    break
                                                }
                                                activeMap.remove(unwrapped)
                                                flatParts.add(unwrapped)
                                            }
                                        } else {
                                            if (!isValidIdentifier(part)) {
                                                allClausesOk = false
                                                break
                                            }
                                            activeMap.remove(part)
                                            flatParts.add(part)
                                        }
                                    }
                                    if (!allClausesOk) break
                                    targetRewritten = flatParts.joinToString(", ")
                                    activeMap.putAll(clauseNewMap)
                                } else {
                                    val flatIds = splitTopLevelCommas(cl.rawTarget).parts
                                    for (id in flatIds) activeMap.remove(id)
                                }

                                val ifRewritten = if (cl.ifTail.isNotEmpty()) {
                                    val innerIf = rewriteComprehensions(cl.ifTail, compCounter, depth + 1)
                                    substituteIdentifiers(innerIf, activeMap, depth + 1)
                                } else {
                                    ""
                                }

                                rebuiltClauses.add("for $targetRewritten in$iterRewritten$ifRewritten")
                            }

                            if (allClausesOk) {
                                workHead = substituteIdentifiers(workHead, activeMap, depth + 1)
                                out.append(c)
                                out.append(workHead)
                                for (rc in rebuiltClauses) out.append(rc)
                                out.append(source[closePos])
                                i = closePos + 1
                                continue
                            } else {
                                compCounter.value = savedCounter
                            }
                        }
                    }
                }
            }

            out.append(c)
            i++
        }

        return out.toString()
    }

    // ============================================================================================
    // PASS 2 Helpers
    // ============================================================================================

    private fun findTopLevelInKeyword(line: String, scanStart: Int): Int {
        var depth = 0
        val n = line.length
        var i = scanStart
        while (i < n) {
            val c = line[i]
            if (c == '#') return -1
            if (c == '"' || c == '\'') {
                i = skipStringFromQuote(line, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth > 0) depth--
                'i' -> if (depth == 0 && i + 1 < n && line[i + 1] == 'n') {
                    val prevOk = i == 0 || !isIdentChar(line[i - 1])
                    val nextOk = i + 2 >= n || !isIdentChar(line[i + 2])
                    if (prevOk && nextOk) return i
                }
            }
            i++
        }
        return -1
    }

    private fun findHeaderColon(line: String, scanStart: Int): Int {
        var depth = 0
        val n = line.length
        var i = scanStart
        while (i < n) {
            val c = line[i]
            if (c == '#') return -1
            if (c == '"' || c == '\'') {
                i = skipStringFromQuote(line, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth > 0) depth--
                ':' -> if (depth == 0) return i
            }
            i++
        }
        return -1
    }

    private fun findTopLevelSingleEquals(line: String, scanStart: Int): Int {
        var depth = 0
        val n = line.length
        var i = scanStart
        while (i < n) {
            val c = line[i]
            if (c == '#') return -1
            if (c == '"' || c == '\'') {
                i = skipStringFromQuote(line, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth > 0) depth--
                '=' -> if (depth == 0) {
                    val nextIsEq = i + 1 < n && line[i + 1] == '='
                    val prev = if (i > 0) line[i - 1] else '\u0000'
                    val prevIsOp = prev == '=' || prev == '!' || prev == '<' || prev == '>' ||
                        prev == '+' || prev == '-' || prev == '*' || prev == '/' ||
                        prev == '%' || prev == '&' || prev == '|' || prev == '^' ||
                        prev == ':' || prev == '@'
                    if (!nextIsEq && !prevIsOp) return i
                    if (nextIsEq) i++
                }
            }
            i++
        }
        return -1
    }

    private fun isBracketBalanced(s: String): Boolean {
        var depth = 0
        val n = s.length
        var i = 0
        while (i < n) {
            val c = s[i]
            if (c == '#') break
            if (c == '"' || c == '\'') {
                i = skipStringFromQuote(s, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> {
                    depth--
                    if (depth < 0) return false
                }
            }
            i++
        }
        return depth == 0
    }

    private fun resolveBodyIndent(lines: List<String>, headerLineIdx: Int, headerIndent: String): String {
        for (j in (headerLineIdx + 1) until lines.size) {
            val trimmed = lines[j].trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val candidate = leadingWhitespace(lines[j])
            if (candidate.length > headerIndent.length && candidate.startsWith(headerIndent)) {
                return candidate
            }
            break
        }
        return "$headerIndent    "
    }
}
