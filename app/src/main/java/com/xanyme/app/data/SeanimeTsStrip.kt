package com.xanyme.app.data

/**
 * TypeScript -> JavaScript type stripper (Patch 3
 * spike) + async/await flattening for the QuickJS
 * sandbox.
 *
 * Why: most Seanime providers are .ts, and the
 * embedded QuickJS (app.cash.quickjs 0.9.2, already
 * in the app for extensions; arm64 + armeabi-v7a
 * native libs verified in its AAR) runs plain JS
 * only, with no Promise road out of evaluate().
 * The host bindings are therefore SYNCHRONOUS
 * (fetch returns its response object directly,
 * text()/json() answer at once — the same shape
 * Seanime's own host gives providers), and this
 * stripper removes `async`/`await` so provider code
 * runs straight through on those sync answers.
 * Explicit Promise use hits a synchronous Promise
 * shim in the runtime prelude.
 *
 * This is a token-level stripper, not a compiler:
 * strings, template literals, regex literals and
 * comments pass through untouched; type-only syntax
 * (interfaces, type aliases, annotations, casts,
 * generics, access modifiers, enums) is removed or
 * lowered. Anything it cannot handle fails the
 * install-time compile check and the viewer is told
 * plainly that this TypeScript provider is not
 * supported yet — never a silent broken install.
 * Pure, contract-tested.
 */
object SeanimeTsStrip {

    private enum class Kind { WORD, NUMBER, STRING, TEMPLATE, REGEX, PUNCT, COMMENT }

    private data class Tok(
        val kind: Kind,
        val text: String,
        var drop: Boolean = false,
        // ASI is load-bearing (class fields, return
        // statements): output keeps the original
        // line breaks so one-line joining can never
        // fuse two statements.
        var newlineBefore: Boolean = false
    ) {
        val isWord get() = kind == Kind.WORD
    }

    /** Strip types + async/await from [source].
     *  JavaScript payloads go through the same road
     *  (async/await flattening applies to both). */
    fun strip(source: String): String {
        val toks = tokenize(source)
        stripDeclarations(toks)
        stripAnnotationsAndCasts(toks)
        stripModifiersAndAsync(toks)
        val out = StringBuilder(source.length)
        var prev: Tok? = null
        for (tok in toks) {
            // Comments never reach the output: a kept
            // line comment could comment out the
            // rest of its line.
            if (tok.drop || tok.kind == Kind.COMMENT) {
                continue
            }
            if (prev != null && tok.newlineBefore) {
                out.append('\n')
            } else if (prev != null &&
                needsSpace(prev, tok)
            ) {
                out.append(' ')
            }
            out.append(tok.text)
            prev = tok
        }
        return out.toString()
    }

    private fun needsSpace(a: Tok, b: Tok): Boolean {
        val last = a.text.lastOrNull() ?: return false
        val first = b.text.firstOrNull() ?: return false
        if (last.isLetterOrDigit() || last == '_' || last == '$') {
            return first.isLetterOrDigit() || first == '_' ||
                first == '$'
        }
        // Keep `+ +`, `- -`, `/ /` from fusing.
        return (last == '+' && first == '+') ||
            (last == '-' && first == '-') ||
            (last == '/' && (first == '/' || first == '*'))
    }

    // ---- Tokenizer ----

    private fun tokenize(src: String): MutableList<Tok> {
        val toks = mutableListOf<Tok>()
        var i = 0
        val n = src.length
        var pendingNewline = false
        fun prevSignificant(): Tok? =
            toks.lastOrNull { it.kind != Kind.COMMENT }
        while (i < n) {
            val c = src[i]
            val startIndex = i
            when {
                c.isWhitespace() -> {
                    if (c == '\n') pendingNewline = true
                    i++
                }
                c == '/' && i + 1 < n && src[i + 1] == '/' -> {
                    var j = i
                    while (j < n && src[j] != '\n') j++
                    toks += Tok(Kind.COMMENT, src.substring(i, j))
                    i = j
                }
                c == '/' && i + 1 < n && src[i + 1] == '*' -> {
                    var j = i + 2
                    while (j + 1 < n &&
                        !(src[j] == '*' && src[j + 1] == '/')
                    ) {
                        j++
                    }
                    j = minOf(n, j + 2)
                    toks += Tok(Kind.COMMENT, src.substring(i, j))
                    i = j
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n) {
                        if (src[j] == '\\') {
                            j += 2
                            continue
                        }
                        if (src[j] == c || src[j] == '\n') break
                        j++
                    }
                    j = minOf(n, j + 1)
                    toks += Tok(Kind.STRING, src.substring(i, j))
                    i = j
                }
                c == '`' -> {
                    // Template literal: copy verbatim,
                    // honouring ${ } nesting so a backtick
                    // inside an expression cannot end it.
                    var j = i + 1
                    var depth = 0
                    while (j < n) {
                        val ch = src[j]
                        if (ch == '\\') {
                            j += 2
                            continue
                        }
                        if (depth == 0 && ch == '`') {
                            j++
                            break
                        }
                        if (ch == '$' && j + 1 < n &&
                            src[j + 1] == '{'
                        ) {
                            depth++
                            j += 2
                            continue
                        }
                        if (depth > 0 && ch == '{') depth++
                        if (depth > 0 && ch == '}') depth--
                        if (depth > 0 && (ch == '"' || ch == '\'')) {
                            var k = j + 1
                            while (k < n && src[k] != ch) {
                                if (src[k] == '\\') k++
                                k++
                            }
                            j = k
                        }
                        j++
                    }
                    toks += Tok(Kind.TEMPLATE, src.substring(i, j))
                    i = j
                }
                c == '/' && regexAllowedAfter(prevSignificant()) -> {
                    var j = i + 1
                    var inClass = false
                    var ok = false
                    while (j < n) {
                        val ch = src[j]
                        if (ch == '\\') {
                            j += 2
                            continue
                        }
                        if (ch == '\n') break
                        if (ch == '[') inClass = true
                        if (ch == ']') inClass = false
                        if (ch == '/' && !inClass) {
                            ok = true
                            j++
                            break
                        }
                        j++
                    }
                    if (ok) {
                        while (j < n &&
                            (src[j].isLetter())
                        ) {
                            j++
                        }
                        toks += Tok(Kind.REGEX, src.substring(i, j))
                        i = j
                    } else {
                        toks += Tok(Kind.PUNCT, "/")
                        i++
                    }
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    var j = i
                    while (j < n &&
                        (src[j].isLetterOrDigit() ||
                            src[j] == '_' || src[j] == '$')
                    ) {
                        j++
                    }
                    toks += Tok(Kind.WORD, src.substring(i, j))
                    i = j
                }
                c.isDigit() ||
                    (c == '.' && i + 1 < n && src[i + 1].isDigit()) -> {
                    var j = i
                    while (j < n &&
                        (src[j].isLetterOrDigit() ||
                            src[j] == '.' || src[j] == '_')
                    ) {
                        // Stop `1.toString` fusing wrongly:
                        // a dot followed by a letter ends
                        // the number.
                        if (src[j] == '.' && j + 1 < n &&
                            src[j + 1].isLetter()
                        ) {
                            break
                        }
                        j++
                    }
                    toks += Tok(Kind.NUMBER, src.substring(i, j))
                    i = j
                }
                else -> {
                    val three = src.substring(i, minOf(n, i + 3))
                    val two = src.substring(i, minOf(n, i + 2))
                    val punct = when {
                        three in THREE -> three
                        two in TWO -> two
                        else -> c.toString()
                    }
                    toks += Tok(Kind.PUNCT, punct)
                    i += punct.length
                }
            }
            if (toks.isNotEmpty() &&
                toks.last().newlineBefore.not() &&
                pendingNewline
            ) {
                // Only the first token after the break
                // carries it; whitespace itself adds
                // no token.
                if (startIndex < i &&
                    !src[startIndex].isWhitespace()
                ) {
                    toks.last().newlineBefore = true
                    pendingNewline = false
                }
            }
        }
        return toks
    }

    private val THREE = setOf(
        "...", "===", "!==", "**=", "<<=", ">>=",
        ">>>", "&&=", "||=", "??="
    )
    private val TWO = setOf(
        "=>", "==", "!=", "<=", ">=", "&&", "||",
        "??", "?.", "++", "--", "+=", "-=", "*=",
        "/=", "%=", "**", "<<", ">>", "&=", "|=",
        "^=", "::"
    )

    private fun regexAllowedAfter(prev: Tok?): Boolean {
        if (prev == null) return true
        return when (prev.kind) {
            Kind.NUMBER, Kind.STRING, Kind.TEMPLATE,
            Kind.REGEX -> false
            Kind.WORD -> prev.text in REGEX_PREFIX_WORDS
            Kind.PUNCT -> prev.text !in setOf(")", "]", "}")
            Kind.COMMENT -> true
        }
    }

    private val REGEX_PREFIX_WORDS = setOf(
        "return", "typeof", "case", "in", "of", "new",
        "delete", "void", "instanceof", "do", "else",
        "yield", "await"
    )

    // ---- Helpers over the token list ----

    private fun nextSig(toks: List<Tok>, from: Int): Int {
        var i = from
        while (i < toks.size && toks[i].kind == Kind.COMMENT) i++
        return i
    }

    private fun prevSig(toks: List<Tok>, from: Int): Int {
        var i = from
        while (i >= 0 && toks[i].kind == Kind.COMMENT) i--
        return i
    }

    /** Index just past the bracket matching toks[open]. */
    private fun matchBracket(toks: List<Tok>, open: Int): Int {
        val openText = toks[open].text
        val closeText = when (openText) {
            "(" -> ")"
            "{" -> "}"
            "[" -> "]"
            "<" -> ">"
            else -> return open + 1
        }
        var depth = 0
        var i = open
        while (i < toks.size) {
            val t = toks[i]
            if (t.kind == Kind.PUNCT) {
                if (t.text == openText) depth++
                if (t.text == closeText) {
                    depth--
                    if (depth == 0) return i + 1
                }
                // `>>` closing two generic levels.
                if (openText == "<" && t.text == ">>") {
                    depth -= 2
                    if (depth <= 0) return i + 1
                }
            }
            i++
        }
        return toks.size
    }

    private fun dropRange(toks: List<Tok>, from: Int, until: Int) {
        for (i in from until minOf(until, toks.size)) {
            toks[i].drop = true
        }
    }

    // ---- Pass 1: type-only declarations ----

    private fun stripDeclarations(toks: MutableList<Tok>) {
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.drop || !t.isWord) {
                i++
                continue
            }
            val prev = prevSig(toks, i - 1)
            val prevText = if (prev >= 0) toks[prev].text else ""
            when (t.text) {
                "import" -> {
                    // import ... from "..."; / import "...";
                    // (dynamic import( stays).
                    val next = nextSig(toks, i + 1)
                    if (next < toks.size &&
                        toks[next].text != "(" &&
                        toks[next].text != "."
                    ) {
                        var j = i
                        while (j < toks.size) {
                            val end = toks[j].text == ";"
                            toks[j].drop = true
                            j++
                            if (end) break
                            // No-semicolon import ends at
                            // its string literal.
                            if (toks[j - 1].kind == Kind.STRING) {
                                break
                            }
                        }
                        i = j
                        continue
                    }
                }
                "export" -> {
                    val next = nextSig(toks, i + 1)
                    val nextText = toks.getOrNull(next)?.text
                    when (nextText) {
                        "default" -> {
                            val after = nextSig(toks, next + 1)
                            val afterText =
                                toks.getOrNull(after)?.text
                            if (afterText == "class" ||
                                afterText == "function"
                            ) {
                                // export default class X
                                // -> class X
                                t.drop = true
                                toks[next].drop = true
                            } else {
                                // export default <expr>;
                                // -> drop the statement
                                var j = i
                                var depth = 0
                                while (j < toks.size) {
                                    val x = toks[j].text
                                    if (x == "(" || x == "{" ||
                                        x == "["
                                    ) {
                                        depth++
                                    }
                                    if (x == ")" || x == "}" ||
                                        x == "]"
                                    ) {
                                        depth--
                                    }
                                    toks[j].drop = true
                                    j++
                                    if (depth <= 0 &&
                                        toks[j - 1].text == ";"
                                    ) {
                                        break
                                    }
                                }
                                i = j
                                continue
                            }
                        }
                        "{" -> {
                            val end = matchBracket(toks, next)
                            var j = end
                            val after = nextSig(toks, j)
                            if (toks.getOrNull(after)?.text ==
                                "from"
                            ) {
                                j = after + 1
                                val str = nextSig(toks, j)
                                j = str + 1
                            }
                            val semi = nextSig(toks, j)
                            if (toks.getOrNull(semi)?.text == ";") {
                                j = semi + 1
                            }
                            dropRange(toks, i, j)
                            i = j
                            continue
                        }
                        "interface", "type", "enum",
                        "declare", "abstract" -> {
                            // Handled by those words next
                            // round; drop only `export`.
                            t.drop = true
                        }
                        else -> t.drop = true
                    }
                }
                "interface" -> {
                    if (prevText != ".") {
                        // interface X extends Y { ... }
                        var j = nextSig(toks, i + 1)
                        while (j < toks.size &&
                            toks[j].text != "{"
                        ) {
                            j++
                        }
                        val end = if (j < toks.size) {
                            matchBracket(toks, j)
                        } else {
                            toks.size
                        }
                        dropRange(toks, i, end)
                        i = end
                        continue
                    }
                }
                "type" -> {
                    // type X = ...; (only when shaped
                    // like an alias: type Name [<...>] =)
                    val nameIdx = nextSig(toks, i + 1)
                    var j = nameIdx
                    if (toks.getOrNull(j)?.isWord == true) {
                        j = nextSig(toks, j + 1)
                        if (toks.getOrNull(j)?.text == "<") {
                            j = matchBracket(toks, j)
                            j = nextSig(toks, j)
                        }
                    }
                    if (prevText != "." &&
                        toks.getOrNull(j)?.text == "="
                    ) {
                        var k = j + 1
                        var depth = 0
                        while (k < toks.size) {
                            val x = toks[k].text
                            // ASI: `type X = "a" | "b"`
                            // with no semicolon ends
                            // where the next declaration
                            // starts — never eat it.
                            if (depth == 0 && k > j + 1 &&
                                x in DECL_STARTERS
                            ) {
                                break
                            }
                            if (x == "{" || x == "(" ||
                                x == "[" || x == "<"
                            ) {
                                depth++
                            }
                            if (x == "}" || x == ")" ||
                                x == "]" || x == ">"
                            ) {
                                depth--
                            }
                            if (depth <= 0 && x == ";") {
                                k++
                                break
                            }
                            // ASI: closing brace at depth
                            // 0 followed by a declaration
                            // keyword ends the alias.
                            if (depth == 0 && x == "}" &&
                                toks.getOrNull(
                                    nextSig(toks, k + 1)
                                )?.text in DECL_STARTERS
                            ) {
                                k++
                                break
                            }
                            k++
                        }
                        dropRange(toks, i, k)
                        i = k
                        continue
                    }
                }
                "enum" -> {
                    // enum X { A, B = 2, C = "c" }
                    // -> const X = { A: 0, B: 2, C: "c" };
                    val nameIdx = nextSig(toks, i + 1)
                    val brace = nextSig(toks, nameIdx + 1)
                    if (prevText != "." &&
                        toks.getOrNull(brace)?.text == "{"
                    ) {
                        val end = matchBracket(toks, brace)
                        val members = mutableListOf<String>()
                        var value = 0
                        var k = brace + 1
                        while (k < end - 1) {
                            val m = toks[k]
                            if (m.isWord) {
                                val eq = nextSig(toks, k + 1)
                                if (toks.getOrNull(eq)?.text ==
                                    "="
                                ) {
                                    val v = nextSig(toks, eq + 1)
                                    val vText =
                                        toks.getOrNull(v)?.text
                                            ?: "0"
                                    val neg =
                                        if (vText == "-") {
                                            val nv = nextSig(
                                                toks, v + 1
                                            )
                                            "-" + (
                                                toks.getOrNull(nv)
                                                    ?.text ?: "0"
                                                )
                                        } else {
                                            vText
                                        }
                                    members +=
                                        "${m.text}: $neg"
                                    neg.toIntOrNull()?.let {
                                        value = it + 1
                                    }
                                    k = v + 1
                                } else {
                                    members +=
                                        "${m.text}: $value"
                                    value++
                                    k++
                                }
                            } else {
                                k++
                            }
                        }
                        val name = toks.getOrNull(nameIdx)
                            ?.text ?: "Enum"
                        dropRange(toks, i, end)
                        toks[i] = Tok(
                            Kind.WORD,
                            "const $name = {" +
                                members.joinToString(", ") +
                                "};"
                        )
                        i = end
                        continue
                    }
                }
                "declare" -> {
                    // declare const/function/class/...:
                    // ambient — drop the statement, or
                    // just the word before a real body.
                    val next = nextSig(toks, i + 1)
                    val nextText = toks.getOrNull(next)?.text
                    if (nextText == "module" ||
                        nextText == "namespace" ||
                        nextText == "global"
                    ) {
                        var j = next
                        while (j < toks.size &&
                            toks[j].text != "{" &&
                            toks[j].text != ";"
                        ) {
                            j++
                        }
                        val end = if (toks.getOrNull(j)
                                ?.text == "{"
                        ) {
                            matchBracket(toks, j)
                        } else {
                            j + 1
                        }
                        dropRange(toks, i, end)
                        i = end
                        continue
                    }
                    t.drop = true
                }
            }
            i++
        }
    }

    private val STATEMENT_STARTERS = setOf(
        "const", "let", "var", "function", "class",
        "return", "if", "for", "while", "do", "switch",
        "throw", "try", "export", "import", "break",
        "continue"
    )

    private val DECL_STARTERS = setOf(
        "class", "function", "const", "let", "var",
        "interface", "type", "enum", "export", "import"
    )

    // ---- Pass 2: annotations, casts, generics ----

    /**
     * Drop a type starting at [from] (just after ':'
     * or 'as' etc.). Stops before a token in [stops]
     * at nesting depth 0. Returns index of the stop.
     */
    private fun dropType(
        toks: List<Tok>,
        from: Int,
        stops: Set<String>
    ): Int {
        var i = from
        var depth = 0
        var consumed = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.kind == Kind.COMMENT) {
                i++
                continue
            }
            val x = t.text
            if (depth == 0 && consumed > 0 && x in stops) {
                break
            }
            // ASI: a type with no semicolon ends where
            // the next statement starts (`let x: T`
            // then `while (...)`, `as T` then
            // `const y = ...`) — never eat it. A type
            // continuing after | & , . ? : => is not
            // at a statement boundary.
            if (depth == 0 && consumed > 0 &&
                x in STATEMENT_STARTERS
            ) {
                val prev = prevSig(toks, i - 1)
                val prevText = toks.getOrNull(prev)?.text
                if (prevText !in setOf(
                        "|", "&", ",", ".", "?", ":",
                        "=>", "<", "(", "["
                    )
                ) {
                    break
                }
            }
            if (x == "{" || x == "(" || x == "[" ||
                x == "<"
            ) {
                // A `{` at depth 0 after a consumed type
                // is a function/class body, not part of
                // the type — unless the type IS an
                // object type (nothing consumed yet, or
                // after | & , ( =>).
                if (x == "{" && depth == 0 && consumed > 0) {
                    val prev = prevSig(toks, i - 1)
                    val prevText = toks.getOrNull(prev)?.text
                    if (prevText !in setOf(
                            "|", "&", ",", "(", "=>", "?", ":"
                        )
                    ) {
                        break
                    }
                }
                depth++
            } else if (x == "}" || x == ")" || x == "]" ||
                x == ">"
            ) {
                if (depth == 0) break
                depth--
            } else if (x == ">>") {
                if (depth == 0) break
                depth = maxOf(0, depth - 2)
            }
            if (depth == 0 && x == "=>") {
                // Function type (a: T) => R: the =>
                // belongs to the type only inside
                // parens; at depth 0 it ends a return
                // annotation before an arrow body.
                break
            }
            t.drop = true
            consumed++
            i++
        }
        return i
    }

    private enum class BraceKind { CLASS, OBJECT, BLOCK }
    private enum class ParenKind { PARAMS, CALL, CONTROL }

    /** Innermost brace/paren context per token, so an
     *  object-literal colon (`{a: 1}`) is never read
     *  as a type annotation and a class-field colon
     *  (`x: string`) always is. */
    private fun contexts(
        toks: List<Tok>
    ): Pair<Array<BraceKind?>, Array<ParenKind?>> {
        val braceAt = arrayOfNulls<BraceKind>(toks.size)
        val parenAt = arrayOfNulls<ParenKind>(toks.size)
        val braces = ArrayDeque<BraceKind>()
        val parens = ArrayDeque<ParenKind>()
        for (i in toks.indices) {
            braceAt[i] = braces.lastOrNull()
            parenAt[i] = parens.lastOrNull()
            val t = toks[i]
            if (t.kind != Kind.PUNCT) continue
            when (t.text) {
                "{" -> braces.addLast(braceKind(toks, i))
                "}" -> if (braces.isNotEmpty()) {
                    braces.removeLast()
                }
                "(" -> parens.addLast(
                    parenKind(toks, i, braces.lastOrNull())
                )
                ")" -> if (parens.isNotEmpty()) {
                    parens.removeLast()
                }
            }
        }
        return braceAt to parenAt
    }

    private fun braceKind(
        toks: List<Tok>,
        open: Int
    ): BraceKind {
        val prev = prevSig(toks, open - 1)
        val prevTok = toks.getOrNull(prev)
        val prevText = prevTok?.text
        // class X extends Y implements Z {
        var scan = prev
        var steps = 0
        while (scan >= 0 && steps < 16) {
            val x = toks[scan].text
            if (x == "class") return BraceKind.CLASS
            if (x in setOf(";", "{", "}", "(", ")", "=")) {
                break
            }
            scan = prevSig(toks, scan - 1)
            steps++
        }
        return when {
            prevText in setOf(
                "=", "(", "[", ",", ":", "?", "return",
                "&&", "||", "!", "??", "=>"
            ) && prevText != "=>" -> BraceKind.OBJECT
            prevText == "=>" -> BraceKind.BLOCK
            prevText in setOf(
                ")", "else", "try", "finally", "do",
                "{", "}", ";"
            ) -> BraceKind.BLOCK
            prevTok?.isWord == true -> BraceKind.OBJECT
            else -> BraceKind.BLOCK
        }
    }

    private fun parenKind(
        toks: List<Tok>,
        open: Int,
        brace: BraceKind?
    ): ParenKind {
        val prev = prevSig(toks, open - 1)
        val prevTok = toks.getOrNull(prev)
        val prevText = prevTok?.text
        val before = prevSig(toks, prev - 1)
        val beforeText = toks.getOrNull(before)?.text
        if (prevText in setOf(
                "if", "for", "while", "switch", "catch",
                "with"
            )
        ) {
            return ParenKind.CONTROL
        }
        if (prevText == "function" ||
            beforeText == "function"
        ) {
            return ParenKind.PARAMS
        }
        // Arrow params: (...) => or (...): T =>
        val close = matchBracket(toks, open)
        val after = nextSig(toks, close)
        if (toks.getOrNull(after)?.text == "=>") {
            return ParenKind.PARAMS
        }
        // Method definition: name( in a class body
        // (previous member may have no semicolon, so
        // what precedes the name varies — what
        // follows the closing paren decides: a body
        // brace or a return-type colon), or name(
        // after { or , in an object literal. A call
        // in a field initializer has = or . before
        // the name and stays a call.
        if (prevTok?.isWord == true &&
            prevText !in setOf(
                "return", "typeof", "new", "delete",
                "void", "case", "in", "of"
            )
        ) {
            val afterClose = toks.getOrNull(after)?.text
            if (brace == BraceKind.CLASS &&
                beforeText !in setOf(".", "=", "?.") &&
                afterClose in setOf("{", ":")
            ) {
                return ParenKind.PARAMS
            }
            if (brace == BraceKind.OBJECT &&
                beforeText in setOf("{", ",", "async") &&
                afterClose in setOf("{", ":")
            ) {
                return ParenKind.PARAMS
            }
        }
        return ParenKind.CALL
    }

    private fun stripAnnotationsAndCasts(
        toks: MutableList<Tok>
    ) {
        val (braceAt, parenAt) = contexts(toks)
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.drop) {
                i++
                continue
            }
            when {
                // `as Type` / `satisfies Type` casts.
                t.isWord && (t.text == "as" ||
                    t.text == "satisfies") -> {
                    val prev = prevSig(toks, i - 1)
                    val prevText = toks.getOrNull(prev)?.text
                    val next = nextSig(toks, i + 1)
                    // Not a property/key named as.
                    if (prevText != "." &&
                        toks.getOrNull(next)?.text != ":"
                    ) {
                        t.drop = true
                        i = dropType(
                            toks, next,
                            setOf(
                                ",", ")", "]", "}", ";", "=",
                                "==", "===", "!=", "!==",
                                "&&", "||", "??", "?", ":",
                                "+", "-", "*", "/", "%",
                                "<", ">", "<=", ">=",
                                "instanceof", "in", "of"
                            )
                        )
                        continue
                    }
                }
                // Non-null assertion: expr!. / expr!) …
                t.text == "!" -> {
                    val next = nextSig(toks, i + 1)
                    val nextText = toks.getOrNull(next)?.text
                    val prev = prevSig(toks, i - 1)
                    val prevTok = toks.getOrNull(prev)
                    if (nextText in setOf(
                            ".", "?.", ")", ",", ";", "]",
                            "}", "&&", "||", "??"
                        ) && prevTok != null &&
                        (prevTok.isWord ||
                            prevTok.text in setOf(")", "]"))
                    ) {
                        t.drop = true
                    }
                }
                // Generics: Name<Type, ...>( / new Name<T>(
                // / Name<T>.member — only when the
                // bracket content looks like types and
                // what follows is a call/member.
                t.text == "<" -> {
                    val prev = prevSig(toks, i - 1)
                    val prevTok = toks.getOrNull(prev)
                    if (prevTok != null && prevTok.isWord &&
                        prevTok.text !in setOf(
                            "if", "while", "for", "return",
                            "typeof", "case"
                        )
                    ) {
                        val end = matchBracket(toks, i)
                        val after = nextSig(toks, end)
                        val afterText =
                            toks.getOrNull(after)?.text
                        val inner = toks.subList(
                            i + 1, maxOf(i + 1, end - 1)
                        ).filter { !it.drop }
                        val typeLike = inner.isNotEmpty() &&
                            inner.all {
                                it.isWord ||
                                    it.kind == Kind.STRING ||
                                    it.text in setOf(
                                        ",", ".", "|", "&",
                                        "[", "]", "<", ">",
                                        ">>", "?", ":", "{",
                                        "}", "(", ")", "=>",
                                        "...", "-"
                                    ) ||
                                    it.kind == Kind.NUMBER
                            } && inner.any {
                                it.isWord &&
                                    it.text.firstOrNull()
                                        ?.isUpperCase() == true ||
                                    it.text in setOf(
                                        "string", "number",
                                        "boolean", "any",
                                        "unknown", "void",
                                        "object", "never",
                                        "this"
                                    )
                            }
                        if (typeLike &&
                            afterText in setOf("(", ".", "?.")
                        ) {
                            dropRange(toks, i, end)
                            i = end
                            continue
                        }
                    }
                }
                // Annotations: `name: Type` in parameter,
                // variable, class-field and return
                // positions; `name?: Type`; destructuring
                // defaults keep working because the type
                // stops at `=`. Context decides: object
                // literal, ternary, label and case colons
                // are never annotations.
                t.text == ":" -> {
                    val prev = prevSig(toks, i - 1)
                    val prevTok = toks.getOrNull(prev)
                    val beforePrev = prevSig(toks, prev - 1)
                    val beforeText =
                        toks.getOrNull(beforePrev)?.text
                    val inParams =
                        parenAt[i] == ParenKind.PARAMS
                    val inClass =
                        braceAt[i] == BraceKind.CLASS &&
                            parenAt[i] == null
                    val isAnnotation = when {
                        prevTok == null -> false
                        // `) : Type {` / `) : Type =>`
                        // return annotation (the paren
                        // that just closed held params,
                        // or a method name precedes it).
                        prevTok.text == ")" -> {
                            var depth = 0
                            var open = prev
                            while (open >= 0) {
                                if (toks[open].text == ")") {
                                    depth++
                                }
                                if (toks[open].text == "(") {
                                    depth--
                                    if (depth == 0) break
                                }
                                open--
                            }
                            open >= 0 &&
                                parenKind(
                                    toks, open, braceAt[open]
                                ) == ParenKind.PARAMS
                        }
                        // name?: / name!: in params or
                        // a class body.
                        (prevTok.text == "?" ||
                            prevTok.text == "!") &&
                            toks.getOrNull(beforePrev)
                                ?.isWord == true &&
                            (inParams || inClass) -> true
                        prevTok.isWord -> when {
                            // Parameter annotation.
                            inParams && beforeText in setOf(
                                "(", ",", "...", "private",
                                "public", "protected",
                                "readonly", "override"
                            ) -> true
                            // Class field annotation.
                            inClass && beforeText in setOf(
                                "{", "}", ";", "private",
                                "public", "protected",
                                "readonly", "static",
                                "abstract", "declare",
                                "override", "async"
                            ) -> true
                            // Variable annotation:
                            // const/let/var name: Type,
                            // and later declarators after
                            // a comma outside object/call
                            // position.
                            beforeText in setOf(
                                "const", "let", "var"
                            ) -> true
                            beforeText == "," &&
                                braceAt[i] !=
                                BraceKind.OBJECT &&
                                parenAt[i] == null -> true
                            else -> false
                        }
                        // Destructured param: ({a, b}: T)
                        (prevTok.text == "}" ||
                            prevTok.text == "]") &&
                            inParams -> true
                        else -> false
                    }
                    if (isAnnotation) {
                        if (prevTok?.text == "?" ||
                            prevTok?.text == "!"
                        ) {
                            prevTok.drop = true
                        }
                        t.drop = true
                        i = dropType(
                            toks, nextSig(toks, i + 1),
                            setOf(
                                ",", ")", ";", "=", "{",
                                "=>"
                            )
                        )
                        continue
                    }
                }
            }
            i++
        }
    }

    // ---- Pass 3: modifiers + async/await ----

    private val MODIFIERS = setOf(
        "private", "public", "protected", "readonly",
        "abstract", "override", "declare"
    )

    private fun stripModifiersAndAsync(
        toks: MutableList<Tok>
    ) {
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.drop || !t.isWord) {
                i++
                continue
            }
            val prev = prevSig(toks, i - 1)
            val prevText = toks.getOrNull(prev)?.text
            val next = nextSig(toks, i + 1)
            val nextTok = toks.getOrNull(next)
            when {
                t.text in MODIFIERS && prevText != "." &&
                    nextTok?.text != ":" &&
                    nextTok?.text != "(" -> {
                    // Only in declaration position: after
                    // { } ; ( , or another modifier, or
                    // before a member name.
                    if (prevText in setOf(
                            "{", "}", ";", "(", ","
                        ) || prev < 0 ||
                        toks.getOrNull(prev)?.text in MODIFIERS
                    ) {
                        t.drop = true
                    }
                }
                // implements X, Y { -> {
                t.text == "implements" && prevText != "." -> {
                    var j = next
                    while (j < toks.size &&
                        toks[j].text != "{"
                    ) {
                        toks[j].drop = true
                        j++
                    }
                    t.drop = true
                    i = j
                    continue
                }
                // async function / async name( / async (
                // / async x => : drop the keyword; the
                // body runs synchronously on sync host
                // answers.
                t.text == "async" && prevText != "." &&
                    nextTok != null &&
                    nextTok.text != ":" &&
                    nextTok.text != "=" &&
                    nextTok.text != "," &&
                    nextTok.text != ")" &&
                    nextTok.text != ";" -> {
                    t.drop = true
                }
                // await expr -> expr (host answers are
                // already values). Property/key named
                // await stays.
                t.text == "await" && prevText != "." &&
                    nextTok?.text != ":" -> {
                    t.drop = true
                }
            }
            i++
        }
    }
}
