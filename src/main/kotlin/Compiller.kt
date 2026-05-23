package org.example

import org.example.interpreter.TreeInterpreter
import org.example.lexer.Lexer
import org.example.optimizer.AstOptimizer
import org.example.parser.Parser
import org.example.parser.Statement
import org.example.semantic.SemanticAnalyzer

object Compiller {

    /** Лексика + парсинг + семантический анализ. Возвращает анализатор с ошибками/предупреждениями. */
    fun compile(code: String): SemanticAnalyzer {
        val lexer      = Lexer(code)
        val tokens     = lexer.tokenize()
        val parser     = Parser(tokens)
        val statements = parser.parse()
        val analyzer   = SemanticAnalyzer()
        analyzer.analyze(statements)
        return analyzer
    }

    /**
     * Полный пайплайн без оптимизации:
     * Лексика → Парсер → Семантика → Интерпретация
     */
    fun interpret(code: String) {
        val statements = parseAndCheck(code) ?: return
        TreeInterpreter().interpret(statements)
    }

    /**
     * Полный пайплайн с оптимизацией:
     * Лексика → Парсер → Семантика → [DCE + Constant Folding] → Интерпретация
     *
     * @param verbose если true — выводит отчёт оптимизаций в stderr
     */
    fun optimizeAndInterpret(code: String, verbose: Boolean = false) {
        val statements = parseAndCheck(code) ?: return

        val optimizer  = AstOptimizer()
        val optimized  = optimizer.optimize(statements)

        if (verbose && optimizer.optimizations.isNotEmpty()) {
            System.out.flush()
            System.err.flush()
            System.err.println("=== Отчёт оптимизатора (${optimizer.optimizations.size} оптимизаций) ===")
            optimizer.optimizations.forEach { System.err.println("  $it") }
            System.err.println("===================================================")
            System.err.flush()
        }

        TreeInterpreter().interpret(optimized)
        System.out.flush()
    }

    // ─── Приватные вспомогательные ───────────────────────────────────────────

    /** Лексика + парсинг + семантическая проверка. Возвращает null при ошибках. */
    private fun parseAndCheck(code: String): List<Statement>? {
        val tokens     = Lexer(code).tokenize()
        val statements = Parser(tokens).parse()
        val analyzer   = SemanticAnalyzer()
        analyzer.analyze(statements)

        if (analyzer.errorsList.isNotEmpty()) {
            System.err.println("Семантические ошибки, выполнение прервано:")
            analyzer.errorsList.forEach { System.err.println("  $it") }
            return null
        }
        analyzer.warningsList.forEach { System.err.println("  [Warning] $it") }
        return statements
    }
}