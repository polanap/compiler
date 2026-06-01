package org.example

import org.example.ir.IrArrayNew
import org.example.ir.IrIndexGet
import org.example.ir.IrIndexSet
import org.example.ir.IrInterpreter
import org.example.ir.IrModule
import org.example.ir.IrOptimizer
import org.example.ir.IrTranslator
import org.example.lexer.Lexer
import org.example.optimizer.AstOptimizer
import org.example.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Тесты поддержки массивов: литералы [..], индексация a[i], присваивание a[i] = v.
 * Покрывают оба пути исполнения (древовидный интерпретатор и LLMR) и семантику.
 */
class ArrayTest {

    // ─────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────

    private fun captureStdout(block: () -> Unit): String {
        val out = ByteArrayOutputStream()
        val old = System.out
        System.setOut(PrintStream(out))
        try {
            block()
        } finally {
            System.setOut(old)
        }
        return out.toString().trim().replace("\r\n", "\n")
    }

    private fun translate(code: String): IrModule {
        val tokens    = Lexer(code).tokenize()
        val stmts     = Parser(tokens).parse()
        val optimized = AstOptimizer().optimize(stmts)
        return IrTranslator().translate(optimized)
    }

    // ─────────────────────────────────────────────
    // Древовидный интерпретатор
    // ─────────────────────────────────────────────

    @Test
    fun `tree interpreter handles literal, index and assignment`() {
        val output = captureStdout {
            Compiller.interpret("""
                var a = [1, 2, 3];
                print a;
                print a[0] + a[2];
                a[1] = 42;
                print a;
                print a[1];
            """.trimIndent())
        }
        assertEquals("[1, 2, 3]\n4\n[1, 42, 3]\n42", output)
    }

    @Test
    fun `tree interpreter sums array in while loop`() {
        val output = captureStdout {
            Compiller.interpret("""
                var a = [10, 20, 30];
                var i = 0;
                var sum = 0;
                while (i < 3) {
                    sum = sum + a[i];
                    i = i + 1;
                }
                print sum;
            """.trimIndent())
        }
        assertEquals("60", output)
    }

    // ─────────────────────────────────────────────
    // Трансляция AST → LLMR
    // ─────────────────────────────────────────────

    @Test
    fun `array literal translates to IrArrayNew`() {
        val entry = translate("var a = [1, 2, 3];").entry
        val arr = entry.filterIsInstance<IrArrayNew>().first()
        assertEquals(3, arr.elements.size)
    }

    @Test
    fun `index read translates to IrIndexGet`() {
        val entry = translate("var a = [1, 2]; print a[0];").entry
        assertTrue(entry.any { it is IrIndexGet })
    }

    @Test
    fun `index assignment translates to IrIndexSet`() {
        val entry = translate("var a = [1, 2]; a[0] = 9;").entry
        assertTrue(entry.any { it is IrIndexSet })
    }

    // ─────────────────────────────────────────────
    // Исполнение LLMR (тот же путь, что и Main)
    // ─────────────────────────────────────────────

    @Test
    fun `IR interpreter produces same result as tree interpreter`() {
        val output = captureStdout {
            Compiller.interpretViaIr("""
                var a = [10, 20, 30];
                print a;
                print a[0] + a[2];
                a[1] = 99;
                print a;
                var i = 0;
                var sum = 0;
                while (i < 3) {
                    sum = sum + a[i];
                    i = i + 1;
                }
                print sum;
            """.trimIndent())
        }
        assertEquals("[10, 20, 30]\n40\n[10, 99, 30]\n139", output)
    }

    @Test
    fun `IR optimizer preserves temps feeding an array literal`() {
        // Элементы массива вычисляются во временные регистры; DAE не должен их удалить.
        val module    = translate("var a = [1 + 1, 2 * 3]; print a;")
        val optimized = IrOptimizer().optimize(module)
        val output = captureStdout { IrInterpreter().execute(optimized) }
        assertEquals("[2, 6]", output)
    }

    // ─────────────────────────────────────────────
    // Семантика
    // ─────────────────────────────────────────────

    @Test
    fun `array with mixed literal types is a semantic error`() {
        val analyzer = Compiller.compile("var a = [1, \"two\"];")
        assertTrue(analyzer.errorsList.any { it.contains("different types") })
    }

    @Test
    fun `homogeneous array literal has no semantic errors`() {
        val analyzer = Compiller.compile("var a = [1, 2, 3];")
        assertTrue(analyzer.errorsList.isEmpty())
    }
}
