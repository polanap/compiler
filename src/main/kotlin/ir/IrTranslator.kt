package org.example.ir

import org.example.lexer.TokenType
import org.example.parser.*

/**
 * Транслятор AST → LLMR.
 *
 * ─── Соглашения именования ────────────────────────────────────────────────
 *  %name     — регистр переменной языка (var x, параметр a)
 *  %tN       — временный регистр результата подвыражения (t0, t1, ...)
 *  .prefix_N — метка перехода (.if_then_0, .while_cond_1, ...)
 *
 * ─── Отображение AST → IR ─────────────────────────────────────────────────
 *  VarStatement       →  IrVarDecl  (%dest := value)   — всегда в текущем фрейме
 *  AssignExpression   →  IrAssign   (%dest = value)    — обновляет видимую переменную
 *  NumberExpression   →  IrConst(Double)
 *  StringExpression   →  IrConst(String)
 *  BoolExpression     →  IrConst(Boolean)
 *  VariableExpression →  IrReg(name)
 *  BinaryExpression   →  IrBinOp(%tN, left, op, right)
 *  UnaryExpression    →  IrUnOp(%tN, "neg"/"not", operand)
 *  CallExpression     →  IrCall(%tN, name, args)
 *  ArrayExpression    →  IrArrayNew(%tN, elements)
 *  IndexExpression    →  IrIndexGet(%tN, target, index)
 *  IndexAssignExpr.   →  IrIndexSet(target, index, value)
 *  IfStatement        →  jumpif + labels
 *  WhileStatement     →  jump + jumpif + labels
 *  FunctionStatement  →  IrFunction в module.functions
 *  ReturnStatement    →  IrReturn(value?)
 *  PrintStatement     →  IrPrint(value)
 *  && / ||            →  short-circuit с промежуточными метками
 */
class IrTranslator {

    private var tempCounter  = 0
    private var labelCounter = 0

    private val module = IrModule()

    /** Текущий буфер инструкций (entry или тело функции). */
    private var current: MutableList<IrInstruction> = module.entry

    // ─────────────────────────────────────────────────────────────────────────
    // Публичный API
    // ─────────────────────────────────────────────────────────────────────────

    fun translate(statements: List<Statement>): IrModule {
        for (stmt in statements) translateStatement(stmt)
        return module
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Трансляция инструкций
    // ─────────────────────────────────────────────────────────────────────────

    private fun translateStatement(stmt: Statement) {
        when (stmt) {

            // var x = <expr>  →  %x := <value>
            is VarStatement -> {
                val init = stmt.initializer?.let { translateExpression(it) } ?: IrConst(null)
                emit(IrVarDecl(stmt.name, init))
            }

            // <expr>;  →  вычисляем выражение (побочные эффекты)
            is ExpressionStatement -> translateExpression(stmt.expression)

            // print <expr>  →  print <value>
            is PrintStatement -> {
                val v = translateExpression(stmt.expression)
                emit(IrPrint(v))
            }

            // { stmts }  →  плоский список инструкций (нет отдельного scope в LLMR)
            is BlockStatement -> stmt.statements.forEach { translateStatement(it) }

            // if (cond) { then } else { else }
            //   →  jumpif <cond> then .if_then_N else .if_else_N
            //      .if_then_N: <then>  jump .if_end_N
            //      .if_else_N: <else>  jump .if_end_N
            //      .if_end_N:
            is IfStatement -> {
                val thenLabel = freshLabel("if_then")
                val elseLabel = if (stmt.elseBranch != null) freshLabel("if_else") else null
                val endLabel  = freshLabel("if_end")

                val cond = translateExpression(stmt.condition)
                emit(IrJumpIf(cond, thenLabel, elseLabel ?: endLabel))

                emit(IrLabel(thenLabel))
                translateStatement(stmt.thenBranch)
                emit(IrJump(endLabel))

                if (stmt.elseBranch != null && elseLabel != null) {
                    emit(IrLabel(elseLabel))
                    translateStatement(stmt.elseBranch)
                    emit(IrJump(endLabel))
                }

                emit(IrLabel(endLabel))
            }

            // while (cond) { body }
            //   →  jump .while_cond_N
            //      .while_cond_N: jumpif <cond> then .while_body_N else .while_end_N
            //      .while_body_N: <body>  jump .while_cond_N
            //      .while_end_N:
            is WhileStatement -> {
                val condLabel = freshLabel("while_cond")
                val bodyLabel = freshLabel("while_body")
                val endLabel  = freshLabel("while_end")

                emit(IrJump(condLabel))

                emit(IrLabel(condLabel))
                val cond = translateExpression(stmt.condition)
                emit(IrJumpIf(cond, bodyLabel, endLabel))

                emit(IrLabel(bodyLabel))
                translateStatement(stmt.body)
                emit(IrJump(condLabel))

                emit(IrLabel(endLabel))
            }

            // fun name(a, b) { body }
            //   →  IrFunction "name" добавляется в module.functions
            is FunctionStatement -> {
                val fn = IrFunction(stmt.name, stmt.parameters)
                module.functions.add(fn)

                val saved = current
                current = fn.instructions
                stmt.body.statements.forEach { translateStatement(it) }
                current = saved
            }

            // return <expr?>  →  ret <value?>
            is ReturnStatement -> {
                val v = stmt.value?.let { translateExpression(it) }
                emit(IrReturn(v))
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Трансляция выражений → IrValue
    // ─────────────────────────────────────────────────────────────────────────

    private fun translateExpression(expr: Expression): IrValue = when (expr) {

        // Литералы → константы
        is NumberExpression   -> IrConst(expr.value)
        is StringExpression   -> IrConst(expr.value)
        is BoolExpression     -> IrConst(expr.value)

        // Переменная → регистр с именем
        is VariableExpression -> IrReg(expr.name)

        // x = <expr>  →  %x = <value>  (обновление существующей переменной)
        is AssignExpression -> {
            val v = translateExpression(expr.value)
            emit(IrAssign(expr.name, v))
            IrReg(expr.name)
        }

        // -x  →  %tN = neg %x
        // !x  →  %tN = not %x
        is UnaryExpression -> {
            val operand = translateExpression(expr.right)
            val dest = freshTemp()
            val op = if (expr.operator == TokenType.MINUS) "neg" else "not"
            emit(IrUnOp(dest, op, operand))
            IrReg(dest)
        }

        // Бинарные выражения
        is BinaryExpression -> when (expr.operator) {
            // && и || требуют ленивых вычислений (short-circuit)
            TokenType.AND -> translateShortCircuit(expr, isAnd = true)
            TokenType.OR  -> translateShortCircuit(expr, isAnd = false)
            else -> {
                val l    = translateExpression(expr.left)
                val r    = translateExpression(expr.right)
                val dest = freshTemp()
                emit(IrBinOp(dest, l, opStr(expr.operator), r))
                IrReg(dest)
            }
        }

        // name(a, b)  →  %tN = call name(%a, %b)
        is CallExpression -> {
            val args = expr.arguments.map { translateExpression(it) }
            val dest = freshTemp()
            emit(IrCall(dest, expr.calleeName, args))
            IrReg(dest)
        }

        // [e1, e2, ...]  →  %tN = [<v1>, <v2>, ...]
        is ArrayExpression -> {
            val elems = expr.elements.map { translateExpression(it) }
            val dest = freshTemp()
            emit(IrArrayNew(dest, elems))
            IrReg(dest)
        }

        // target[index]  →  %tN = <target>[<index>]
        is IndexExpression -> {
            val target = translateExpression(expr.target)
            val index  = translateExpression(expr.index)
            val dest   = freshTemp()
            emit(IrIndexGet(dest, target, index))
            IrReg(dest)
        }

        // target[index] = value  →  <target>[<index>] = <value>
        is IndexAssignExpression -> {
            val target = translateExpression(expr.target)
            val index  = translateExpression(expr.index)
            val value  = translateExpression(expr.value)
            emit(IrIndexSet(target, index, value))
            value
        }

        else -> IrConst(null)
    }

    /**
     * Ленивые вычисления для && и ||.
     *
     * Для (a && b):
     *   %dest = a
     *   jumpif %dest then .and_rhs_N else .and_sc_N   ; если false — пропускаем b
     *   .and_rhs_N:  %dest = b  ;  jump .and_end_N
     *   .and_sc_N:   %dest = false  ;  jump .and_end_N
     *   .and_end_N:
     *
     * Для (a || b): зеркально, short-circuit при true.
     */
    private fun translateShortCircuit(expr: BinaryExpression, isAnd: Boolean): IrValue {
        val pfx     = if (isAnd) "and" else "or"
        val rhsLbl  = freshLabel("${pfx}_rhs")
        val scLbl   = freshLabel("${pfx}_sc")
        val endLbl  = freshLabel("${pfx}_end")
        val dest    = freshTemp()

        val left = translateExpression(expr.left)
        emit(IrAssign(dest, left))

        // and: короткое замыкание при left == false → прыгаем на scLbl
        // or:  короткое замыкание при left == true  → прыгаем на scLbl
        if (isAnd) emit(IrJumpIf(IrReg(dest), rhsLbl, scLbl))
        else       emit(IrJumpIf(IrReg(dest), scLbl, rhsLbl))

        emit(IrLabel(rhsLbl))
        val right = translateExpression(expr.right)
        emit(IrAssign(dest, right))
        emit(IrJump(endLbl))

        emit(IrLabel(scLbl))
        emit(IrAssign(dest, IrConst(if (isAnd) false else true)))
        emit(IrJump(endLbl))

        emit(IrLabel(endLbl))
        return IrReg(dest)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────────────────────────────────

    private fun emit(instr: IrInstruction)          { current.add(instr) }
    private fun freshTemp()                          = "t${tempCounter++}"
    private fun freshLabel(prefix: String)          = ".${prefix}_${labelCounter++}"

    private fun opStr(op: TokenType): String = when (op) {
        TokenType.PLUS  -> "+";  TokenType.MINUS -> "-"
        TokenType.STAR  -> "*";  TokenType.SLASH -> "/"
        TokenType.LT    -> "<";  TokenType.LTEQ  -> "<="
        TokenType.GT    -> ">";  TokenType.GTEQ  -> ">="
        TokenType.EQEQ  -> "=="; TokenType.NEQ   -> "!="
        else            -> op.name
    }
}
