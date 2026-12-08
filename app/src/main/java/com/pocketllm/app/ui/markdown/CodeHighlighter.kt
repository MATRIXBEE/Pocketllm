package com.pocketllm.app.ui.markdown

enum class TokenKind { KEYWORD, STRING, COMMENT, NUMBER, TYPE, ANNOTATION }

data class CodeToken(val start: Int, val end: Int, val kind: TokenKind)

/**
 * Lightweight lexical highlighter for the languages small models most often write.
 * It is deliberately approximate (no grammar), linear-time, and safe on partial input.
 */
object CodeHighlighter {

    private data class Lang(
        val keywords: Set<String>,
        val lineComments: List<String>,
        val blockComment: Pair<String, String>?,
        val tripleQuotes: Boolean = false,
        val backtickStrings: Boolean = false,
        val caseInsensitive: Boolean = false,
        val annotations: Boolean = false,
    )

    private fun kw(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()

    private val cLike = "if else for while do switch case break continue return goto default sizeof " +
        "struct union enum typedef const static extern volatile inline void char short int long " +
        "float double signed unsigned bool true false NULL nullptr"

    private val languages: Map<String, Lang> = buildMap {
        val kotlin = Lang(kw("package import class interface object fun val var if else when for while do return " +
            "break continue try catch finally throw is in as null true false this super data sealed enum " +
            "open abstract override private protected public internal companion suspend inline reified " +
            "lateinit by init constructor typealias vararg operator infix const"), listOf("//"), "/*" to "*/",
            tripleQuotes = true, annotations = true)
        put("kotlin", kotlin); put("kt", kotlin); put("kts", kotlin)
        val java = Lang(kw("package import class interface enum extends implements new return if else for while do " +
            "switch case break continue try catch finally throw throws public private protected static final " +
            "abstract void int long short byte char boolean float double true false null this super var record " +
            "synchronized volatile instanceof default"), listOf("//"), "/*" to "*/", annotations = true)
        put("java", java)
        val python = Lang(kw("def class return if elif else for while in not and or is None True False import from as " +
            "try except finally raise with lambda yield pass break continue global nonlocal async await del assert"),
            listOf("#"), null, tripleQuotes = true, annotations = true)
        put("python", python); put("py", python)
        val js = Lang(kw("function return if else for while do switch case break continue var let const new this " +
            "class extends import export from default try catch finally throw typeof instanceof in of null " +
            "undefined true false async await yield interface type enum implements public private readonly"),
            listOf("//"), "/*" to "*/", backtickStrings = true)
        listOf("javascript", "js", "typescript", "ts", "jsx", "tsx").forEach { put(it, js) }
        val c = Lang(kw("$cLike #include #define #ifdef #ifndef #endif #pragma"), listOf("//"), "/*" to "*/")
        put("c", c); put("h", c)
        val cpp = Lang(kw("$cLike class namespace template typename public private protected virtual override " +
            "new delete using auto constexpr noexcept this throw try catch operator std #include #define"),
            listOf("//"), "/*" to "*/")
        listOf("cpp", "c++", "cc", "hpp", "cxx").forEach { put(it, cpp) }
        val rust = Lang(kw("fn let mut const static struct enum impl trait pub use mod crate self Self super match " +
            "if else loop while for in return break continue as ref move where unsafe async await dyn true false Some None Ok Err"),
            listOf("//"), "/*" to "*/")
        put("rust", rust); put("rs", rust)
        val go = Lang(kw("package import func var const type struct interface map chan go defer return if else for " +
            "range switch case default break continue select fallthrough nil true false"), listOf("//"), "/*" to "*/",
            backtickStrings = true)
        put("go", go); put("golang", go)
        val swift = Lang(kw("import func let var class struct enum protocol extension return if else guard for while " +
            "in switch case default break continue nil true false self init deinit public private internal static"),
            listOf("//"), "/*" to "*/", annotations = true)
        put("swift", swift)
        val shell = Lang(kw("if then else elif fi for while do done case esac function in return export local echo exit"),
            listOf("#"), null)
        listOf("bash", "sh", "shell", "zsh", "console").forEach { put(it, shell) }
        val sql = Lang(kw("select from where insert into values update set delete create table drop alter index join " +
            "left right inner outer on group by order having limit as and or not null is in like distinct primary key"),
            listOf("--"), "/*" to "*/", caseInsensitive = true)
        put("sql", sql)
        val json = Lang(kw("true false null"), emptyList(), null)
        put("json", json)
        val yaml = Lang(kw("true false null yes no"), listOf("#"), null)
        put("yaml", yaml); put("yml", yaml)
    }

    private val generic = Lang(kw("if else for while return function def class true false null"), listOf("//", "#"), "/*" to "*/")

    fun supports(language: String): Boolean = languages.containsKey(language.lowercase())

    fun tokenize(code: String, language: String): List<CodeToken> {
        val lang = languages[language.lowercase()] ?: generic
        val out = ArrayList<CodeToken>()
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]

            val line = lang.lineComments.firstOrNull { code.startsWith(it, i) }
            if (line != null) {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                out += CodeToken(i, end, TokenKind.COMMENT); i = end; continue
            }
            val block = lang.blockComment
            if (block != null && code.startsWith(block.first, i)) {
                val close = code.indexOf(block.second, i + block.first.length)
                val end = if (close < 0) n else close + block.second.length
                out += CodeToken(i, end, TokenKind.COMMENT); i = end; continue
            }
            if (lang.tripleQuotes && (code.startsWith("\"\"\"", i) || code.startsWith("'''", i))) {
                val q = code.substring(i, i + 3)
                val close = code.indexOf(q, i + 3)
                val end = if (close < 0) n else close + 3
                out += CodeToken(i, end, TokenKind.STRING); i = end; continue
            }
            if (c == '"' || c == '\'' || (c == '`' && lang.backtickStrings)) {
                var j = i + 1
                while (j < n && code[j] != c) {
                    if (code[j] == '\\') j++
                    else if (code[j] == '\n' && c != '`') break
                    j++
                }
                val end = minOf(n, j + 1)
                out += CodeToken(i, end, TokenKind.STRING); i = end; continue
            }
            if (c.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit() && code[i - 1] != '_')) {
                var j = i
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                out += CodeToken(i, j, TokenKind.NUMBER); i = j; continue
            }
            if (lang.annotations && c == '@' && i + 1 < n && code[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '.')) j++
                out += CodeToken(i, j, TokenKind.ANNOTATION); i = j; continue
            }
            if (c.isLetter() || c == '_' || c == '#') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                val isKw = if (lang.caseInsensitive) word.lowercase() in lang.keywords else word in lang.keywords
                when {
                    isKw -> out += CodeToken(i, j, TokenKind.KEYWORD)
                    word[0].isUpperCase() && word.length > 1 && word.any { it.isLowerCase() } ->
                        out += CodeToken(i, j, TokenKind.TYPE)
                }
                i = j; continue
            }
            i++
        }
        return out
    }
}
