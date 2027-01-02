package com.nexus.agent.studio.core

private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()

private val cBlock = "/*" to "*/"

private val kotlinWords = words(
    "abstract actual annotation as break by catch class companion const constructor continue crossinline data do else enum expect external false final finally for fun get if import in infix init inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias val var vararg when where while",
)
private val javaWords = words(
    "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new null package private protected public record return short static strictfp super switch synchronized this throw throws transient true false try var void volatile while yield sealed permits",
)
private val cWords = words(
    "auto bool break case catch char class const constexpr continue default delete do double else enum explicit extern false float for friend goto if inline int long namespace new noexcept nullptr operator private protected public register return short signed sizeof static struct switch template this throw true try typedef typename union unsigned using virtual void volatile while include define ifdef ifndef endif pragma",
)
private val jsWords = words(
    "async await break case catch class const continue debugger default delete do else export extends false finally for from function if import in instanceof let new null of return super switch this throw true try typeof undefined var void while with yield",
)
private val tsWords = jsWords + words("interface type enum implements public private protected readonly abstract as any number string boolean never unknown declare namespace keyof")
private val pyWords = words(
    "False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case self",
)
private val shWords = words("if then else elif fi case esac for select while until do done in function return exit local export set unset echo cd source read shift trap")

enum class Lang(
    val title: String,
    val lineComment: String?,
    val block: Pair<String, String>?,
    val keywords: Set<String>,
    val extensions: Set<String>,
) {
    KOTLIN("Kotlin", "//", cBlock, kotlinWords, setOf("kt", "kts")),
    JAVA("Java", "//", cBlock, javaWords, setOf("java", "aidl")),
    GRADLE("Gradle", "//", cBlock, kotlinWords + javaWords + words("def plugins id implementation api testImplementation android dependencies"), setOf("gradle")),
    XML("XML", null, "<!--" to "-->", emptySet(), setOf("xml", "svg")),
    HTML("HTML", null, "<!--" to "-->", emptySet(), setOf("html", "htm")),
    CPP("C/C++", "//", cBlock, cWords, setOf("c", "h", "cpp", "hpp", "cc", "cxx")),
    PYTHON("Python", "#", null, pyWords, setOf("py", "pyw")),
    JAVASCRIPT("JavaScript", "//", cBlock, jsWords, setOf("js", "mjs", "cjs", "jsx")),
    TYPESCRIPT("TypeScript", "//", cBlock, tsWords, setOf("ts", "tsx")),
    JSON("JSON", null, null, words("true false null"), setOf("json")),
    CSS("CSS", null, cBlock, words("important media keyframes import root"), setOf("css", "scss")),
    SMALI("Smali", "#", null, words("public private protected static final abstract synthetic constructor interface"), setOf("smali")),
    MARKDOWN("Markdown", null, "<!--" to "-->", emptySet(), setOf("md", "markdown")),
    YAML("YAML", "#", null, words("true false null yes no on off"), setOf("yml", "yaml")),
    SHELL("Shell", "#", null, shWords, setOf("sh", "bash")),
    PROPERTIES("Properties/TOML", "#", null, words("true false"), setOf("properties", "toml", "pro", "cfg", "ini", "gitignore", "env")),
    PLAIN("Teks", null, null, emptySet(), emptySet());

    /** Simbol di bilah atas keyboard. */
    val symbolBar: List<String>
        get() = when (this) {
            XML, HTML -> listOf("<", ">", "/", "=", "\"", ":", "@", "?", "-", "_", ".", "{", "}", "#", "!", "'")
            PYTHON -> listOf(":", "(", ")", "=", "\"", "'", "[", "]", "_", ".", ",", "#", "{", "}", "+", "-", "*", "/", "<", ">", "%")
            SHELL -> listOf("$", "\"", "'", "|", "-", "/", "{", "}", "(", ")", "[", "]", "=", ";", ">", "<", "&", "#", "*")
            MARKDOWN -> listOf("#", "*", "_", "`", "-", "[", "]", "(", ")", ">", "!", "|")
            CSS -> listOf("{", "}", ":", ";", "#", ".", "-", "(", ")", "%", "\"", "@", ",")
            else -> listOf("{", "}", "(", ")", ";", "=", "\"", ".", ",", "[", "]", "<", ">", ":", "_", "+", "-", "*", "/", "!", "&", "|", "?", "@", "$", "#", "'")
        }

    /** Snippet: pemicu → isi (format LSP: $1, ${1:nama}, $0). */
    val snippets: List<Pair<String, String>>
        get() = when (this) {
            KOTLIN -> listOf(
                "fun" to "fun \${1:nama}(\$2) {\n    \$0\n}",
                "cls" to "class \${1:Nama} {\n    \$0\n}",
                "dcls" to "data class \${1:Nama}(val \${2:nilai}: \${3:String})",
                "comp" to "@Composable\nfun \${1:Layar}(modifier: Modifier = Modifier) {\n    \$0\n}",
                "fori" to "for (\${1:i} in 0 until \${2:n}) {\n    \$0\n}",
                "when" to "when (\${1:x}) {\n    \$0\n    else -> {}\n}",
                "try" to "try {\n    \$0\n} catch (e: Exception) {\n}",
                "main" to "fun main() {\n    \$0\n}",
                "pln" to "println(\$0)",
            )
            JAVA -> listOf(
                "main" to "public static void main(String[] args) {\n    \$0\n}",
                "sout" to "System.out.println(\$0);",
                "fori" to "for (int \${1:i} = 0; \${1:i} < \${2:n}; \${1:i}++) {\n    \$0\n}",
                "cls" to "public class \${1:Nama} {\n    \$0\n}",
                "try" to "try {\n    \$0\n} catch (Exception e) {\n}",
            )
            CPP -> listOf(
                "main" to "int main() {\n    \$0\n    return 0;\n}",
                "inc" to "#include <\${1:iostream}>",
                "fori" to "for (int \${1:i} = 0; \${1:i} < \${2:n}; \${1:i}++) {\n    \$0\n}",
            )
            PYTHON -> listOf(
                "def" to "def \${1:nama}(\$2):\n    \$0",
                "cls" to "class \${1:Nama}:\n    def __init__(self):\n        \$0",
                "main" to "if __name__ == \"__main__\":\n    \$0",
                "for" to "for \${1:x} in \${2:daftar}:\n    \$0",
            )
            JAVASCRIPT, TYPESCRIPT -> listOf(
                "fn" to "function \${1:nama}(\$2) {\n    \$0\n}",
                "arrow" to "const \${1:nama} = (\$2) => {\n    \$0\n}",
                "log" to "console.log(\$0)",
            )
            XML -> listOf(
                "tv" to "<TextView\n    android:layout_width=\"wrap_content\"\n    android:layout_height=\"wrap_content\"\n    android:text=\"\$1\" />",
                "ll" to "<LinearLayout\n    android:layout_width=\"match_parent\"\n    android:layout_height=\"wrap_content\"\n    android:orientation=\"vertical\">\n    \$0\n</LinearLayout>",
                "btn" to "<Button\n    android:id=\"@+id/\${1:tombol}\"\n    android:layout_width=\"wrap_content\"\n    android:layout_height=\"wrap_content\"\n    android:text=\"\$2\" />",
            )
            HTML -> listOf("html" to "<!doctype html>\n<html lang=\"id\">\n<head>\n    <meta charset=\"utf-8\">\n    <title>\$1</title>\n</head>\n<body>\n    \$0\n</body>\n</html>")
            SHELL -> listOf("bash" to "#!/usr/bin/env bash\nset -euo pipefail\n\$0", "if" to "if [ \$1 ]; then\n    \$0\nfi")
            else -> emptyList()
        }

    companion object {
        fun of(name: String): Lang {
            val lower = name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            return entries.firstOrNull { ext in it.extensions } ?: PLAIN
        }
    }
}
