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
        stripDecorators(toks)
        stripDeclarations(toks)
        stripParameterProperties(toks)
        stripAnnotationsAndCasts(toks)
        stripSignatures(toks)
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

    /** Index just past a statement starting at [from]:
     *  its semicolon at depth 0, its string literal
     *  (import/export-from with no semicolon), or the
     *  next declaration starting a new line (ASI). */
    private fun statementEnd(
        toks: List<Tok>,
        from: Int,
        stopAtString: Boolean = false
    ): Int {
        var j = from
        var depth = 0
        while (j < toks.size) {
            val t = toks[j]
            val x = t.text
            if (depth == 0 && j > from && t.newlineBefore &&
                x in DECL_STARTERS + STATEMENT_STARTERS +
                setOf("async", "abstract", "declare", "namespace")
            ) {
                break
            }
            when (x) {
                "(", "{", "[" -> depth++
                ")", "}", "]" -> depth--
            }
            j++
            if (depth <= 0 && x == ";") break
            if (stopAtString && depth <= 0 &&
                t.kind == Kind.STRING
            ) {
                val semi = nextSig(toks, j)
                if (toks.getOrNull(semi)?.text == ";") {
                    j = semi + 1
                }
                break
            }
        }
        return j
    }

    /** Decorators (`@name(args)` before a class or
     *  member) have no QuickJS road; dropping the
     *  decorator keeps the declaration itself runnable
     *  instead of failing the whole provider. A bare
     *  `@` outside a string is never valid plain JS,
     *  so this cannot eat real code. */
    private fun stripDecorators(toks: MutableList<Tok>) {
        var i = 0
        while (i < toks.size) {
            if (toks[i].text != "@" || toks[i].drop) {
                i++
                continue
            }
            var j = nextSig(toks, i + 1)
            // Qualified name: Name (. Name)*
            while (j < toks.size &&
                (toks[j].isWord || toks[j].text == ".")
            ) {
                j = nextSig(toks, j + 1)
            }
            if (toks.getOrNull(j)?.text == "(") {
                j = matchBracket(toks, j)
            }
            dropRange(toks, i, j)
            i = j
        }
    }

    /**
     * Constructor parameter properties
     * (`constructor(private x: string)`) declare AND
     * assign a field in TS. The modifier is stripped
     * later, so the assignment is injected here as
     * the constructor body's first statement (after
     * a `super(...)` call, which must stay first in
     * a derived class). Only constructors that really
     * use the form are touched.
     */
    private fun stripParameterProperties(
        toks: MutableList<Tok>
    ) {
        val insertions = mutableListOf<Pair<Int, String>>()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.drop || t.text != "constructor") {
                i++
                continue
            }
            val open = nextSig(toks, i + 1)
            if (toks.getOrNull(open)?.text != "(") {
                i++
                continue
            }
            val close = matchBracket(toks, open)
            val body = nextSig(toks, close)
            if (toks.getOrNull(body)?.text != "{") {
                i++
                continue
            }
            // Split parameters on top-level commas.
            // Annotation generics may split a segment
            // (`Map<string` / `number>`); the name and
            // its modifier sit in the first segment,
            // which is all this pass needs.
            val names = mutableListOf<String>()
            var segStart = open + 1
            var depth = 0
            fun segment(from: Int, until: Int) {
                var k = nextSig(toks, from)
                var sawModifier = false
                while (k < until && toks[k].isWord &&
                    toks[k].text in MODIFIERS +
                    setOf("override")
                ) {
                    sawModifier = true
                    k = nextSig(toks, k + 1)
                }
                if (sawModifier && k < until &&
                    toks[k].isWord
                ) {
                    names += toks[k].text
                }
            }
            var j = open + 1
            while (j < close - 1) {
                val x = toks[j].text
                when (x) {
                    "(", "[", "{" -> depth++
                    ")", "]", "}" -> depth--
                    "," -> if (depth == 0) {
                        segment(segStart, j)
                        segStart = j + 1
                    }
                }
                j++
            }
            segment(segStart, close - 1)
            if (names.isNotEmpty()) {
                var insertAt = body + 1
                val first = nextSig(toks, insertAt)
                if (toks.getOrNull(first)?.text == "super" &&
                    toks.getOrNull(nextSig(toks, first + 1))
                        ?.text == "("
                ) {
                    insertAt = matchBracket(
                        toks, nextSig(toks, first + 1)
                    )
                    val semi = nextSig(toks, insertAt)
                    if (toks.getOrNull(semi)?.text == ";") {
                        insertAt = semi + 1
                    }
                }
                insertions += insertAt to names.joinToString("") {
                    "this.$it=$it;"
                }
            }
            i = close
        }
        for ((at, text) in insertions.asReversed()) {
            toks.add(at, Tok(Kind.WORD, text))
        }
    }

    /**
     * Signature-only members have no body and no JS
     * form: method/constructor overloads, abstract
     * methods, top-level function overloads and
     * class index signatures. Left in, each is a
     * syntax error that fails the whole provider at
     * install. Runs after annotations, so a signature
     * reads `name(params);` by the time it gets here.
     */
    /** Like nextSig/prevSig but also skips tokens
     *  earlier passes dropped (annotations between
     *  `)` and the overload `;` are still in the
     *  list, marked drop). */
    private fun nextLive(toks: List<Tok>, from: Int): Int {
        var i = from
        while (i < toks.size &&
            (toks[i].kind == Kind.COMMENT || toks[i].drop)
        ) i++
        return i
    }

    private fun prevLive(toks: List<Tok>, from: Int): Int {
        var i = from
        while (i >= 0 &&
            (toks[i].kind == Kind.COMMENT || toks[i].drop)
        ) i--
        return i
    }

    private fun stripSignatures(toks: MutableList<Tok>) {
        val (braceAt, parenAt) = contexts(toks)
        val memberStarters = setOf(
            "{", "}", ";", "static", "async", "get", "set",
            "abstract", "declare", "override", "*"
        ) + MODIFIERS
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.drop) {
                i++
                continue
            }
            // Class index signature: [key: string]: T;
            if (t.text == "[" &&
                braceAt[i] == BraceKind.CLASS &&
                parenAt[i] == null
            ) {
                val prev = prevLive(toks, i - 1)
                val prevText = toks.getOrNull(prev)?.text
                val close = matchBracket(toks, i)
                val inside = toks.subList(
                    i + 1, maxOf(i + 1, close - 1)
                )
                if ((prev < 0 || prevText in memberStarters) &&
                    inside.any { it.text == ":" } &&
                    toks.getOrNull(nextLive(toks, close))
                        ?.text == ":"
                ) {
                    val end = statementEnd(toks, i)
                    dropRange(toks, i, end)
                    i = end
                    continue
                }
            }
            if (!t.isWord) {
                i++
                continue
            }
            val prev = prevLive(toks, i - 1)
            val prevText = toks.getOrNull(prev)?.text
            // Function overload signature.
            if (t.text == "function" && prevText != ".") {
                var name = nextLive(toks, i + 1)
                if (toks.getOrNull(name)?.text == "*") {
                    name = nextLive(toks, name + 1)
                }
                var open = if (toks.getOrNull(name)?.isWord ==
                    true
                ) {
                    nextLive(toks, name + 1)
                } else {
                    name
                }
                // Generic overload: function f<T>(...);
                if (toks.getOrNull(open)?.text == "<") {
                    open = nextSig(
                        toks, matchBracket(toks, open)
                    )
                }
                if (toks.getOrNull(open)?.text == "(") {
                    val close = matchBracket(toks, open)
                    val after = nextLive(toks, close)
                    if (toks.getOrNull(after)?.text == ";") {
                        val from = if (prevText == "async") {
                            prev
                        } else {
                            i
                        }
                        dropRange(toks, from, after + 1)
                        i = after + 1
                        continue
                    }
                }
            }
            // Class member signature.
            if (braceAt[i] == BraceKind.CLASS &&
                parenAt[i] == null &&
                (prev < 0 || prevText in memberStarters ||
                    prevText == "#")
            ) {
                var open = nextLive(toks, i + 1)
                // Generic signature: name<T>(...);
                if (toks.getOrNull(open)?.text == "<") {
                    open = nextSig(
                        toks, matchBracket(toks, open)
                    )
                }
                if (toks.getOrNull(open)?.text == "(") {
                    val close = matchBracket(toks, open)
                    val after = nextLive(toks, close)
                    if (toks.getOrNull(after)?.text == ";") {
                        var from = i
                        while (true) {
                            val p = prevLive(toks, from - 1)
                            val pText = toks.getOrNull(p)?.text
                            if (p >= 0 &&
                                (pText in memberStarters ||
                                    pText == "#") &&
                                pText !in setOf("{", "}", ";")
                            ) {
                                from = p
                            } else {
                                break
                            }
                        }
                        dropRange(toks, from, after + 1)
                        i = after + 1
                        continue
                    }
                }
            }
            i++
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
                            if (afterText in setOf(
                                    "class", "function",
                                    "abstract", "async",
                                    "interface", "type",
                                    "enum", "declare"
                                )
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
                        "interface", "enum",
                        "declare", "abstract" -> {
                            // Handled by those words next
                            // round; drop only `export`.
                            t.drop = true
                        }
                        "type" -> {
                            // export type { X } [from "…"]
                            // is type-only; export type
                            // X = … is an alias the type
                            // branch below drops.
                            val after = nextSig(toks, next + 1)
                            val afterText =
                                toks.getOrNull(after)?.text
                            if (afterText == "{" ||
                                afterText == "*"
                            ) {
                                val end = statementEnd(
                                    toks, i,
                                    stopAtString = true
                                )
                                dropRange(toks, i, end)
                                i = end
                                continue
                            }
                            t.drop = true
                        }
                        "=", "*" -> {
                            // export = X; / export * [as
                            // ns] from "…"; — module
                            // plumbing with no JS form
                            // here; the declaration it
                            // named stays in scope.
                            val end = statementEnd(
                                toks, i,
                                stopAtString = nextText == "*"
                            )
                            dropRange(toks, i, end)
                            i = end
                            continue
                        }
                        else -> t.drop = true
                    }
                }
                "interface" -> {
                    // A variable NAMED interface
                    // (`const interface = …`) is code,
                    // not a declaration.
                    if (prevText != "." &&
                        prevText !in setOf(
                            "const", "let", "var", "=",
                            "(", ",", "return", ":"
                        ) &&
                        toks.getOrNull(nextSig(toks, i + 1))
                            ?.isWord == true
                    ) {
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
                        prevText !in setOf(
                            "const", "let", "var"
                        ) &&
                        toks.getOrNull(nameIdx)?.isWord ==
                        true &&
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
                        toks.getOrNull(nameIdx)?.isWord ==
                        true &&
                        toks.getOrNull(brace)?.text == "{"
                    ) {
                        // const enum X -> const X = {…}
                        // (the replacement carries its
                        // own const).
                        if (prevText == "const" && prev >= 0) {
                            toks[prev].drop = true
                        }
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
                    // Ambient declarations describe code
                    // the host provides; they have no
                    // runtime form. Dropping only the
                    // word left `const console: {…}`
                    // behind — the exact line that made
                    // a real TypeScript provider fail
                    // its install check. Drop the whole
                    // ambient declaration; a `declare`
                    // misused before a real body keeps
                    // the body (drop only the word).
                    var next = nextSig(toks, i + 1)
                    var nextText = toks.getOrNull(next)?.text
                    if (nextText == "export") {
                        toks[next].drop = true
                        next = nextSig(toks, next + 1)
                        nextText = toks.getOrNull(next)?.text
                    }
                    when (nextText) {
                        "module", "namespace", "global" -> {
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
                        "const", "let", "var" -> {
                            // declare const x: T; — but
                            // declare const enum is the
                            // enum branch's to lower.
                            val after = nextSig(toks, next + 1)
                            if (toks.getOrNull(after)?.text ==
                                "enum"
                            ) {
                                t.drop = true
                                toks[next].drop = true
                            } else {
                                val end = statementEnd(toks, i)
                                dropRange(toks, i, end)
                                i = end
                                continue
                            }
                        }
                        "function", "async" -> {
                            var open = next
                            while (open < toks.size &&
                                toks[open].text != "(" &&
                                toks[open].text != ";" &&
                                toks[open].text != "{"
                            ) {
                                open++
                            }
                            if (toks.getOrNull(open)?.text ==
                                "("
                            ) {
                                val close = matchBracket(
                                    toks, open
                                )
                                val after = nextSig(toks, close)
                                if (toks.getOrNull(after)
                                        ?.text == "{"
                                ) {
                                    // Real body: keep it.
                                    t.drop = true
                                } else {
                                    val end = statementEnd(
                                        toks, i
                                    )
                                    dropRange(toks, i, end)
                                    i = end
                                    continue
                                }
                            } else {
                                t.drop = true
                            }
                        }
                        "class", "abstract" -> {
                            var j = next
                            var depth = 0
                            while (j < toks.size) {
                                val x = toks[j].text
                                if (x == "(" || x == "[") depth++
                                if (x == ")" || x == "]") depth--
                                if (depth == 0 &&
                                    (x == "{" || x == ";")
                                ) {
                                    break
                                }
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
                        // declare interface/type/enum:
                        // those branches drop/lower
                        // them next round.
                        else -> t.drop = true
                    }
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
        // A type starting with `(` is a function type
        // `(a: T) => R`: its `=>` and return type are
        // part of the type (row 325, real Anikoto
        // payload param `match: (b: string, t: string)
        // => boolean`). Any other type's depth-0 `=>`
        // ends a return annotation before an arrow
        // body and must not be eaten.
        var functionType = false
        while (i < toks.size) {
            val t = toks[i]
            if (t.kind == Kind.COMMENT) {
                i++
                continue
            }
            val x = t.text
            if (depth == 0 && consumed > 0 && x in stops &&
                !(x == "=>" && functionType)
            ) {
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
            if (depth == 0 && x == "=>" &&
                !functionType
            ) {
                break
            }
            if (consumed == 0 && x == "(") {
                functionType = true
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
        // (...): T => — a return annotation between
        // the params and the arrow. Scan the type
        // (lookahead only) for the arrow at depth 0;
        // a body brace, semicolon or comma first
        // means this was never an arrow.
        if (toks.getOrNull(after)?.text == ":") {
            var j = after + 1
            var depth = 0
            var prevX = ":"
            while (j < toks.size) {
                val x = toks[j].text
                if (depth == 0 && x == "=>") {
                    return ParenKind.PARAMS
                }
                // An object type may open the return
                // type (`(): {a: string} =>`); a body
                // brace after a named type may not.
                val objectType = x == "{" && prevX in setOf(
                    ":", "|", "&", "(", ",", "?"
                )
                if (depth == 0 && !objectType && x in setOf(
                        "{", ";", ",", ")", "]", "}", "="
                    )
                ) {
                    break
                }
                when (x) {
                    "(", "[", "<", "{" -> depth++
                    ")", "]", ">", "}" -> depth--
                    ">>" -> depth -= 2
                }
                prevX = x
                j++
            }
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
        // Generic declaration: name<T>(...) in a class
        // or object body, or function name<T>(...)
        // (row 325, real Anikoto payload:
        // `private parseJson<T>(text: string): T | …`
        // — the `<T>` stripped but the params were
        // read as a call, so `text: string` survived
        // and broke the compile check). A call site
        // `this.foo<T>(x)` has `.` before the name and
        // stays a call; a declaration has a modifier,
        // `{`/`}`/`;`/`,` or `function` before it and
        // a body brace / return colon / overload
        // semicolon after the closing paren.
        if (prevText == ">" || prevText == ">>") {
            var depth = if (prevText == ">>") 2 else 1
            var scan = prev - 1
            while (scan >= 0 && depth > 0) {
                when (toks[scan].text) {
                    ">" -> depth++
                    ">>" -> depth += 2
                    "<" -> depth--
                }
                if (depth > 0) scan--
            }
            val name = prevSig(toks, scan - 1)
            val nameTok = toks.getOrNull(name)
            val beforeName = toks.getOrNull(
                prevSig(toks, name - 1)
            )?.text
            val afterClose = toks.getOrNull(after)?.text
            if (nameTok?.isWord == true &&
                beforeName !in setOf(".", "?.", "=") &&
                afterClose in setOf("{", ":", ";") &&
                (brace == BraceKind.CLASS ||
                    brace == BraceKind.OBJECT ||
                    beforeName in setOf(
                        "function", "export", "default",
                        "async", "static", "get", "set"
                    ) + MODIFIERS)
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
                // `this: Type` parameter: type-only,
                // and `this` is not a legal JS
                // parameter name — drop it with its
                // annotation and one comma.
                t.isWord && t.text == "this" &&
                    parenAt[i] == ParenKind.PARAMS -> {
                    val next = nextSig(toks, i + 1)
                    if (toks.getOrNull(next)?.text == ":") {
                        t.drop = true
                        toks[next].drop = true
                        val stop = dropType(
                            toks, nextSig(toks, next + 1),
                            setOf(",", ")")
                        )
                        if (toks.getOrNull(stop)?.text ==
                            ","
                        ) {
                            toks[stop].drop = true
                            i = stop + 1
                        } else {
                            val prev = prevSig(toks, i - 1)
                            if (toks.getOrNull(prev)?.text ==
                                ","
                            ) {
                                toks[prev].drop = true
                            }
                            i = stop
                        }
                        continue
                    }
                }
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
                // Non-null assertion: a `!` directly
                // after a value is always the TS
                // assertion (logical NOT is a prefix;
                // `!=`/`!==` tokenize as one token).
                // Covers expr!. / expr!() / expr![0] /
                // expr! + x / a bare `return expr!`
                // ending a line — the last shape left
                // a stray `!` that failed a real
                // provider. Prefix positions (after
                // an operator or a keyword) keep it.
                t.text == "!" -> {
                    val prev = prevSig(toks, i - 1)
                    val prevTok = toks.getOrNull(prev)
                    val valueBefore = prevTok != null &&
                        ((prevTok.isWord && prevTok.text !in
                            setOf(
                                "return", "typeof", "case",
                                "in", "of", "new", "delete",
                                "void", "instanceof", "else",
                                "do", "yield", "await"
                            )) ||
                            prevTok.kind in setOf(
                                Kind.NUMBER, Kind.STRING,
                                Kind.TEMPLATE, Kind.REGEX
                            ) ||
                            prevTok.text in setOf(
                                ")", "]", "++", "--"
                            ))
                    if (valueBefore) {
                        t.drop = true
                    }
                }
                // Generics: Name<Type, ...>( / new Name<T>(
                // / Name<T>.member / class X<T> extends
                // Y<T> { / generic arrow <T>(x: T) => x
                // — only when the bracket content looks
                // like types and what follows fits.
                t.text == "<" -> {
                    val prev = prevSig(toks, i - 1)
                    val prevTok = toks.getOrNull(prev)
                    val prevText = prevTok?.text
                    val namedGeneric = prevTok != null &&
                        prevTok.isWord &&
                        prevText !in setOf(
                            "if", "while", "for", "return",
                            "typeof", "case"
                        )
                    // Generic arrow: the `<` opens an
                    // expression, so what precedes it
                    // is an operator/keyword, never a
                    // value a comparison could use.
                    val arrowGeneric = prevText in setOf(
                        "=", "(", ",", "return", ":", "?",
                        "&&", "||", "!", "=>", "async",
                        "case", "[", ";", "{", "}"
                    ) || prev < 0
                    if (namedGeneric || arrowGeneric) {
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
                                        "...", "-", "=",
                                        // Object type members
                                        // separate with `;`
                                        // (row 325:
                                        // foo<{a: number;
                                        // b: string}>(x)).
                                        ";"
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
                        val arrowFits = arrowGeneric &&
                            afterText == "(" && run {
                                val close = matchBracket(
                                    toks, after
                                )
                                val past = nextSig(
                                    toks, close
                                )
                                toks.getOrNull(past)?.text in
                                    setOf("=>", ":")
                            }
                        if (typeLike && (arrowFits ||
                                (namedGeneric && afterText in
                                    setOf(
                                        "(", ".", "?.", "{",
                                        "extends", "implements"
                                    )))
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
                            // catch (e: any) annotation.
                            beforeText == "(" &&
                                toks.getOrNull(
                                    prevSig(toks, beforePrev - 1)
                                )?.text == "catch" -> true
                            // Parameter annotation.
                            inParams && beforeText in setOf(
                                "(", ",", "...", "private",
                                "public", "protected",
                                "readonly", "override",
                                "declare"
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

    /** Drop toks[i]; if it started a line, the next
     *  significant token inherits the line break, so
     *  ASI separation survives (`alt = {}` then
     *  `mirrors = […]` must not fuse into one line
     *  when the `private` between them is dropped). */
    private fun dropKeepingNewline(
        toks: MutableList<Tok>,
        i: Int
    ) {
        val t = toks[i]
        if (t.newlineBefore) {
            val next = nextSig(toks, i + 1)
            toks.getOrNull(next)?.newlineBefore = true
        }
        t.drop = true
    }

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
                    nextTok?.text !in setOf(
                        ":", "(", "=", ",", ";", "}", ")"
                    ) -> {
                    // Only in declaration position: after
                    // { } ; ( , , another modifier, or
                    // a chain word (`static private
                    // readonly x`, `export abstract
                    // class`) — chains the old rule
                    // left half-stripped and broken.
                    // ASI style too (row 325, real
                    // Anikoto payload): semicolon-free
                    // class bodies put `private x = …`
                    // at a line start after a previous
                    // field/method whose last token is
                    // a value (`)`, `0`, `"…"`, `}`) —
                    // only the first modifier after `{`
                    // stripped and the rest broke the
                    // compile check. A line-start
                    // modifier followed by a name is a
                    // declaration unless the previous
                    // token demands an expression
                    // (`x =` / `return` / operators);
                    // a field/method/key NAMED private
                    // is already excluded above (next
                    // token `:` `(` `=` `,` `;` `}`).
                    val asiDecl = t.newlineBefore &&
                        nextTok != null &&
                        (nextTok.isWord ||
                            nextTok.text in setOf(
                                "#", "[", "*"
                            )) &&
                        prevText !in setOf(
                            "=", "(", ",", ":", "?",
                            "=>", "return", "typeof",
                            "case", "in", "of",
                            "instanceof", "new",
                            "delete", "void", "yield",
                            "await", "&&", "||", "??",
                            "+", "-", "*", "/", "%",
                            "<", ">", "<=", ">=",
                            "==", "===", "!=", "!==",
                            "&", "|", "^", "~", "!",
                            "...", "?.", "."
                        )
                    if (prevText in setOf(
                            "{", "}", ";", "(", ",",
                            "static", "export", "default",
                            "async"
                        ) || prev < 0 || asiDecl ||
                        toks.getOrNull(prev)?.text in MODIFIERS
                    ) {
                        dropKeepingNewline(toks, i)
                    }
                }
                // accessor x = 1 -> x = 1 (a field or
                // method NAMED accessor keeps its name:
                // next token = or ( means name).
                t.text == "accessor" && prevText != "." &&
                    nextTok != null &&
                    (nextTok.isWord || nextTok.text == "#" ||
                        nextTok.text == "[") &&
                    prevText in setOf(
                        "{", "}", ";", "static"
                    ) + MODIFIERS -> {
                    dropKeepingNewline(toks, i)
                }
                // using x = … / await using x = … ->
                // const x = … (no disposal road in
                // the sandbox; the binding still works).
                t.text == "using" && prevText != "." &&
                    nextTok?.isWord == true &&
                    toks.getOrNull(nextSig(toks, next + 1))
                        ?.text in setOf("=", ":") &&
                    (prev < 0 || prevText in setOf(
                        "{", "}", ";", "(", "await",
                        "export"
                    )) -> {
                    toks[i] = Tok(Kind.WORD, "const").also {
                        it.newlineBefore = t.newlineBefore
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
                    // A method NAMED async (`async() {}`)
                    // keeps its name; async (x) => and
                    // async name() lose the keyword.
                    val namedMethod = nextTok.text == "(" &&
                        run {
                            val close = matchBracket(toks, next)
                            toks.getOrNull(
                                nextSig(toks, close)
                            )?.text in setOf("{", ":", ";")
                        }
                    if (!namedMethod) {
                        dropKeepingNewline(toks, i)
                    }
                }
                // await expr -> expr (host answers are
                // already values). Property/key/variable
                // named await stays.
                t.text == "await" && prevText != "." &&
                    nextTok?.text !in setOf(
                        ":", "=", ";", ",", ")", "]", "}"
                    ) -> {
                    dropKeepingNewline(toks, i)
                }
            }
            i++
        }
    }
}
