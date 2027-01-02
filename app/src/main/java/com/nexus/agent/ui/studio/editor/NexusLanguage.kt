package com.nexus.agent.ui.studio.editor

import android.os.Bundle
import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Lexer
import com.nexus.agent.studio.core.Tok
import com.nexus.agent.studio.core.Token
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.AsyncIncrementalAnalyzeManager
import io.github.rosemoe.sora.lang.analysis.IncrementalAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.completion.SimpleSnippetCompletionItem
import io.github.rosemoe.sora.lang.completion.SnippetDescription
import io.github.rosemoe.sora.lang.completion.snippet.parser.CodeSnippetParser
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandleResult
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.Span
import io.github.rosemoe.sora.lang.styling.SpanFactory
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

private fun colorOf(t: Tok): Int = when (t) {
    Tok.KEYWORD -> EditorColorScheme.KEYWORD
    Tok.STRING -> EditorColorScheme.LITERAL
    Tok.NUMBER -> EditorColorScheme.ATTRIBUTE_VALUE
    Tok.COMMENT -> EditorColorScheme.COMMENT
    Tok.TYPE -> EditorColorScheme.IDENTIFIER_NAME
    Tok.FUNCTION -> EditorColorScheme.FUNCTION_NAME
    Tok.ANNOTATION -> EditorColorScheme.ANNOTATION
    Tok.TAG, Tok.HEADING -> EditorColorScheme.HTML_TAG
    Tok.ATTR -> EditorColorScheme.ATTRIBUTE_NAME
    Tok.OPERATOR -> EditorColorScheme.OPERATOR
    Tok.TEXT -> EditorColorScheme.TEXT_NORMAL
}

/** Pewarnaan inkremental: hanya baris yang berubah (dan yang terdampak keadaannya) yang diproses ulang. */
private class NexusAnalyzer(private val lang: Lang) : AsyncIncrementalAnalyzeManager<Int, Token>() {
    override fun getInitialState(): Int = Lexer.NORMAL
    override fun stateEquals(state: Int, another: Int): Boolean = state == another

    override fun tokenizeLine(line: CharSequence, state: Int, lineIndex: Int): IncrementalAnalyzeManager.LineTokenizeResult<Int, Token> {
        val (tokens, next) = Lexer.tokenize(line, state, lang)
        return IncrementalAnalyzeManager.LineTokenizeResult(next, tokens)
    }

    override fun generateSpansForLine(tokens: IncrementalAnalyzeManager.LineTokenizeResult<Int, Token>): List<Span> =
        tokens.tokens!!.map { SpanFactory.obtain(it.start, TextStyle.makeStyle(colorOf(it.type))) }

    /** Garis panduan blok { }. */
    override fun computeBlocks(text: Content, delegate: CodeBlockAnalyzeDelegate): List<CodeBlock> {
        val out = ArrayList<CodeBlock>()
        if (lang == Lang.PLAIN || lang == Lang.MARKDOWN || text.lineCount > 20_000) return out
        val open = ArrayList<Pair<Int, Int>>()
        var line = 0
        while (line < text.lineCount && delegate.isNotCancelled) {
            val s = text.getLine(line)
            var quote = ' '
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (quote != ' ') {
                    if (c == '\\') i++ else if (c == quote) quote = ' '
                } else if (c == '"' || c == '\'') quote = c
                else if (c == '/' && i + 1 < s.length && s[i + 1] == '/') break
                else if (c == '{') open.add(line to i)
                else if (c == '}' && open.isNotEmpty()) {
                    val (l, col) = open.removeAt(open.size - 1)
                    if (l != line) {
                        out.add(CodeBlock().apply {
                            startLine = l
                            startColumn = col
                            endLine = line
                            endColumn = i
                        })
                    }
                }
                i++
            }
            line++
        }
        out.sortWith(CodeBlock.COMPARATOR_END)
        return out
    }
}

private class BraceNewline : NewlineHandler {
    private val pairs = mapOf('{' to '}', '(' to ')', '[' to ']')

    override fun matchesRequirement(text: Content, position: CharPosition, style: Styles?): Boolean {
        val line = text.getLine(position.line)
        val c = position.column
        return c > 0 && c < line.length && pairs[line[c - 1]] == line[c]
    }

    override fun handleNewline(text: Content, position: CharPosition, style: Styles?, tabSize: Int): NewlineHandleResult {
        val line = text.getLine(position.line).toString()
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val inner = indent + " ".repeat(tabSize)
        return NewlineHandleResult("\n$inner\n$indent", indent.length + 1)
    }
}

class NexusLanguage(
    private val lang: Lang,
    private val tabSize: Int,
    /** Nama simbol proyek untuk auto-complete. */
    private val projectSymbols: () -> Collection<String>,
    private val base: Language = EmptyLanguage(),
) : Language by base {
    private val analyzer = NexusAnalyzer(lang)

    private val pairs = SymbolPairMatch().apply {
        putPair('{', SymbolPairMatch.SymbolPair("{", "}"))
        putPair('(', SymbolPairMatch.SymbolPair("(", ")"))
        putPair('[', SymbolPairMatch.SymbolPair("[", "]"))
        putPair('"', SymbolPairMatch.SymbolPair("\"", "\""))
        if (lang !in setOf(Lang.XML, Lang.MARKDOWN, Lang.PLAIN, Lang.SMALI)) putPair('\'', SymbolPairMatch.SymbolPair("'", "'"))
        if (lang == Lang.MARKDOWN) putPair('`', SymbolPairMatch.SymbolPair("`", "`"))
    }

    private val newline = arrayOf<NewlineHandler>(BraceNewline())

    override fun getAnalyzeManager(): AnalyzeManager = analyzer
    override fun getSymbolPairs(): SymbolPairMatch = pairs
    override fun getNewlineHandlers(): Array<NewlineHandler> = newline
    override fun useTab(): Boolean = false

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int {
        val s = content.getLine(line)
        val before = s.substring(0, column.coerceAtMost(s.length)).trimEnd()
        val opens = before.endsWith("{") || before.endsWith("(") || before.endsWith("[") ||
            (before.endsWith(":") && (lang == Lang.PYTHON || lang == Lang.YAML))
        return if (opens) tabSize else 0
    }

    override fun requireAutoComplete(content: ContentReference, position: CharPosition, publisher: CompletionPublisher, extraArguments: Bundle) {
        val line = content.getLine(position.line)
        var start = position.column.coerceAtMost(line.length)
        while (start > 0 && (line[start - 1].isLetterOrDigit() || line[start - 1] == '_')) start--
        val prefix = line.substring(start, position.column.coerceAtMost(line.length))
        if (prefix.isEmpty()) return

        val used = HashSet<String>()
        lang.snippets.filter { it.first.startsWith(prefix, true) }.forEach { (key, body) ->
            runCatching {
                publisher.addItem(
                    SimpleSnippetCompletionItem(key, "snippet", SnippetDescription(prefix.length, CodeSnippetParser.parse(body), true)),
                )
            }
        }
        fun add(word: String, kind: String) {
            if (used.add(word) && word != prefix) publisher.addItem(SimpleCompletionItem(word, kind, prefix.length, word))
        }
        lang.keywords.filter { it.startsWith(prefix, true) }.sorted().take(20).forEach { add(it, "kata kunci") }
        publisher.checkCancelled()
        // Hanya sekitar kursor, agar berkas 10.000+ baris tetap ringan.
        val from = (position.line - 600).coerceAtLeast(0)
        val to = (position.line + 300).coerceAtMost(content.lineCount - 1)
        val near = StringBuilder()
        for (i in from..to) near.append(content.getLine(i)).append('\n')
        CodeOps.identifiers(near, prefix, 40).forEach { add(it, "di berkas") }
        publisher.checkCancelled()
        projectSymbols().asSequence().filter { it.startsWith(prefix, true) }.take(30).forEach { add(it, "di proyek") }
    }

    override fun destroy() = analyzer.destroy()
}
