package org.example

import org.example.lexer.Lexer
import org.example.optimizer.AstOptimizer
import org.example.parser.*
import org.example.semantic.SemanticAnalyzer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Unit-тесты для AstOptimizer.
 * Каждый тест проверяет конкретный случай оптимизации на уровне AST.
 */
class OptimizerTest {

    private val optimizer = AstOptimizer()

    // ─────────────────────────────────────────────
    // Вспомогательный метод
    // ─────────────────────────────────────────────

    private fun parse(code: String): List<Statement> {
        val tokens = Lexer(code).tokenize()
        return org.example.parser.Parser(tokens).parse()
    }

    private fun optimize(code: String): List<Statement> =
        optimizer.optimize(parse(code))

    private fun optimizeExpr(code: String): Expression {
        // Оборачиваем в print-statement, чтобы получить выражение
        val stmts = optimize("print $code;")
        return (stmts.single() as PrintStatement).expression
    }

    // ─────────────────────────────────────────────
    // Constant Folding: Числа
    // ─────────────────────────────────────────────

    @Test
    fun `CF - number addition folds to constant`() {
        val expr = optimizeExpr("2 + 3")
        assertIs<NumberExpression>(expr)
        assertEquals(5.0, expr.value)
        assertTrue(optimizer.optimizations.any { it.contains("2 + 3") && it.contains("5") })
    }

    @Test
    fun `CF - number subtraction folds to constant`() {
        val expr = optimizeExpr("10 - 4")
        assertIs<NumberExpression>(expr)
        assertEquals(6.0, expr.value)
    }

    @Test
    fun `CF - number multiplication folds to constant`() {
        val expr = optimizeExpr("3 * 7")
        assertIs<NumberExpression>(expr)
        assertEquals(21.0, expr.value)
    }

    @Test
    fun `CF - number division folds to constant`() {
        val expr = optimizeExpr("10 / 4")
        assertIs<NumberExpression>(expr)
        assertEquals(2.5, expr.value)
    }

    @Test
    fun `CF - division by zero is NOT folded`() {
        // Деление на ноль не сворачиваем — оставляем для runtime
        val expr = optimizeExpr("5 / 0")
        assertIs<BinaryExpression>(expr)
    }

    @Test
    fun `CF - nested arithmetic folds completely`() {
        val expr = optimizeExpr("2 + 3 * 4")
        // 3 * 4 = 12, 2 + 12 = 14
        assertIs<NumberExpression>(expr)
        assertEquals(14.0, expr.value)
    }

    @Test
    fun `CF - comparison folds to bool`() {
        val lt = optimizeExpr("3 < 5")
        assertIs<BoolExpression>(lt)
        assertEquals(true, lt.value)

        val gt = optimizeExpr("3 > 5")
        assertIs<BoolExpression>(gt)
        assertEquals(false, gt.value)
    }

    @Test
    fun `CF - equality folds to bool`() {
        val eq = optimizeExpr("5 == 5")
        assertIs<BoolExpression>(eq)
        assertEquals(true, eq.value)

        val neq = optimizeExpr("5 != 5")
        assertIs<BoolExpression>(neq)
        assertEquals(false, neq.value)
    }

    @Test
    fun `CF - unary minus folds to negative number`() {
        val expr = optimizeExpr("-7")
        assertIs<NumberExpression>(expr)
        assertEquals(-7.0, expr.value)
    }

    @Test
    fun `CF - unary not folds bool literal`() {
        // !false — BoolExpression не является токеном, проверяем через оптимизатор
        val expr = optimizer.optimizeExpression(
            UnaryExpression(org.example.lexer.TokenType.EXCL, BoolExpression(false))
        )
        assertIs<BoolExpression>(expr)
        assertEquals(true, expr.value)
    }

    // ─────────────────────────────────────────────
    // Constant Folding: Строки
    // ─────────────────────────────────────────────

    @Test
    fun `CF - string concatenation folds to single string`() {
        val expr = optimizeExpr(""""hello" + " world"""")
        assertIs<StringExpression>(expr)
        assertEquals("hello world", expr.value)
    }

    @Test
    fun `CF - string equality folds to bool`() {
        val eq = optimizer.optimizeExpression(
            BinaryExpression(StringExpression("a"), org.example.lexer.TokenType.EQEQ, StringExpression("a"))
        )
        assertIs<BoolExpression>(eq)
        assertEquals(true, eq.value)
    }

    // ─────────────────────────────────────────────
    // Constant Folding: Булевы
    // ─────────────────────────────────────────────

    @Test
    fun `CF - true AND false folds to false`() {
        val expr = optimizer.optimizeExpression(
            BinaryExpression(BoolExpression(true), org.example.lexer.TokenType.AND, BoolExpression(false))
        )
        assertIs<BoolExpression>(expr)
        assertEquals(false, expr.value)
    }

    @Test
    fun `CF - false OR true folds to true`() {
        val expr = optimizer.optimizeExpression(
            BinaryExpression(BoolExpression(false), org.example.lexer.TokenType.OR, BoolExpression(true))
        )
        assertIs<BoolExpression>(expr)
        assertEquals(true, expr.value)
    }

    // ─────────────────────────────────────────────
    // Алгебраические тождества
    // ─────────────────────────────────────────────

    @Test
    fun `CF - x times zero simplifies to 0`() {
        val stmts = optimize("var x = 5; print x * 0;")
        val printExpr = (stmts[1] as PrintStatement).expression
        assertIs<NumberExpression>(printExpr)
        assertEquals(0.0, printExpr.value)
        assertTrue(optimizer.optimizations.any { it.contains("* 0") })
    }

    @Test
    fun `CF - x times one simplifies to x`() {
        val stmts = optimize("var x = 5; print x * 1;")
        val printExpr = (stmts[1] as PrintStatement).expression
        assertIs<VariableExpression>(printExpr)
        assertEquals("x", printExpr.name)
        assertTrue(optimizer.optimizations.any { it.contains("* 1") })
    }

    @Test
    fun `CF - x plus zero simplifies to x`() {
        val stmts = optimize("var x = 5; print x + 0;")
        val printExpr = (stmts[1] as PrintStatement).expression
        assertIs<VariableExpression>(printExpr)
    }

    @Test
    fun `CF - false AND expr simplifies to false (lazy)`() {
        val expr = optimizer.optimizeExpression(
            BinaryExpression(BoolExpression(false), org.example.lexer.TokenType.AND,
                VariableExpression("x"))
        )
        assertIs<BoolExpression>(expr)
        assertEquals(false, expr.value)
        assertTrue(optimizer.optimizations.any { it.contains("false &&") })
    }

    @Test
    fun `CF - true OR expr simplifies to true (lazy)`() {
        val expr = optimizer.optimizeExpression(
            BinaryExpression(BoolExpression(true), org.example.lexer.TokenType.OR,
                VariableExpression("x"))
        )
        assertIs<BoolExpression>(expr)
        assertEquals(true, expr.value)
        assertTrue(optimizer.optimizations.any { it.contains("true ||") })
    }

    // ─────────────────────────────────────────────
    // DCE: if с константным условием
    // ─────────────────────────────────────────────

    @Test
    fun `DCE - if(true) keeps only then-branch`() {
        // 1 < 2 → true → else-ветка удаляется; then-ветка — это BlockStatement
        val stmts = optimize("if (1 < 2) { print 1; } else { print 2; }")
        assertEquals(1, stmts.size)
        // Оптимизатор возвращает then-ветку как есть (BlockStatement)
        val thenBlock = stmts.single() as BlockStatement
        val printStmt = thenBlock.statements.single() as PrintStatement
        assertEquals(1.0, (printStmt.expression as NumberExpression).value)
        assertTrue(optimizer.optimizations.any { it.contains("if (true)") })
    }

    @Test
    fun `DCE - if(false) with else keeps only else-branch`() {
        // 5 < 1 → false → then-ветка удаляется; else-ветка — это BlockStatement
        val stmts = optimize("if (5 < 1) { print 1; } else { print 2; }")
        assertEquals(1, stmts.size)
        val elseBlock = stmts.single() as BlockStatement
        val printStmt = elseBlock.statements.single() as PrintStatement
        assertEquals(2.0, (printStmt.expression as NumberExpression).value)
        assertTrue(optimizer.optimizations.any { it.contains("if (false)") })
    }

    @Test
    fun `DCE - if(false) without else is completely removed`() {
        val stmts = optimize("if (5 < 1) { print 42; }")
        assertEquals(0, stmts.size)
        assertTrue(optimizer.optimizations.any { it.contains("if (false)") })
    }

    // ─────────────────────────────────────────────
    // DCE: while с константным условием
    // ─────────────────────────────────────────────

    @Test
    fun `DCE - while(false) is completely removed`() {
        val stmts = optimize("while (1 > 2) { print 999; }")
        assertEquals(0, stmts.size)
        assertTrue(optimizer.optimizations.any { it.contains("while (false)") })
    }

    @Test
    fun `DCE - while(true) is NOT removed`() {
        // Бесконечный цикл нельзя удалять
        val stmts = optimize("var x = 1; while (x) { print x; }")
        assertTrue(stmts.any { it is WhileStatement })
    }

    // ─────────────────────────────────────────────
    // DCE: недостижимый код после return
    // ─────────────────────────────────────────────

    @Test
    fun `DCE - statements after return in function body are removed`() {
        val stmts = optimize("""
            fun foo() {
                return 1;
                print 999;
                var dead = 42;
            }
        """.trimIndent())

        val func = stmts.single() as FunctionStatement
        // В теле функции должен остаться только return
        assertEquals(1, func.body.statements.size)
        assertIs<ReturnStatement>(func.body.statements.single())
        assertTrue(optimizer.optimizations.any { it.contains("2") && it.contains("return") })
    }

    @Test
    fun `DCE - statements after return in block are removed`() {
        val stmts = optimize("""
            fun bar(x) {
                if (x > 0) {
                    return x;
                    print "dead";
                }
                return 0;
            }
        """.trimIndent())

        val func = stmts.single() as FunctionStatement
        val ifStmt = func.body.statements.first() as IfStatement
        val thenBlock = ifStmt.thenBranch as BlockStatement
        // В then-блоке должен остаться только return, print удалён
        assertEquals(1, thenBlock.statements.size)
        assertIs<ReturnStatement>(thenBlock.statements.single())
    }

    // ─────────────────────────────────────────────
    // DCE: бесполезные expression-statement
    // ─────────────────────────────────────────────

    @Test
    fun `DCE - pure constant expression statement is removed`() {
        // "5 + 3;" — нет побочных эффектов, после свёртки станет "8;" → удаляем
        val stmts = optimize("var x = 1; 5 + 3; print x;")
        // Должны остаться только var и print
        assertEquals(2, stmts.size)
        assertIs<VarStatement>(stmts[0])
        assertIs<PrintStatement>(stmts[1])
        assertTrue(optimizer.optimizations.any { it.contains("бесполезное") })
    }

    // ─────────────────────────────────────────────
    // Цепочки оптимизаций
    // ─────────────────────────────────────────────

    @Test
    fun `chain - nested constant expressions fold completely`() {
        // (2 + 3) * (10 - 6) = 5 * 4 = 20
        val expr = optimizeExpr("(2 + 3) * (10 - 6)")
        assertIs<NumberExpression>(expr)
        assertEquals(20.0, expr.value)
    }

    @Test
    fun `chain - comparison chain folds 1 lt 2 eq true`() {
        val expr = optimizer.optimizeExpression(
            BinaryExpression(
                BoolExpression(true), org.example.lexer.TokenType.EQEQ,
                BinaryExpression(NumberExpression(1.0), org.example.lexer.TokenType.LT, NumberExpression(2.0))
            )
        )
        assertIs<BoolExpression>(expr)
        assertEquals(true, expr.value)
    }

    @Test
    fun `chain - DCE inside function preserves valid code`() {
        val stmts = optimize("""
            fun max(a, b) {
                if (1 == 1) {
                    return a;
                } else {
                    return b;
                }
            }
        """.trimIndent())

        val func = stmts.single() as FunctionStatement
        // if (1 == 1) → if (true) → then-ветка как BlockStatement
        val body = func.body.statements
        assertEquals(1, body.size)
        // then-ветка — BlockStatement с единственным return
        val thenBlock = body.single() as BlockStatement
        assertIs<ReturnStatement>(thenBlock.statements.single())
        assertTrue(optimizer.optimizations.any { it.contains("if (true)") })
    }
}
