package org.example

import org.example.interpreter.TreeInterpreter
import org.example.lexer.Lexer
import org.example.parser.Parser
import org.example.semantic.SemanticAnalyzer

object Compiller {

    /** Лексика + парсинг + семантический анализ. Возвращает анализатор с ошибками/предупреждениями. */
    fun compile(code: String): SemanticAnalyzer {

        val lexer = Lexer(code)
        val tokens = lexer.tokenize()

        val parser = Parser(tokens)
        val statements = parser.parse()

        val analyzer = SemanticAnalyzer()
        analyzer.analyze(statements)
        return analyzer
    }

    /**
     * Полный пайплайн: лексика → парсер → семантический анализ → интерпретация.
     * Если семантический анализ выявил ошибки, интерпретация не запускается.
     */
    fun interpret(code: String) {
        val lexer = Lexer(code)
        val tokens = lexer.tokenize()

        val parser = Parser(tokens)
        val statements = parser.parse()

        val analyzer = SemanticAnalyzer()
        analyzer.analyze(statements)

        if (analyzer.errorsList.isNotEmpty()) {
            System.err.println("Семантические ошибки, интерпретация прервана:")
            analyzer.errorsList.forEach { System.err.println("  $it") }
            return
        }

        if (analyzer.warningsList.isNotEmpty()) {
            analyzer.warningsList.forEach { System.err.println("  [Warning] $it") }
        }

        val interpreter = TreeInterpreter()
        interpreter.interpret(statements)
    }
}