package com.nexus.agent.ui.studio

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

data class CodeColors(
    val comment: Color,
    val string: Color,
    val keyword: Color,
    val number: Color,
    val type: Color,
    val annotation: Color,
    val function: Color,
    val attribute: Color,
)

val DarkCode = CodeColors(
    Color(0xFF6B7394), Color(0xFF9EE6A8), Color(0xFFC792EA), Color(0xFFF7A072),
    Color(0xFF82D8FF), Color(0xFFFFD166), Color(0xFF8AB4FF), Color(0xFFFF9CAC),
)
val LightCode = CodeColors(
    Color(0xFF7A8099), Color(0xFF1B7F3B), Color(0xFF7B1FA2), Color(0xFFB4460A),
    Color(0xFF00688B), Color(0xFF8A6100), Color(0xFF1E50C8), Color(0xFFB0245A),
)

enum class Lang { KOTLIN, JAVA, XML, SMALI, CPP, PYTHON, JS, JSON, SHELL, CSS, PLAIN }

fun langOf(name: String): Lang {
    val n = name.lowercase()
    return when (n.substringAfterLast('.', "")) {
        "kt", "kts", "gradle", "toml" -> Lang.KOTLIN
        "java", "aidl" -> Lang.JAVA
        "xml", "html", "htm", "svg" -> Lang.XML
        "smali" -> Lang.SMALI
        "c", "h", "cpp", "hpp", "cc" -> Lang.CPP
        "py" -> Lang.PYTHON
        "js", "ts", "mjs", "jsx", "tsx" -> Lang.JS
        "json" -> Lang.JSON
        "sh", "properties", "yml", "yaml", "pro", "txt_sh" -> Lang.SHELL
        "css" -> Lang.CSS
        else -> Lang.PLAIN
    }
}

private val kotlinKeywords = ("as break class continue do else false for fun if in interface is null object package return super this throw " +
    "true try typealias val var when while by catch constructor finally get import init set where abstract annotation companion const " +
    "crossinline data enum external final infix inline inner internal lateinit noinline open operator out override private protected " +
    "public reified sealed suspend tailrec vararg plugins dependencies android implementation").split(' ')
private val javaKeywords = ("abstract assert boolean break byte case catch char class const continue default do double else enum extends " +
    "final finally float for goto if implements import instanceof int interface long native new null package private protected public " +
    "return short static strictfp super switch synchronized this throw throws transient true false try var void volatile while record").split(' ')
private val cppKeywords = ("auto bool break case catch char class const constexpr continue default delete do double else enum explicit " +
    "extern false float for friend goto if inline int long namespace new nullptr operator private protected public return short signed " +
    "sizeof static struct switch template this throw true try typedef typename union unsigned using virtual void volatile while").split(' ')
private val pyKeywords = ("and as assert async await break class continue def del elif else except False finally for from global if import " +
    "in is lambda None nonlocal not or pass raise return True try while with yield self").split(' ')
private val jsKeywords = ("async await break case catch class const continue default delete do else export extends false finally for from " +
    "function if import in instanceof let new null of return static super switch this throw true try typeof undefined var void while yield " +
    "interface type implements").split(' ')

private const val STRINGS = "\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'"

private class Rules(val regex: Regex, val kinds: List<Char>)

private fun cLike(keywords: List<String>) = Rules(
    Regex(
        "(//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))" +
            "|(\"\"\"[\\s\\S]*?(?:\"\"\"|$)|$STRINGS|`[^`]*`)" +
            "|(@[A-Za-z_][\\w.]*|^[ \\t]*#\\s*\\w+)" +
            "|\\b(${keywords.joinToString("|")})\\b" +
            "|\\b(0[xX][0-9a-fA-F_]+L?|\\d[\\d_]*(?:\\.\\d+)?[fFdDL]?)\\b" +
            "|\\b([A-Z][A-Za-z0-9_]*)\\b" +
            "|\\b([a-z_]\\w*)(?=\\s*\\()",
        RegexOption.MULTILINE,
    ),
    listOf('c', 's', 'a', 'k', 'n', 't', 'f'),
)

private val rulesFor: Map<Lang, Rules> by lazy {
    mapOf(
        Lang.KOTLIN to cLike(kotlinKeywords),
        Lang.JAVA to cLike(javaKeywords),
        Lang.CPP to cLike(cppKeywords),
        Lang.JS to cLike(jsKeywords),
        Lang.XML to Rules(
            Regex("(<!--[\\s\\S]*?(?:-->|$))|($STRINGS)|(</?[A-Za-z_?!][\\w.:-]*|/?>|\\?>)|([A-Za-z_][\\w.:-]*)(?==)"),
            listOf('c', 's', 'k', 'r'),
        ),
        Lang.SMALI to Rules(
            Regex(
                "(#[^\\n]*)|(\"(?:\\\\.|[^\"\\\\\\n])*\")|(^[ \\t]*\\.[a-z][a-z-]*)|\\b([vp]\\d+)\\b" +
                    "|(:[A-Za-z_]\\w*)|(L[\\w/$]+;)|(-?0x[0-9a-fA-F]+[LlSsTt]?)|(^[ \\t]*[a-z][a-z0-9/-]*)",
                RegexOption.MULTILINE,
            ),
            listOf('c', 's', 'k', 'r', 'a', 't', 'n', 'f'),
        ),
        Lang.PYTHON to Rules(
            Regex("(#[^\\n]*)|(\"\"\"[\\s\\S]*?(?:\"\"\"|$)|$STRINGS)|(@[\\w.]+)|\\b(${pyKeywords.joinToString("|")})\\b|\\b(\\d+(?:\\.\\d+)?)\\b|\\b([a-z_]\\w*)(?=\\s*\\()"),
            listOf('c', 's', 'a', 'k', 'n', 'f'),
        ),
        Lang.JSON to Rules(
            Regex("(\"(?:\\\\.|[^\"\\\\\\n])*\")(?=\\s*:)|($STRINGS)|\\b(true|false|null)\\b|(-?\\b\\d+(?:\\.\\d+)?\\b)"),
            listOf('r', 's', 'k', 'n'),
        ),
        Lang.SHELL to Rules(
            Regex("(^[ \\t]*#[^\\n]*)|($STRINGS)|^([\\w.\\-]+)(?=\\s*[=:])|\\b(if|then|else|fi|for|do|done|case|esac|while|echo|export)\\b", RegexOption.MULTILINE),
            listOf('c', 's', 'r', 'k'),
        ),
        Lang.CSS to Rules(
            Regex("(/\\*[\\s\\S]*?(?:\\*/|$))|($STRINGS)|([a-z-]+)(?=\\s*:)|(#[0-9a-fA-F]{3,8}\\b|\\b\\d+(?:\\.\\d+)?(?:px|em|rem|%|vh|vw|s)?)"),
            listOf('c', 's', 'r', 'n'),
        ),
    )
}

/** Batas karakter yang diwarnai; di atas ini teks tampil polos agar tetap lancar. */
private const val HIGHLIGHT_LIMIT = 60_000

fun highlight(code: String, lang: Lang, colors: CodeColors): AnnotatedString {
    val rules = rulesFor[lang]
    if (rules == null || code.length > HIGHLIGHT_LIMIT) return AnnotatedString(code)
    val builder = AnnotatedString.Builder(code)
    // Regex Java bisa StackOverflow pada komentar/string raksasa: tampilkan polos daripada crash.
    try {
        for (m in rules.regex.findAll(code)) {
            for (g in rules.kinds.indices) {
                val range = m.groups[g + 1]?.range ?: continue
                val style = when (rules.kinds[g]) {
                    'c' -> SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic)
                    's' -> SpanStyle(color = colors.string)
                    'k' -> SpanStyle(color = colors.keyword)
                    'n' -> SpanStyle(color = colors.number)
                    't' -> SpanStyle(color = colors.type)
                    'a' -> SpanStyle(color = colors.annotation)
                    'r' -> SpanStyle(color = colors.attribute)
                    else -> SpanStyle(color = colors.function)
                }
                builder.addStyle(style, range.first, range.last + 1)
                break
            }
        }
    } catch (e: StackOverflowError) {
        return AnnotatedString(code)
    }
    return builder.toAnnotatedString()
}

class CodeTransformation(private val lang: Lang, private val colors: CodeColors) : VisualTransformation {
    private var lastText: String? = null
    private var lastResult: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val cached = lastResult
        val result = if (cached != null && lastText == text.text) cached else highlight(text.text, lang, colors)
        lastText = text.text
        lastResult = result
        return TransformedText(result, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is CodeTransformation && other.lang == lang && other.colors == colors
    override fun hashCode() = 31 * lang.hashCode() + colors.hashCode()
}
