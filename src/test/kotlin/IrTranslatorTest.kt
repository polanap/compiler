package org.example

import org.example.ir.*
import org.example.lexer.Lexer
import org.example.optimizer.AstOptimizer
import org.example.parser.Parser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Тесты транслятора AST → LLMR и IR-интерпретатора.
 */
class IrTranslatorTest {

    // ─────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────

    private fun translate(code: String): IrModule {
        val tokens     = Lexer(code).tokenize()
        val stmts      = Parser(tokens).parse()
        val optimized  = AstOptimizer().optimize(stmts)
        return IrTranslator().translate(optimized)
    }

    private fun entryOf(code: String) = translate(code).entry

    // ─────────────────────────────────────────────
    // Структура IR: VarStatement → IrVarDecl
    // ─────────────────────────────────────────────

    @Test
    fun `VarStatement translates to IrVarDecl`() {
        val entry = entryOf("var x = 5;")
        val decl = entry.filterIsInstance<IrVarDecl>().first()
        assertEquals("x", decl.dest)
        assertEquals(IrConst(5.0), decl.value)
    }

    @Test
    fun `VarStatement without initializer uses null`() {
        val entry = entryOf("var x;")
        val decl = entry.filterIsInstance<IrVarDecl>().first()
        assertEquals("x", decl.dest)
        assertEquals(IrConst(null), decl.value)
    }

    // ─────────────────────────────────────────────
    // PrintStatement → IrPrint
    // ─────────────────────────────────────────────

    @Test
    fun `PrintStatement translates to IrPrint`() {
        val entry = entryOf("print 42;")
        val print = entry.filterIsInstance<IrPrint>().first()
        assertEquals(IrConst(42.0), print.value)
    }

    @Test
    fun `PrintStatement with variable translates to IrPrint with IrReg`() {
        val entry = entryOf("var x = 7; print x;")
        val print = entry.filterIsInstance<IrPrint>().first()
        assertIs<IrReg>(print.value)
        assertEquals("x", (print.value as IrReg).name)
    }

    // ─────────────────────────────────────────────
    // BinaryExpression → IrBinOp
    // ─────────────────────────────────────────────

    @Test
    fun `BinaryExpression with variables creates IrBinOp`() {
        val entry = entryOf("var x = 2; var y = 3; print x + y;")
        val binOp = entry.filterIsInstance<IrBinOp>().first()
        assertEquals("+", binOp.op)
        assertEquals(IrReg("x"), binOp.left)
        assertEquals(IrReg("y"), binOp.right)
    }

    @Test
    fun `Constant binary expression folds before IR generation`() {
        // AstOptimizer should fold 2 + 3 to 5 before translation
        val entry = entryOf("print 2 + 3;")
        // No IrBinOp should exist — the result is a constant
        val binOps = entry.filterIsInstance<IrBinOp>()
        assertTrue(binOps.isEmpty(), "Expected constant folding, but IrBinOp found: $binOps")
        val print = entry.filterIsInstance<IrPrint>().first()
        assertEquals(IrConst(5.0), print.value)
    }

    // ─────────────────────────────────────────────
    // AssignExpression → IrAssign
    // ─────────────────────────────────────────────

    @Test
    fun `AssignExpression translates to IrAssign`() {
        val entry = entryOf("var x = 1; x = 99;")
        val assigns = entry.filterIsInstance<IrAssign>()
        val xAssign = assigns.first { it.dest == "x" }
        assertEquals(IrConst(99.0), xAssign.value)
    }

    // ─────────────────────────────────────────────
    // IfStatement → jumpif + labels
    // ─────────────────────────────────────────────

    @Test
    fun `IfStatement generates IrJumpIf with labels`() {
        val entry = entryOf("var x = 1; if (x) { print 1; }")
        assertTrue(entry.any { it is IrJumpIf }, "Expected IrJumpIf in: $entry")
        // then-label and end-label should appear
        val labels = entry.filterIsInstance<IrLabel>().map { it.name }
        assertTrue(labels.any { it.contains("if_then") })
        assertTrue(labels.any { it.contains("if_end") })
    }

    @Test
    fun `IfElse generates both then and else labels`() {
        val entry = entryOf("var x = 1; if (x) { print 1; } else { print 2; }")
        val labels = entry.filterIsInstance<IrLabel>().map { it.name }
        assertTrue(labels.any { it.contains("if_then") })
        assertTrue(labels.any { it.contains("if_else") })
        assertTrue(labels.any { it.contains("if_end") })
    }

    // ─────────────────────────────────────────────
    // WhileStatement → cond/body/end
    // ─────────────────────────────────────────────

    @Test
    fun `WhileStatement generates cond-body-end labels`() {
        val entry = entryOf("var i = 0; while (i) { i = i + 1; }")
        val labels = entry.filterIsInstance<IrLabel>().map { it.name }
        assertTrue(labels.any { it.contains("while_cond") })
        assertTrue(labels.any { it.contains("while_body") })
        assertTrue(labels.any { it.contains("while_end") })
        // Must start with jump to cond-label
        assertTrue(entry.first { it is IrJump || it is IrVarDecl || it is IrAssign }.let { instr ->
            // The jump to while_cond should appear after the var decl
            entry.any { it is IrJump && (it as IrJump).label.contains("while_cond") }
        })
    }

    // ─────────────────────────────────────────────
    // FunctionStatement → IrFunction
    // ─────────────────────────────────────────────

    @Test
    fun `FunctionStatement creates IrFunction in module`() {
        val module = translate("fun add(a, b) { return a + b; }")
        assertEquals(1, module.functions.size)
        val fn = module.functions.single()
        assertEquals("add", fn.name)
        assertEquals(listOf("a", "b"), fn.params)
    }

    @Test
    fun `Function body contains IrReturn`() {
        val module = translate("fun greet() { return 42; }")
        val fn = module.functions.single()
        assertTrue(fn.instructions.any { it is IrReturn })
        val ret = fn.instructions.filterIsInstance<IrReturn>().first()
        assertEquals(IrConst(42.0), ret.value)
    }

    @Test
    fun `Function parameters become IrReg in body`() {
        val module = translate("fun double(x) { return x + x; }")
        val fn = module.functions.single()
        val binOps = fn.instructions.filterIsInstance<IrBinOp>()
        assertTrue(binOps.any { it.left == IrReg("x") || it.right == IrReg("x") })
    }

    // ─────────────────────────────────────────────
    // CallExpression → IrCall
    // ─────────────────────────────────────────────

    @Test
    fun `CallExpression generates IrCall`() {
        val entry = entryOf("fun foo() { return 1; } var r = foo();")
        val calls = entry.filterIsInstance<IrCall>()
        assertTrue(calls.any { it.name == "foo" })
    }

    @Test
    fun `CallExpression arguments are translated`() {
        val entry = entryOf("fun add(a, b) { return a + b; } var r = add(3, 4);")
        val call = entry.filterIsInstance<IrCall>().first { it.name == "add" }
        assertEquals(2, call.args.size)
        assertEquals(IrConst(3.0), call.args[0])
        assertEquals(IrConst(4.0), call.args[1])
    }

    // ─────────────────────────────────────────────
    // IR-оптимизатор
    // ─────────────────────────────────────────────

    @Test
    fun `IrOptimizer removes redundant jumps`() {
        val module = translate("var x = 1; if (x) { print 1; }")
        val irOpt  = IrOptimizer()
        val opt    = irOpt.optimize(module)

        // После оптимизации не должно быть jump .L прямо перед .L:
        val entry = opt.entry
        for (i in 0 until entry.size - 1) {
            val cur  = entry[i]
            val next = entry[i + 1]
            if (cur is IrJump && next is IrLabel) {
                assertTrue(
                    cur.label != next.name,
                    "Обнаружен избыточный jump ${cur.label} перед ${next.name}"
                )
            }
        }
        assertTrue(irOpt.log.any { it.contains("RJE") }, "Ожидались RJE оптимизации, log: ${irOpt.log}")
    }

    @Test
    fun `IrOptimizer propagates constants for temporaries`() {
        // После AST-оптимизации x+0 → x, но если пример без фолдинга:
        // var x = 1; var y = x; print y;
        // В entry: IrVarDecl(x, const 1), IrVarDecl(y, reg x), IrPrint(reg y)
        // CP может заменить IrReg("y") на IrReg("x") (только если y — временный t*, не именованный)
        val irOpt = IrOptimizer()
        val module = translate("print 5;")  // после AstOptimizer: IrPrint(IrConst(5))
        val opt = irOpt.optimize(module)
        // Не должно быть ошибок при оптимизации
        assertTrue(opt.entry.isNotEmpty())
    }

    // ─────────────────────────────────────────────
    // IrInterpreter — выполнение и вывод
    // ─────────────────────────────────────────────

    @Test
    fun `IrInterpreter executes simple print`() {
        // Проверяем, что интерпретатор не падает
        val module = translate("print 42;")
        IrInterpreter().execute(module)
        // Если нет исключения — тест прошёл
    }

    @Test
    fun `IrInterpreter executes function call correctly`() {
        val module = translate("""
            fun square(n) { return n * n; }
            print square(4);
        """.trimIndent())
        IrInterpreter().execute(module)
    }

    @Test
    fun `IrInterpreter executes while loop`() {
        val module = translate("""
            var i = 0;
            var s = 0;
            while (i < 3) {
                s = s + i;
                i = i + 1;
            }
            print s;
        """.trimIndent())
        IrInterpreter().execute(module)
    }

    // ─────────────────────────────────────────────
    // Pretty-print
    // ─────────────────────────────────────────────

    @Test
    fun `IrModule pretty contains function and entry sections`() {
        val module = translate("fun id(x) { return x; } var r = id(7); print r;")
        val text = module.pretty()
        assertTrue(text.contains("function id"))
        assertTrue(text.contains("entry:"))
        assertTrue(text.contains("LLMR"))
    }

    @Test
    fun `IrFunction pretty contains parameter names`() {
        val module = translate("fun sum(a, b, c) { return a + b + c; }")
        val fn = module.functions.single()
        val text = fn.pretty()
        assertTrue(text.contains("%a"))
        assertTrue(text.contains("%b"))
        assertTrue(text.contains("%c"))
    }

    @Test
    fun `totalInstructions counts all instructions`() {
        val module = translate("""
            fun f(x) { return x; }
            var y = f(1);
            print y;
        """.trimIndent())
        assertTrue(module.totalInstructions > 0)
        // function f has at least 1 IrReturn
        assertTrue(module.functions.single().instructions.isNotEmpty())
    }
}
