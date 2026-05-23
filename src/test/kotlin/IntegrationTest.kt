package org.example

import org.example.semantic.SemanticAnalyzer
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.extension.TestWatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IntegrationTest {
    private var lastCode: String = ""
    private var lastAnalyzer: SemanticAnalyzer? = null

    @JvmField
    @RegisterExtension
    val watcher: TestWatcher = object : TestWatcher {
        override fun testSuccessful(context: ExtensionContext) {
            printReport(context, true, null)
        }

        override fun testFailed(context: ExtensionContext, cause: Throwable) {
            printReport(context, false, cause)
        }
    }

    @BeforeEach
    fun resetReportState() {
        lastCode = ""
        lastAnalyzer = null
    }

    private fun compileTracked(code: String): SemanticAnalyzer {
        lastCode = code
        val analyzer = Compiller.compile(code)
        lastAnalyzer = analyzer
        return analyzer
    }

    private fun printReport(context: ExtensionContext, passed: Boolean, cause: Throwable?) {
        val errors = lastAnalyzer?.errorsList ?: emptyList()
        val warnings = lastAnalyzer?.warningsList ?: emptyList()
        val status = if (passed) "PASSED" else "FAILED"

        println("=== Test report: ${context.displayName} ===")
        println("code: $lastCode")
        println("errors: $errors")
        println("warnings: $warnings")
        println("status: $status")
        if (cause != null) {
            println("failure: ${cause.message}")
        }
        println("======================================")
    }

    @Test
    fun `test simple variable declaration and print - no errors`() {
        val code = "var x = 123; print x;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test undefined variable - should report error`() {
        val code = "print x;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test duplicate variable declaration - should report error`() {
        val code = "var x = 5; var x = 10;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("already defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test variable assignment to undefined variable - should report error`() {
        val code = "x = 5;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test if statement with correct variables - no errors`() {
        val code = "var x = 5; if (x) { print x; }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test if statement with undefined variable in condition - should report error`() {
        val code = "if (x) { print 5; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test if-else statement - no errors`() {
        val code = "var x = 5; if (x) { print x; } else { print 10; }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test while statement - no errors`() {
        val code = "var x = 0; while (x) { print x; }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test block statement with local variable - no errors`() {
        val code = "var x = 5; { var y = 10; print y; } print x;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test block statement with shadowing variable - no errors`() {
        val code = "var x = 5; { var x = 10; print x; } print x;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test variable used outside block scope - should report error`() {
        val code = "{ var x = 5; } print x;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test complex expression with binary operations - no errors`() {
        val code = "var x = 5; var y = 10; print x + y * 2;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test variable declaration without initializer and usage - should report initialization error`() {
        val code = "var x; print x;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("used before initialization"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test multiple errors - undefined variable and duplicate declaration`() {
        val code = "var x = 5; var x = 10; print y;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(2, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList.any { it.contains("already defined") && it.contains("x") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
    }

    @Test
    fun `test nested blocks with variables - no errors`() {
        val code = "var x = 1; { var y = 2; { var z = 3; print z; } print y; } print x;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    @Test
    fun `test assignment expression - no errors`() {
        val code = "var x = 5; x = 10; print x;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
    }

    // ========== Дополнительные тесты на ошибки семантического анализатора ==========

    @Test
    fun `test undefined variable in binary expression - should report error`() {
        val code = "var x = 5; print x + y;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in complex binary expression - should report error`() {
        val code = "var x = 5; print x + y * z;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 1)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("z") })
    }

    @Test
    fun `test undefined variable in unary expression - should report error`() {
        val code = "print -x;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test undefined variable in while condition - should report error`() {
        val code = "while (x) { print 5; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test undefined variable in if else branch - should report error`() {
        val code = "var x = 5; if (x) { print x; } else { print y; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in if then branch - should report error`() {
        val code = "var x = 5; if (x) { print y; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in while body - should report error`() {
        val code = "var x = 5; while (x) { print y; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in nested block - should report error`() {
        val code = "var x = 5; { { print y; } }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test duplicate variable declaration in same scope - should report error`() {
        val code = "var x = 5; var x = 10; var x = 15;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(2, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList.all { it.contains("already defined") && it.contains("x") })
    }

    @Test
    fun `test duplicate variable declaration in block - should report error`() {
        val code = "{ var x = 5; var x = 10; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("already defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test assignment to undefined variable in expression - should report error`() {
        val code = "x = y + 5;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 1)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("x") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
    }

    @Test
    fun `test assignment to undefined variable in if branch - should report error`() {
        val code = "var x = 5; if (x) { y = 10; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test assignment to undefined variable in while body - should report error`() {
        val code = "var x = 5; while (x) { y = 10; }"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in var initializer - should report error`() {
        val code = "var x = y;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test undefined variable in complex var initializer - should report error`() {
        val code = "var x = y + z * 2;"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 1)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("z") })
    }

    @Test
    fun `test multiple undefined variables in different statements - should report all errors`() {
        val code = "print a; print b; print c;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(3, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("a") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("b") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("c") })
    }

    @Test
    fun `test undefined variable in nested if statement - should report error`() {
        val code = "var x = 5; if (x) { if (y) { print z; } }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 1)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("z") })
    }

    @Test
    fun `test undefined variable in nested while statement - should report error`() {
        val code = "var x = 5; while (x) { while (y) { print z; } }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 1)
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("z") })
    }

    @Test
    fun `test variable used before declaration in same scope - should report error`() {
        val code = "print x; var x = 5;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test assignment with undefined variable in right side - should report error`() {
        val code = "var x = 5; x = y;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("y"))
    }

    @Test
    fun `test multiple errors in complex code - should report all errors`() {
        val code = "var x = 5; var x = 10; print y; z = 5; if (a) { print b; }"
        
        val analyzer = compileTracked(code)
        
        assertTrue(analyzer.errorsList.size >= 4)
        assertTrue(analyzer.errorsList.any { it.contains("already defined") && it.contains("x") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("y") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("z") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("a") })
        assertTrue(analyzer.errorsList.any { it.contains("not defined") && it.contains("b") })
    }

    @Test
    fun `test undefined variable in print statement with binary expression - should report error`() {
        val code = "var x = 5; print x + undefinedVar;"
        
        val analyzer = compileTracked(code)
        
        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("undefinedVar"))
    }

    @Test
    fun `test unused variable should produce warning`() {
        val code = "var x = 10;"

        val analyzer = compileTracked(code)

        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
        assertEquals(1, analyzer.warningsList.size)
        assertTrue(analyzer.warningsList[0].contains("never used"))
        assertTrue(analyzer.warningsList[0].contains("x"))
    }

    @Test
    fun `test only truly unused variable should be warned`() {
        val code = "var x = 10; var y = 20; print x;"

        val analyzer = compileTracked(code)

        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
        assertEquals(1, analyzer.warningsList.size)
        assertTrue(analyzer.warningsList[0].contains("y"))
    }

    @Test
    fun `test unused local variable in block should produce warning`() {
        val code = "var x = 1; { var y = 2; } print x;"

        val analyzer = compileTracked(code)

        assertTrue(analyzer.errorsList.isEmpty(), "Expected no errors, but got: ${analyzer.errorsList}")
        assertEquals(1, analyzer.warningsList.size)
        assertTrue(analyzer.warningsList[0].contains("y"))
    }

    @Test
    fun `test undeclared variable assignment should produce error`() {
        val code = "x = 42;"

        val analyzer = compileTracked(code)

        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }

    @Test
    fun `test undeclared variable in initializer should produce error`() {
        val code = "var y = x;"

        val analyzer = compileTracked(code)

        assertEquals(1, analyzer.errorsList.size)
        assertTrue(analyzer.errorsList[0].contains("not defined"))
        assertTrue(analyzer.errorsList[0].contains("x"))
    }
}
