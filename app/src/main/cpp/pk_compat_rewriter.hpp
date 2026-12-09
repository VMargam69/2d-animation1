#pragma once

#include <cstddef>
#include <string>
#include <unordered_map>
#include <vector>

namespace pk_compat {

namespace detail {

constexpr int kMaxNestingDepth = 16;

inline bool isIdentStart(char c) {
    return (c >= 'a' && c <= 'z') ||
           (c >= 'A' && c <= 'Z') ||
           c == '_';
}

inline bool isIdentChar(char c) {
    return isIdentStart(c) || (c >= '0' && c <= '9');
}

inline bool isValidIdentifier(const std::string& s) {
    if (s.empty() || !isIdentStart(s[0])) return false;
    for (size_t i = 1; i < s.size(); ++i) {
        if (!isIdentChar(s[i])) return false;
    }
    return true;
}

inline std::string trimView(const std::string& s) {
    size_t start = 0;
    while (start < s.size() && (s[start] == ' ' || s[start] == '\t' || s[start] == '\r')) {
        ++start;
    }
    size_t end = s.size();
    while (end > start && (s[end - 1] == ' ' || s[end - 1] == '\t' || s[end - 1] == '\r')) {
        --end;
    }
    return s.substr(start, end - start);
}

inline std::string leadingWhitespace(const std::string& s) {
    size_t i = 0;
    while (i < s.size() && (s[i] == ' ' || s[i] == '\t')) {
        ++i;
    }
    return s.substr(0, i);
}

// Checks whether `s` at `pos` starts a Python string prefix (`r`, `f`, `b`, `u`, `fr`, `rf`, etc.)
// immediately followed by `'` or `"`, and NOT preceded by an identifier character.
inline bool matchStringPrefix(const std::string& s, size_t pos, size_t& quotePos, bool& isFString) {
    const size_t n = s.size();
    if (pos >= n) return false;
    if (pos > 0 && isIdentChar(s[pos - 1])) return false;

    isFString = false;
    size_t p = pos;
    int prefixLen = 0;
    while (p < n && prefixLen < 2) {
        const char c = s[p];
        if (c == 'f' || c == 'F') {
            isFString = true;
            ++p;
            ++prefixLen;
        } else if (c == 'r' || c == 'R' || c == 'b' || c == 'B' || c == 'u' || c == 'U') {
            ++p;
            ++prefixLen;
        } else {
            break;
        }
    }
    if (p < n && (s[p] == '"' || s[p] == '\'')) {
        quotePos = p;
        return true;
    }
    return false;
}

// Skips a single/double or triple-quoted string starting at `quotePos` (the quote char itself).
// Returns the index immediately AFTER the closing quote(s) (or `s.size()` if unterminated).
inline size_t skipStringFromQuote(const std::string& s, size_t quotePos) {
    const size_t n = s.size();
    if (quotePos >= n) return n;
    const char q = s[quotePos];
    const bool isTriple = (quotePos + 2 < n && s[quotePos + 1] == q && s[quotePos + 2] == q);
    size_t i = quotePos + (isTriple ? 3 : 1);
    while (i < n) {
        if (s[i] == '\\' && i + 1 < n) {
            i += 2;
            continue;
        }
        if (isTriple) {
            if (i + 2 < n && s[i] == q && s[i + 1] == q && s[i + 2] == q) {
                return i + 3;
            }
            ++i;
        } else {
            if (s[i] == q) {
                return i + 1;
            }
            if (s[i] == '\n') {
                return i;
            }
            ++i;
        }
    }
    return n;
}

// Advances multiline triple-quote state across one line (respecting escapes and # comments).
inline void advanceTripleQuoteState(const std::string& line, char& inTripleQuote) {
    size_t i = 0;
    const size_t n = line.size();
    while (i < n) {
        if (inTripleQuote != 0) {
            if (line[i] == '\\' && i + 1 < n) {
                i += 2;
                continue;
            }
            if (i + 2 < n &&
                line[i] == inTripleQuote &&
                line[i + 1] == inTripleQuote &&
                line[i + 2] == inTripleQuote) {
                inTripleQuote = 0;
                i += 3;
                continue;
            }
            ++i;
            continue;
        }

        const char c = line[i];
        if (c == '#') {
            return;
        }
        if (c == '"' || c == '\'') {
            if (i + 2 < n && line[i + 1] == c && line[i + 2] == c) {
                inTripleQuote = c;
                i += 3;
                continue;
            }
            i = skipStringFromQuote(line, i);
            continue;
        }
        ++i;
    }
}

// Checks whether `s` is wrapped in a single matching pair of outer (...) or [...].
inline bool isWrappedGroup(const std::string& s) {
    if (s.size() < 2) return false;
    const char open = s.front();
    const char close = s.back();
    if (!((open == '(' && close == ')') || (open == '[' && close == ']'))) {
        return false;
    }
    int depth = 0;
    for (size_t i = 0; i < s.size(); ++i) {
        const char c = s[i];
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
        } else if (c == ')' || c == ']' || c == '}') {
            --depth;
            if (depth < 0) return false;
            if (depth == 0 && i + 1 < s.size()) {
                return false;
            }
        }
    }
    return depth == 0;
}

// Splits `target` by top-level commas (outside nested brackets/parens).
inline std::vector<std::string> splitTopLevelCommas(const std::string& target, bool& hasTrailingComma, bool& balanced) {
    std::vector<std::string> parts;
    hasTrailingComma = false;
    balanced = true;
    int depth = 0;
    size_t start = 0;
    for (size_t i = 0; i < target.size(); ++i) {
        const char c = target[i];
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
        } else if (c == ')' || c == ']' || c == '}') {
            --depth;
            if (depth < 0) {
                balanced = false;
                return parts;
            }
        } else if (c == ',' && depth == 0) {
            parts.push_back(trimView(target.substr(start, i - start)));
            start = i + 1;
        }
    }
    if (depth != 0) {
        balanced = false;
        return parts;
    }
    const std::string tail = trimView(target.substr(start));
    if (!tail.empty()) {
        parts.push_back(tail);
    } else if (!parts.empty()) {
        hasTrailingComma = true;
    }
    return parts;
}

// Checks whether a non-group target leaf looks like a valid Python assignment target
// (identifier, attribute chain `a.b`, or subscript `a[i]`, with no operators/keywords).
inline bool isValidSimpleTarget(const std::string& s) {
    if (s.empty()) return false;
    if (!isIdentStart(s[0])) return false;
    int bracketDepth = 0;
    for (size_t i = 0; i < s.size(); ++i) {
        const char c = s[i];
        if (c == '[') {
            ++bracketDepth;
            continue;
        }
        if (c == ']') {
            --bracketDepth;
            if (bracketDepth < 0) return false;
            continue;
        }
        if (bracketDepth > 0) {
            continue;
        }
        if (!isIdentChar(c) && c != '.') {
            return false;
        }
    }
    return bracketDepth == 0;
}

// Validates recursively that an entire LHS expression is a valid unpacking target
// (rejecting function calls `fn(x)`, arithmetic, keywords, unbalanced parens, etc.).
inline bool isValidUnpackTarget(const std::string& expr, int depth = 0) {
    if (depth > kMaxNestingDepth) return false;
    const std::string t = trimView(expr);
    if (t.empty()) return false;

    bool hasTrailing = false;
    bool balanced = true;
    const std::vector<std::string> parts = splitTopLevelCommas(t, hasTrailing, balanced);
    if (!balanced || parts.empty()) return false;

    for (const std::string& p : parts) {
        if (p.empty()) return false;
        if (isWrappedGroup(p)) {
            const std::string inner = trimView(p.substr(1, p.size() - 2));
            if (inner.empty() || !isValidUnpackTarget(inner, depth + 1)) {
                return false;
            }
        } else {
            if (!isValidSimpleTarget(p)) {
                return false;
            }
        }
    }
    return true;
}

// Checks whether `part` (already verified as `isWrappedGroup`) represents a real sequence unpack
// (either `[...]`, or `(...)` containing a comma or nested group).
// Scalar grouping like `(x)` without comma is unwrapped directly instead of unpacking a scalar!
inline bool isSequenceUnpackGroup(const std::string& part, std::string& innerOut) {
    if (!isWrappedGroup(part)) return false;
    innerOut = trimView(part.substr(1, part.size() - 2));
    if (innerOut.empty()) return false;
    if (part.front() == '[') return true;
    bool hasTrailing = false;
    bool balanced = true;
    const std::vector<std::string> sub = splitTopLevelCommas(innerOut, hasTrailing, balanced);
    if (!balanced) return false;
    if (sub.size() > 1 || hasTrailing) return true;
    if (sub.size() == 1 && isWrappedGroup(sub[0])) return true;
    return false;
}

// Iteratively (queue/BFS-order up to kMaxNestingDepth) flattens arbitrarily deep nested
// tuple/list unpacking targets into flat comma-separated targets + flat unpacking lines.
inline std::string flattenTargetIterative(
    const std::string& targetExpr,
    int& tempCounter,
    std::vector<std::string>& unpackLines,
    bool& didRewrite
) {
    struct WorkItem {
        std::string tempVar;
        std::string innerExpr;
        int depth;
        bool forceSingleTuple;
    };

    auto flattenOneLevel = [&](const std::string& expr,
                               int depth,
                               bool forceSingleTuple,
                               std::vector<WorkItem>& nextQueue,
                               bool& levelRewrote) -> std::string {
        bool hasTrailingComma = false;
        bool balanced = true;
        std::vector<std::string> parts = splitTopLevelCommas(expr, hasTrailingComma, balanced);
        if (!balanced || parts.empty()) return expr;

        std::vector<std::string> flatParts;
        flatParts.reserve(parts.size());

        for (const std::string& part : parts) {
            if (isWrappedGroup(part) && depth < kMaxNestingDepth) {
                std::string inner;
                if (isSequenceUnpackGroup(part, inner)) {
                    const bool isListGroup = (part.front() == '[');
                    bool subTrailing = false;
                    bool subBalanced = true;
                    const auto subParts = splitTopLevelCommas(inner, subTrailing, subBalanced);
                    const bool singleSeqUnpack = (subParts.size() == 1) && (isListGroup || subTrailing);

                    std::string tmp = "_pk_u" + std::to_string(tempCounter++);
                    flatParts.push_back(tmp);
                    nextQueue.push_back({tmp, inner, depth + 1, singleSeqUnpack});
                    levelRewrote = true;
                    continue;
                } else {
                    // Scalar parenthesized target like `(a)` -> unwrap cleanly to `a`
                    const std::string unwrapped = trimView(part.substr(1, part.size() - 2));
                    if (!unwrapped.empty()) {
                        flatParts.push_back(unwrapped);
                        levelRewrote = true;
                        continue;
                    }
                }
            }
            flatParts.push_back(part);
        }

        std::string joined;
        for (size_t i = 0; i < flatParts.size(); ++i) {
            if (i > 0) joined += ", ";
            joined += flatParts[i];
        }
        if ((hasTrailingComma || forceSingleTuple) && flatParts.size() == 1) {
            joined += ",";
        }
        return joined;
    };

    std::vector<WorkItem> pending;
    bool topRewrote = false;
    std::string flatTop = flattenOneLevel(targetExpr, 0, false, pending, topRewrote);
    if (topRewrote) didRewrite = true;

    // Pre-order iterative expansion using explicit stack so parent unpack always precedes child unpack
    std::vector<WorkItem> stack;
    for (auto it = pending.rbegin(); it != pending.rend(); ++it) {
        stack.push_back(*it);
    }

    int guardSteps = 0;
    while (!stack.empty() && guardSteps < 256) {
        ++guardSteps;
        WorkItem item = stack.back();
        stack.pop_back();

        std::vector<WorkItem> children;
        bool childRewrote = false;
        std::string flatChild = flattenOneLevel(item.innerExpr, item.depth, item.forceSingleTuple, children, childRewrote);
        unpackLines.push_back(flatChild + " = " + item.tempVar);

        for (auto it = children.rbegin(); it != children.rend(); ++it) {
            stack.push_back(*it);
        }
    }

    return flatTop;
}

// ============================================================================================
// PASS 1: Bracket-Scoped Comprehension & Generator Unpack Rewriter (with f-String Support)
// ============================================================================================

// Recursively collects leaf identifier -> indexed access mappings for a nested unpack group.
// Example: `(a, (b, c))` with base `_pk_c0` => `a -> _pk_c0[0]`, `b -> _pk_c0[1][0]`, `c -> _pk_c0[1][1]`.
inline bool collectIndexMappings(
    const std::string& innerExpr,
    const std::string& baseAccess,
    std::unordered_map<std::string, std::string>& outMap,
    int depth
) {
    if (depth > kMaxNestingDepth) return false;
    bool hasTrailing = false;
    bool balanced = true;
    const std::vector<std::string> parts = splitTopLevelCommas(innerExpr, hasTrailing, balanced);
    if (!balanced || parts.empty()) return false;

    for (size_t idx = 0; idx < parts.size(); ++idx) {
        const std::string& p = parts[idx];
        if (p.empty()) return false;
        const std::string elemAccess = baseAccess + "[" + std::to_string(idx) + "]";
        if (isWrappedGroup(p)) {
            std::string subInner;
            if (isSequenceUnpackGroup(p, subInner)) {
                if (!collectIndexMappings(subInner, elemAccess, outMap, depth + 1)) {
                    return false;
                }
            } else {
                const std::string unwrapped = trimView(p.substr(1, p.size() - 2));
                if (!isValidIdentifier(unwrapped)) return false;
                outMap[unwrapped] = elemAccess;
            }
        } else {
            if (!isValidIdentifier(p)) return false;
            outMap[p] = elemAccess;
        }
    }
    return true;
}

// Forward declaration for recursive f-string interpolation substitution.
inline std::string substituteIdentifiers(
    const std::string& code,
    const std::unordered_map<std::string, std::string>& varMap,
    int depth = 0
);

// Rewrites an f-string interpolation `{expr[!conv][:format_spec]}` starting at `{` (`braceStart`).
// Returns index immediately AFTER matching `}` (or `s.size()` if unbalanced).
inline size_t rewriteFStringInterpolation(
    const std::string& s,
    size_t braceStart,
    const std::unordered_map<std::string, std::string>& varMap,
    std::string& out,
    int depth
) {
    const size_t n = s.size();
    if (braceStart >= n || s[braceStart] != '{') return braceStart;
    if (depth > kMaxNestingDepth) {
        out.push_back('{');
        return braceStart + 1;
    }

    // Find matching `}` respecting nested (), [], {}, strings
    int nest = 0;
    size_t i = braceStart + 1;
    size_t splitPos = std::string::npos; // first top-level `:` or `!r`/`!s`/`!a`
    size_t closePos = std::string::npos;

    while (i < n) {
        const char c = s[i];
        if (c == '"' || c == '\'') {
            i = skipStringFromQuote(s, i);
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++nest;
            ++i;
            continue;
        }
        if (c == ')' || c == ']') {
            if (nest > 0) --nest;
            ++i;
            continue;
        }
        if (c == '}') {
            if (nest == 0) {
                closePos = i;
                break;
            }
            --nest;
            ++i;
            continue;
        }
        if (nest == 0 && splitPos == std::string::npos) {
            if (c == ':' && !(i + 1 < n && s[i + 1] == '=')) {
                splitPos = i;
            } else if (c == '!' && i + 1 < n && s[i + 1] != '=' &&
                       (s[i + 1] == 'r' || s[i + 1] == 's' || s[i + 1] == 'a')) {
                splitPos = i;
            }
        }
        ++i;
    }

    if (closePos == std::string::npos) {
        out += s.substr(braceStart);
        return n;
    }

    out.push_back('{');
    if (splitPos == std::string::npos) {
        const std::string exprPart = s.substr(braceStart + 1, closePos - (braceStart + 1));
        out += substituteIdentifiers(exprPart, varMap, depth + 1);
    } else {
        const std::string exprPart = s.substr(braceStart + 1, splitPos - (braceStart + 1));
        const std::string formatPart = s.substr(splitPos, closePos - splitPos);
        out += substituteIdentifiers(exprPart, varMap, depth + 1);
        // Inside format spec, only substitute inside nested `{...}` (e.g., `{val:{w}.2f}`)
        size_t f = 0;
        while (f < formatPart.size()) {
            if (formatPart[f] == '{') {
                if (f + 1 < formatPart.size() && formatPart[f + 1] == '{') {
                    out += "{{";
                    f += 2;
                } else {
                    f = rewriteFStringInterpolation(formatPart, f, varMap, out, depth + 1);
                }
            } else {
                out.push_back(formatPart[f]);
                ++f;
            }
        }
    }
    out.push_back('}');
    return closePos + 1;
}

// Token-safe identifier substitution respecting plain strings, f-string `{...}` interpolations,
// `#` comments, `.attr` accesses, `kw=val` keyword names, and exact identifier boundaries.
inline std::string substituteIdentifiers(
    const std::string& code,
    const std::unordered_map<std::string, std::string>& varMap,
    int depth
) {
    if (varMap.empty() || code.empty() || depth > kMaxNestingDepth) return code;

    std::string out;
    out.reserve(code.size() + 32);
    const size_t n = code.size();
    size_t i = 0;

    while (i < n) {
        const char c = code[i];

        // 1. `#` comments -> copy verbatim to EOL
        if (c == '#') {
            while (i < n && code[i] != '\n') {
                out.push_back(code[i++]);
            }
            continue;
        }

        // 2. String literals (plain or f-string, single or triple-quoted)
        size_t quotePos = 0;
        bool isFString = false;
        if (matchStringPrefix(code, i, quotePos, isFString)) {
            const char q = code[quotePos];
            const bool isTriple = (quotePos + 2 < n && code[quotePos + 1] == q && code[quotePos + 2] == q);
            if (!isFString) {
                const size_t endPos = skipStringFromQuote(code, quotePos);
                out.append(code, i, endPos - i);
                i = endPos;
                continue;
            }
            // f-string: copy prefix + opening quote(s) verbatim, rewrite only inside `{...}`
            const size_t qLen = isTriple ? 3 : 1;
            out.append(code, i, (quotePos + qLen) - i);
            i = quotePos + qLen;

            while (i < n) {
                if (code[i] == '\\' && i + 1 < n) {
                    out.push_back(code[i]);
                    out.push_back(code[i + 1]);
                    i += 2;
                    continue;
                }
                if (isTriple) {
                    if (i + 2 < n && code[i] == q && code[i + 1] == q && code[i + 2] == q) {
                        out.append(3, q);
                        i += 3;
                        break;
                    }
                } else {
                    if (code[i] == q) {
                        out.push_back(q);
                        ++i;
                        break;
                    }
                    if (code[i] == '\n') {
                        out.push_back('\n');
                        ++i;
                        break;
                    }
                }
                if (code[i] == '{') {
                    if (i + 1 < n && code[i + 1] == '{') {
                        out += "{{";
                        i += 2;
                    } else {
                        i = rewriteFStringInterpolation(code, i, varMap, out, depth + 1);
                    }
                    continue;
                }
                if (code[i] == '}' && i + 1 < n && code[i + 1] == '}') {
                    out += "}}";
                    i += 2;
                    continue;
                }
                out.push_back(code[i++]);
            }
            continue;
        }

        // 3. Identifiers
        if (isIdentStart(c)) {
            const size_t start = i;
            ++i;
            while (i < n && isIdentChar(code[i])) ++i;
            const std::string ident = code.substr(start, i - start);

            auto it = varMap.find(ident);
            if (it != varMap.end()) {
                // Negative guard A: attribute access (preceded by `.`)
                bool isAttr = false;
                size_t b = start;
                while (b > 0 && (code[b - 1] == ' ' || code[b - 1] == '\t')) --b;
                if (b > 0 && code[b - 1] == '.') {
                    isAttr = true;
                }

                // Negative guard B: keyword argument name (`ident=val`, NOT `==` and NOT `!=`/`<=`/`>=`)
                bool isKwargName = false;
                size_t f = i;
                while (f < n && (code[f] == ' ' || code[f] == '\t')) ++f;
                if (f < n && code[f] == '=' && !(f + 1 < n && code[f + 1] == '=')) {
                    isKwargName = true;
                }

                if (!isAttr && !isKwargName) {
                    out += it->second;
                    continue;
                }
            }
            out += ident;
            continue;
        }

        out.push_back(c);
        ++i;
    }
    return out;
}

// Finds matching closing bracket for `s[openPos]` (`[`, `{`, `(`) respecting strings & comments.
inline size_t findMatchingBracket(const std::string& s, size_t openPos) {
    const size_t n = s.size();
    if (openPos >= n) return std::string::npos;
    const char openCh = s[openPos];
    const char closeCh = (openCh == '[') ? ']' : (openCh == '{') ? '}' : ')';
    int depth = 1;
    size_t i = openPos + 1;

    while (i < n) {
        const char c = s[i];
        if (c == '#') {
            while (i < n && s[i] != '\n') ++i;
            continue;
        }
        size_t qPos = 0;
        bool isF = false;
        if (matchStringPrefix(s, i, qPos, isF)) {
            i = skipStringFromQuote(s, qPos);
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
        } else if (c == ')' || c == ']' || c == '}') {
            --depth;
            if (depth == 0) {
                return (c == closeCh) ? i : std::string::npos;
            }
        }
        ++i;
    }
    return std::string::npos;
}

// Finds a top-level keyword `kw` inside `s` starting at `from` (outside strings, comments, brackets).
inline size_t findTopLevelKeyword(const std::string& s, const char* kw, size_t kwLen, size_t from) {
    const size_t n = s.size();
    int depth = 0;
    size_t i = from;
    while (i < n) {
        const char c = s[i];
        if (c == '#') {
            while (i < n && s[i] != '\n') ++i;
            continue;
        }
        size_t qPos = 0;
        bool isF = false;
        if (matchStringPrefix(s, i, qPos, isF)) {
            i = skipStringFromQuote(s, qPos);
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
            ++i;
            continue;
        }
        if (c == ')' || c == ']' || c == '}') {
            if (depth > 0) --depth;
            ++i;
            continue;
        }
        if (depth == 0 && i + kwLen <= n && s.compare(i, kwLen, kw) == 0) {
            const bool prevOk = (i == 0) || !isIdentChar(s[i - 1]);
            const bool nextOk = (i + kwLen >= n) || !isIdentChar(s[i + kwLen]);
            if (prevOk && nextOk) {
                return i;
            }
        }
        ++i;
    }
    return std::string::npos;
}

// Recursively rewrites list/dict/set/generator comprehensions containing nested tuple/list unpacking.
inline std::string rewriteComprehensions(const std::string& source, int& compCounter, int depth = 0) {
    if (source.empty() || depth > kMaxNestingDepth) return source;

    std::string out;
    out.reserve(source.size() + 32);
    const size_t n = source.size();
    size_t i = 0;

    while (i < n) {
        const char c = source[i];
        if (c == '#') {
            while (i < n && source[i] != '\n') out.push_back(source[i++]);
            continue;
        }
        size_t qPos = 0;
        bool isF = false;
        if (matchStringPrefix(source, i, qPos, isF)) {
            const size_t endPos = skipStringFromQuote(source, qPos);
            out.append(source, i, endPos - i);
            i = endPos;
            continue;
        }

        if (c == '[' || c == '{' || c == '(') {
            const size_t closePos = findMatchingBracket(source, i);
            if (closePos != std::string::npos) {
                const std::string inner = source.substr(i + 1, closePos - (i + 1));
                const size_t firstForPos = findTopLevelKeyword(inner, "for", 3, 0);

                if (firstForPos != std::string::npos) {
                    // Collect all top-level `for` clause start offsets inside `inner`
                    std::vector<size_t> forPositions;
                    size_t scan = firstForPos;
                    while (scan != std::string::npos) {
                        forPositions.push_back(scan);
                        scan = findTopLevelKeyword(inner, "for", 3, scan + 3);
                    }

                    struct CompClause {
                        std::string prefixSpaceAndAsync;
                        std::string rawTarget;
                        std::string iterableExpr;
                        std::string ifTail; // includes leading whitespace + `if ...`
                        bool hasNested = false;
                    };

                    std::string headExpr = inner.substr(0, firstForPos);
                    // Handle optional `async` right before first `for`
                    bool validComp = true;
                    std::vector<CompClause> clauses;
                    bool anyNested = false;

                    for (size_t ci = 0; ci < forPositions.size(); ++ci) {
                        const size_t fPos = forPositions[ci];
                        const size_t clauseEnd = (ci + 1 < forPositions.size()) ? forPositions[ci + 1] : inner.size();
                        const size_t inPos = findTopLevelKeyword(inner, "in", 2, fPos + 3);
                        if (inPos == std::string::npos || inPos >= clauseEnd) {
                            validComp = false;
                            break;
                        }
                        const std::string rawTarget = trimView(inner.substr(fPos + 3, inPos - (fPos + 3)));
                        const std::string afterIn = inner.substr(inPos + 2, clauseEnd - (inPos + 2));

                        const size_t ifPos = findTopLevelKeyword(afterIn, "if", 2, 0);
                        std::string iterPart;
                        std::string ifTail;
                        if (ifPos != std::string::npos) {
                            iterPart = afterIn.substr(0, ifPos);
                            ifTail = afterIn.substr(ifPos);
                        } else {
                            iterPart = afterIn;
                            ifTail = "";
                        }

                        CompClause cl;
                        cl.rawTarget = rawTarget;
                        cl.iterableExpr = iterPart;
                        cl.ifTail = ifTail;
                        cl.hasNested = (rawTarget.find('(') != std::string::npos || rawTarget.find('[') != std::string::npos);
                        if (cl.hasNested) anyNested = true;
                        clauses.push_back(std::move(cl));
                    }

                    if (validComp && anyNested) {
                        // Rewrite inner nested comprehensions first in head & iterables
                        std::string workHead = rewriteComprehensions(headExpr, compCounter, depth + 1);
                        std::unordered_map<std::string, std::string> activeMap;
                        std::vector<std::string> rebuiltClauses;
                        bool allClausesOk = true;
                        int savedCounter = compCounter;

                        for (size_t ci = 0; ci < clauses.size(); ++ci) {
                            CompClause& cl = clauses[ci];
                            // Substitute outer active vars in this clause's iterable (before binding this clause's targets)
                            std::string iterRewritten = rewriteComprehensions(cl.iterableExpr, compCounter, depth + 1);
                            iterRewritten = substituteIdentifiers(iterRewritten, activeMap, depth + 1);

                            std::string targetRewritten = cl.rawTarget;
                            if (cl.hasNested) {
                                bool hasTrailing = false;
                                bool balanced = true;
                                const std::vector<std::string> parts = splitTopLevelCommas(cl.rawTarget, hasTrailing, balanced);
                                if (!balanced || parts.empty()) {
                                    allClausesOk = false;
                                    break;
                                }
                                std::vector<std::string> flatParts;
                                std::unordered_map<std::string, std::string> clauseNewMap;
                                for (const std::string& part : parts) {
                                    if (isWrappedGroup(part)) {
                                        std::string subInner;
                                        if (isSequenceUnpackGroup(part, subInner)) {
                                            std::string tmp = "_pk_c" + std::to_string(compCounter++);
                                            if (!collectIndexMappings(subInner, tmp, clauseNewMap, depth + 1)) {
                                                allClausesOk = false;
                                                break;
                                            }
                                            flatParts.push_back(tmp);
                                        } else {
                                            const std::string unwrapped = trimView(part.substr(1, part.size() - 2));
                                            if (!isValidIdentifier(unwrapped)) {
                                                allClausesOk = false;
                                                break;
                                            }
                                            activeMap.erase(unwrapped);
                                            flatParts.push_back(unwrapped);
                                        }
                                    } else {
                                        if (!isValidIdentifier(part)) {
                                            allClausesOk = false;
                                            break;
                                        }
                                        activeMap.erase(part);
                                        flatParts.push_back(part);
                                    }
                                }
                                if (!allClausesOk) break;

                                targetRewritten.clear();
                                for (size_t pi = 0; pi < flatParts.size(); ++pi) {
                                    if (pi > 0) targetRewritten += ", ";
                                    targetRewritten += flatParts[pi];
                                }
                                for (const auto& kv : clauseNewMap) {
                                    activeMap[kv.first] = kv.second;
                                }
                            } else {
                                // Flat clause targets shadow any outer mapped variables with the same name
                                bool hasTrailing = false;
                                bool balanced = true;
                                const std::vector<std::string> flatIds = splitTopLevelCommas(cl.rawTarget, hasTrailing, balanced);
                                for (const std::string& id : flatIds) {
                                    activeMap.erase(id);
                                }
                            }

                            std::string ifRewritten;
                            if (!cl.ifTail.empty()) {
                                ifRewritten = rewriteComprehensions(cl.ifTail, compCounter, depth + 1);
                                ifRewritten = substituteIdentifiers(ifRewritten, activeMap, depth + 1);
                            }

                            rebuiltClauses.push_back("for " + targetRewritten + " in" + iterRewritten + ifRewritten);
                        }

                        if (allClausesOk) {
                            workHead = substituteIdentifiers(workHead, activeMap, depth + 1);
                            out.push_back(c);
                            out += workHead;
                            for (const std::string& rc : rebuiltClauses) {
                                out += rc;
                            }
                            out.push_back(source[closePos]);
                            i = closePos + 1;
                            continue;
                        } else {
                            compCounter = savedCounter;
                        }
                    }
                }
            }
        }

        out.push_back(c);
        ++i;
    }

    return out;
}

// ============================================================================================
// PASS 2: Iterative Multi-Level `for` Loops & Standalone Assignment Unpacking
// ============================================================================================

// Finds the top-level `in` keyword inside a `for ...` header starting at `scanStart`.
inline size_t findTopLevelInKeyword(const std::string& line, size_t scanStart) {
    int depth = 0;
    const size_t n = line.size();
    for (size_t i = scanStart; i < n; ++i) {
        const char c = line[i];
        if (c == '#') return std::string::npos;
        if (c == '"' || c == '\'') {
            i = skipStringFromQuote(line, i);
            if (i > 0) --i;
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
            continue;
        }
        if (c == ')' || c == ']' || c == '}') {
            if (depth > 0) --depth;
            continue;
        }
        if (depth == 0 && c == 'i' && i + 1 < n && line[i + 1] == 'n') {
            const bool prevOk = (i == 0) || !isIdentChar(line[i - 1]);
            const bool nextOk = (i + 2 >= n) || !isIdentChar(line[i + 2]);
            if (prevOk && nextOk) {
                return i;
            }
        }
    }
    return std::string::npos;
}

// Finds the header-terminating top-level `:` after `in` (respecting strings, parens, and # comments).
inline size_t findHeaderColon(const std::string& line, size_t scanStart) {
    int depth = 0;
    const size_t n = line.size();
    for (size_t i = scanStart; i < n; ++i) {
        const char c = line[i];
        if (c == '#') return std::string::npos;
        if (c == '"' || c == '\'') {
            i = skipStringFromQuote(line, i);
            if (i > 0) --i;
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
            continue;
        }
        if (c == ')' || c == ']' || c == '}') {
            if (depth > 0) --depth;
            continue;
        }
        if (depth == 0 && c == ':') {
            return i;
        }
    }
    return std::string::npos;
}

// Finds a standalone top-level assignment `=` (excluding `==`, `!=`, `<=`, `>=`, `:=`, `+=`, etc.).
inline size_t findTopLevelSingleEquals(const std::string& line, size_t scanStart) {
    int depth = 0;
    const size_t n = line.size();
    for (size_t i = scanStart; i < n; ++i) {
        const char c = line[i];
        if (c == '#') return std::string::npos;
        if (c == '"' || c == '\'') {
            i = skipStringFromQuote(line, i);
            if (i > 0) --i;
            continue;
        }
        if (c == '(' || c == '[' || c == '{') {
            ++depth;
            continue;
        }
        if (c == ')' || c == ']' || c == '}') {
            if (depth > 0) --depth;
            continue;
        }
        if (depth == 0 && c == '=') {
            const bool nextIsEq = (i + 1 < n && line[i + 1] == '=');
            const char prev = (i > 0) ? line[i - 1] : '\0';
            const bool prevIsOp =
                prev == '=' || prev == '!' || prev == '<' || prev == '>' ||
                prev == '+' || prev == '-' || prev == '*' || prev == '/' ||
                prev == '%' || prev == '&' || prev == '|' || prev == '^' ||
                prev == ':' || prev == '@';
            if (!nextIsEq && !prevIsOp) {
                return i;
            }
            if (nextIsEq) ++i;
        }
    }
    return std::string::npos;
}

// Checks whether a RHS slice has balanced brackets (so we never insert unpack lines mid-expression).
inline bool isBracketBalanced(const std::string& s) {
    int depth = 0;
    const size_t n = s.size();
    for (size_t i = 0; i < n; ++i) {
        const char c = s[i];
        if (c == '#') break;
        if (c == '"' || c == '\'') {
            i = skipStringFromQuote(s, i);
            if (i > 0) --i;
            continue;
        }
        if (c == '(' || c == '[' || c == '{') ++depth;
        else if (c == ')' || c == ']' || c == '}') {
            --depth;
            if (depth < 0) return false;
        }
    }
    return depth == 0;
}

// Determines indentation for inserted unpacking lines by inspecting the next non-blank/non-comment body line.
inline std::string resolveBodyIndent(
    const std::vector<std::string>& lines,
    size_t headerLineIdx,
    const std::string& headerIndent
) {
    for (size_t j = headerLineIdx + 1; j < lines.size(); ++j) {
        const std::string trimmed = trimView(lines[j]);
        if (trimmed.empty() || trimmed[0] == '#') {
            continue;
        }
        const std::string candidate = leadingWhitespace(lines[j]);
        if (candidate.size() > headerIndent.size() &&
            candidate.compare(0, headerIndent.size(), headerIndent) == 0) {
            return candidate;
        }
        break;
    }
    return headerIndent + "    ";
}

} // namespace detail

/**
 * Bulletproof PocketPy v2.2.0 Syntax Compatibility Rewriter:
 *  1) Bracket-scoped list/dict/set/generator comprehension & f-string nested unpack rewriter (`_pk_c0..`).
 *  2) Iterative multi-level `for` loop nested unpack rewriter (including single-line loops, `_pk_u0..`).
 *  3) Standalone multi-level assignment unpack rewriter (`a, (b, (c, d)) = row`, `a, [b, c] = row`).
 *
 * Preserves triple-quoted strings, normal strings, `#` comments, `.attr` accesses, keyword argument
 * names, comparisons (`==`), function calls (`fn(a=(1, 2))`), and already-flat loops untouched.
 */
inline std::string rewriteNestedTupleForLoops(const std::string& rawSource) {
    if (rawSource.empty()) return rawSource;

    // Normalize CRLF / CR -> LF first so both passes operate on consistent LF newlines.
    std::string normalized;
    normalized.reserve(rawSource.size());
    for (size_t i = 0; i < rawSource.size(); ++i) {
        const char c = rawSource[i];
        if (c == '\r') {
            normalized.push_back('\n');
            if (i + 1 < rawSource.size() && rawSource[i + 1] == '\n') {
                ++i;
            }
        } else {
            normalized.push_back(c);
        }
    }

    // Pass 1: Bracket-scoped comprehension & generator unpacking (including f-strings & multi-for)
    int compCounter = 0;
    const std::string afterComps = detail::rewriteComprehensions(normalized, compCounter, 0);

    // Split into lines for Pass 2
    std::vector<std::string> lines;
    size_t lineStart = 0;
    for (size_t i = 0; i < afterComps.size(); ++i) {
        if (afterComps[i] == '\n') {
            lines.push_back(afterComps.substr(lineStart, i - lineStart));
            lineStart = i + 1;
        }
    }
    lines.push_back(afterComps.substr(lineStart));

    std::vector<std::string> outLines;
    outLines.reserve(lines.size() + 12);

    char inTripleQuote = 0;
    int tempCounter = 0;

    for (size_t idx = 0; idx < lines.size(); ++idx) {
        const std::string& line = lines[idx];

        if (inTripleQuote != 0) {
            outLines.push_back(line);
            detail::advanceTripleQuoteState(line, inTripleQuote);
            continue;
        }

        const std::string headerIndent = detail::leadingWhitespace(line);
        const size_t posAfterIndent = headerIndent.size();
        bool matchedFor = false;
        std::string forPrefix;
        size_t targetStart = 0;

        // Match `for ...` or `async for ...`
        if (line.compare(posAfterIndent, 3, "for") == 0) {
            const size_t afterFor = posAfterIndent + 3;
            if (afterFor < line.size() &&
                (line[afterFor] == ' ' || line[afterFor] == '\t' || line[afterFor] == '(' || line[afterFor] == '[')) {
                matchedFor = true;
                forPrefix = "for ";
                targetStart = afterFor;
                while (targetStart < line.size() && (line[targetStart] == ' ' || line[targetStart] == '\t')) {
                    ++targetStart;
                }
            }
        } else if (line.compare(posAfterIndent, 5, "async") == 0) {
            size_t p = posAfterIndent + 5;
            if (p < line.size() && (line[p] == ' ' || line[p] == '\t')) {
                while (p < line.size() && (line[p] == ' ' || line[p] == '\t')) ++p;
                if (line.compare(p, 3, "for") == 0) {
                    const size_t afterFor = p + 3;
                    if (afterFor < line.size() &&
                        (line[afterFor] == ' ' || line[afterFor] == '\t' || line[afterFor] == '(' || line[afterFor] == '[')) {
                        matchedFor = true;
                        forPrefix = "async for ";
                        targetStart = afterFor;
                        while (targetStart < line.size() && (line[targetStart] == ' ' || line[targetStart] == '\t')) {
                            ++targetStart;
                        }
                    }
                }
            }
        }

        bool rewroteLine = false;
        if (matchedFor) {
            const size_t inPos = detail::findTopLevelInKeyword(line, targetStart);
            if (inPos != std::string::npos) {
                const std::string rawTarget = detail::trimView(line.substr(targetStart, inPos - targetStart));
                const bool hasNestedSyntax =
                    rawTarget.find('(') != std::string::npos || rawTarget.find('[') != std::string::npos;

                if (hasNestedSyntax && detail::isValidUnpackTarget(rawTarget)) {
                    const size_t colonPos = detail::findHeaderColon(line, inPos + 2);
                    if (colonPos != std::string::npos) {
                        const std::string iterablePart = detail::trimView(line.substr(inPos + 2, colonPos - (inPos + 2)));
                        const std::string afterColon = line.substr(colonPos + 1);
                        const std::string afterColonTrimmed = detail::trimView(afterColon);

                        std::vector<std::string> unpackLines;
                        bool didRewrite = false;
                        int savedCounter = tempCounter;
                        const std::string flatTarget =
                            detail::flattenTargetIterative(rawTarget, tempCounter, unpackLines, didRewrite);

                        if (didRewrite) {
                            const bool isInlineBody = !afterColonTrimmed.empty() && afterColonTrimmed[0] != '#';
                            if (isInlineBody) {
                                outLines.push_back(headerIndent + forPrefix + flatTarget + " in " + iterablePart + ":");
                                const std::string bodyIndent = headerIndent + "    ";
                                for (const std::string& u : unpackLines) {
                                    outLines.push_back(bodyIndent + u);
                                }
                                outLines.push_back(bodyIndent + afterColonTrimmed);
                            } else {
                                outLines.push_back(headerIndent + forPrefix + flatTarget + " in " + iterablePart + ":" + afterColon);
                                const std::string bodyIndent = detail::resolveBodyIndent(lines, idx, headerIndent);
                                for (const std::string& u : unpackLines) {
                                    outLines.push_back(bodyIndent + u);
                                }
                            }
                            rewroteLine = true;
                        } else {
                            tempCounter = savedCounter;
                        }
                    }
                }
            }
        } else if (posAfterIndent < line.size() && line[posAfterIndent] != '#') {
            // Standalone multi-level assignment unpacking: e.g. `a, (b, (c, d)) = row`, `(x, y), z = pair`, `a, [b, c] = row`
            const size_t eqPos = detail::findTopLevelSingleEquals(line, posAfterIndent);
            if (eqPos != std::string::npos) {
                const std::string rawLhs = detail::trimView(line.substr(posAfterIndent, eqPos - posAfterIndent));
                const std::string rhsPart = line.substr(eqPos + 1);
                const bool hasNestedSyntax =
                    rawLhs.find('(') != std::string::npos || rawLhs.find('[') != std::string::npos;

                if (hasNestedSyntax &&
                    !detail::trimView(rhsPart).empty() &&
                    detail::findTopLevelSingleEquals(rhsPart, 0) == std::string::npos &&
                    detail::isValidUnpackTarget(rawLhs) &&
                    detail::isBracketBalanced(rhsPart)) {
                    std::vector<std::string> unpackLines;
                    bool didRewrite = false;
                    int savedCounter = tempCounter;
                    const std::string flatLhs =
                        detail::flattenTargetIterative(rawLhs, tempCounter, unpackLines, didRewrite);

                    if (didRewrite && !unpackLines.empty()) {
                        outLines.push_back(headerIndent + flatLhs + " =" + rhsPart);
                        for (const std::string& u : unpackLines) {
                            outLines.push_back(headerIndent + u);
                        }
                        rewroteLine = true;
                    } else {
                        tempCounter = savedCounter;
                    }
                }
            }
        }

        if (!rewroteLine) {
            outLines.push_back(line);
        }

        detail::advanceTripleQuoteState(line, inTripleQuote);
    }

    std::string result;
    result.reserve(afterComps.size() + 64);
    for (size_t i = 0; i < outLines.size(); ++i) {
        if (i > 0) result.push_back('\n');
        result += outLines[i];
    }
    return result;
}

} // namespace pk_compat
