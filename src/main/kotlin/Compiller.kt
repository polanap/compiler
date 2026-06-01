package org.example

import org.example.interpreter.TreeInterpreter
import org.example.ir.IrInterpreter
import org.example.ir.IrModule
import org.example.ir.IrOptimizer
import org.example.ir.IrTranslator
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
        val (statements, _) = parseAndCheck(code) ?: return
        TreeInterpreter().interpret(statements)
    }

    /**
     * Полный пайплайн с оптимизацией:
     * Лексика → Парсер → Семантика → [DCE + Constant Folding] → Интерпретация
     *
     * @param verbose если true — выводит отчёт оптимизаций в stderr
     */
    fun optimizeAndInterpret(code: String, verbose: Boolean = false) {
        val (statements, analyzer) = parseAndCheck(code) ?: return

        val optimizer  = AstOptimizer(analyzer)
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

    // ─── IR-пайплайн ─────────────────────────────────────────────────────────

    /**
     * AST → LLMR (без IR-оптимизации).
     * @param optimizeAst если true — перед трансляцией запускает AstOptimizer
     */
    fun emitIr(code: String, optimizeAst: Boolean = true): IrModule {
        val (statements, analyzer) = parseAndCheck(code) ?: return IrModule()
        var stmts = statements
        if (optimizeAst) stmts = AstOptimizer(analyzer).optimize(stmts)
        return IrTranslator().translate(stmts)
    }

    /**
     * Полный пайплайн через IR:
     * Лексика → Парсер → Семантика → [AST-DCE] → LLMR → [IR-OPT] → IrInterpreter
     *
     * @param verbose выводит в stderr сгенерированный LLMR и лог IR-оптимизаций
     */
    fun interpretViaIr(code: String, verbose: Boolean = false) {
        val (statements, analyzer) = parseAndCheck(code) ?: return

        // Шаг 1: AST-оптимизация (свёртка констант + DCE на уровне AST + удаление неиспользуемых var)
        val astOpt    = AstOptimizer(analyzer)
        val optimized = astOpt.optimize(statements)

        // Шаг 2: Трансляция оптимизированного AST → LLMR
        val rawIr = IrTranslator().translate(optimized)

        // Шаг 3: IR-оптимизация (RJE + CP + DAE)
        val irOpt      = IrOptimizer()
        val finalIr    = irOpt.optimize(rawIr)

        if (verbose) {
            System.out.flush(); System.err.flush()
            System.err.println("══════ LLMR (после оптимизаций) ══════")
            System.err.print(finalIr.pretty())
            if (irOpt.log.isNotEmpty()) {
                System.err.println()
                System.err.println("─── IR-оптимизации (${irOpt.log.size}) ───")
                irOpt.log.forEach { System.err.println("  $it") }
            }
            System.err.println("══════════════════════════════════════")
            System.err.flush()
        }

        // Шаг 4: Исполнение LLMR
        IrInterpreter().execute(finalIr)
        System.out.flush()
    }

    // ─── Приватные вспомогательные ───────────────────────────────────────────

    /**
     * Лексика + парсинг + семантическая проверка.
     * Возвращает пару (statements, analyzer) или null при ошибках.
     * Analyzer передаётся дальше — оптимизатор использует его unusedVarStatements.
     */
    private fun parseAndCheck(code: String): Pair<List<Statement>, SemanticAnalyzer>? {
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
        return Pair(statements, analyzer)
    }
}