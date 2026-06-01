package org.example.optimizer

import org.example.lexer.TokenType
import org.example.parser.*
import org.example.semantic.SemanticAnalyzer
import kotlin.math.floor

/**
 * AST-оптимизатор: Constant Folding + Dead Code Elimination.
 *
 * Реализованные проходы:
 *  [CF] Constant Folding  — вычисляет литеральные выражения на этапе компиляции.
 *       • Числа: 2 + 3 → 5, 4 > 10 → false, "a" + "b" → "ab"
 *       • Унарные: -5 → -5, !false → true
 *       • Алгебраические тождества: x*0→0, x*1→x, x+0→x, false&&x→false, true||x→true
 *
 *  [DCE] Dead Code Elimination — удаляет код, который никогда не выполнится.
 *       • if (true)  { A } else { B }  →  A
 *       • if (false) { A } else { B }  →  B   (или ∅ без else)
 *       • while (false) { ... }        →  ∅
 *       • Код после return в блоке     →  ∅
 *       • ExpressionStatement(константа) — нет эффекта → ∅
 *
 * Метод [optimize] возвращает новый AST (исходный не изменяется).
 * Список [humanReadableOtimizations] содержит человекочитаемый отчёт о применённых оптимизациях.
 */
/**
 * @param analyzer Если передан, использует [SemanticAnalyzer.unusedVarStatements]
 *   для удаления объявлений переменных, которые ни разу не читаются.
 *   Проверка выполняется по ссылке на узел AST — коллизии имён между разными
 *   областями видимости исключены.
 */
class AstOptimizer(private val analyzer: SemanticAnalyzer? = null) {

    private val _optimizations = mutableListOf<String>()

    /** Список всех применённых оптимизаций после последнего вызова [optimize]. */
    val optimizations: List<String> get() = _optimizations


    // ─────────────────────────────────────────────────────────────────────────
    // Публичный API
    // ─────────────────────────────────────────────────────────────────────────

    /** Оптимизирует список инструкций и возвращает новое (оптимизированное) дерево. */
    fun optimize(statements: List<Statement>): List<Statement> {
        _optimizations.clear()
        return optimizeBlock(statements)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Блок: DCE — код после return, удаление null-инструкций
    // ─────────────────────────────────────────────────────────────────────────

    private fun optimizeBlock(stmts: List<Statement>): List<Statement> {
        val result = mutableListOf<Statement>()

        for ((idx, stmt) in stmts.withIndex()) {
            val opt = optimizeStatement(stmt)

            if (opt == null) {
                _optimizations.add("[DCE] Удалена инструкция: ${stmtDesc(stmt)}")
                continue
            }

            result.add(opt)

            // Всё, что идёт после return в том же блоке — недостижимо
            if (opt is ReturnStatement) {
                val deadCount = stmts.size - idx - 1
                if (deadCount > 0) {
                    _optimizations.add("[DCE] Удалено $deadCount инструкц. после 'return' (недостижимый код)")
                }
                break
            }
        }

        return result
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Оптимизация отдельных инструкций
    // ─────────────────────────────────────────────────────────────────────────

    private fun optimizeStatement(stmt: Statement): Statement? = when (stmt) {

        is ExpressionStatement -> {
            val opt = optimizeExpression(stmt.expression)
            // Чистая константа как инструкция не имеет наблюдаемых эффектов → удаляем
            if (isPureConstant(opt)) {
                _optimizations.add("[DCE] Удалено бесполезное выражение без эффектов: ${exprDesc(opt)}")
                null
            } else {
                ExpressionStatement(opt)
            }
        }

        is PrintStatement -> PrintStatement(optimizeExpression(stmt.expression))

        is VarStatement -> {
            val initOpt = stmt.initializer?.let { optimizeExpression(it) }
            if (analyzer != null && stmt in analyzer.unusedVarStatements) {
                if (initOpt == null || isExprSideEffectFree(initOpt)) {
                    // Инициализатор без побочных эффектов — объявление полностью бесполезно
                    _optimizations.add("[DCE] Удалена неиспользуемая переменная '${stmt.name}'")
                    null
                } else {
                    // Инициализатор имеет побочный эффект (вызов функции) — сохраняем объявление
                    _optimizations.add("[DCE] Переменная '${stmt.name}' не используется, " +
                            "но инициализатор имеет побочные эффекты — сохранена")
                    VarStatement(name = stmt.name, initializer = initOpt)
                }
            } else {
                VarStatement(name = stmt.name, initializer = initOpt)
            }
        }

        is BlockStatement -> BlockStatement(optimizeBlock(stmt.statements))

        is IfStatement -> {
            val cond = optimizeExpression(stmt.condition)
            when {
                // if (true) { A } else { B }  →  A
                cond is BoolExpression && cond.value -> {
                    _optimizations.add("[DCE] Свёрнут 'if (true)': else-ветка удалена как мёртвая")
                    optimizeStatement(stmt.thenBranch)
                }
                // if (false) { A } else { B }  →  B
                // if (false) { A }             →  ∅
                cond is BoolExpression && !cond.value -> {
                    if (stmt.elseBranch != null) {
                        _optimizations.add("[DCE] Свёрнут 'if (false)': then-ветка удалена как мёртвая")
                        optimizeStatement(stmt.elseBranch)
                    } else {
                        _optimizations.add("[DCE] Удалён 'if (false)' без else — тело никогда не выполнится")
                        null
                    }
                }
                // Условие не константа — оптимизируем ветки рекурсивно
                else -> IfStatement(
                    condition  = cond,
                    thenBranch = optimizeStatement(stmt.thenBranch) ?: BlockStatement(emptyList()),
                    elseBranch = stmt.elseBranch?.let { optimizeStatement(it) }
                )
            }
        }

        is WhileStatement -> {
            val cond = optimizeExpression(stmt.condition)
            if (cond is BoolExpression && !cond.value) {
                _optimizations.add("[DCE] Удалён 'while (false)' — тело цикла никогда не выполнится")
                null
            } else {
                WhileStatement(
                    condition = cond,
                    body      = optimizeStatement(stmt.body) ?: BlockStatement(emptyList())
                )
            }
        }

        is FunctionStatement -> FunctionStatement(
            name       = stmt.name,
            parameters = stmt.parameters,
            body       = BlockStatement(optimizeBlock(stmt.body.statements))
        )

        is ReturnStatement -> ReturnStatement(stmt.value?.let { optimizeExpression(it) })

        else -> stmt // Неизвестная инструкция — оставляем как есть
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Оптимизация выражений: Constant Folding + алгебраические тождества
    // ─────────────────────────────────────────────────────────────────────────

    fun optimizeExpression(expr: Expression): Expression = when (expr) {
        // Литералы уже оптимальны
        is NumberExpression,
        is StringExpression,
        is BoolExpression,
        is VariableExpression -> expr

        is UnaryExpression -> {
            val right = optimizeExpression(expr.right)
            when {
                expr.operator == TokenType.MINUS && right is NumberExpression -> {
                    val res = -right.value
                    _optimizations.add("[CF] -${exprDesc(right)} → ${numStr(res)}")
                    NumberExpression(res)
                }
                expr.operator == TokenType.EXCL && right is BoolExpression -> {
                    _optimizations.add("[CF] !${right.value} → ${!right.value}")
                    BoolExpression(!right.value)
                }
                else -> UnaryExpression(expr.operator, right)
            }
        }

        is BinaryExpression -> {
            val left  = optimizeExpression(expr.left)
            val right = optimizeExpression(expr.right)
            // Сначала пробуем полную свёртку двух констант, затем алгебраические тождества
            foldBinary(expr.operator, left, right)
                ?: algebraicSimplify(expr.operator, left, right)
                ?: BinaryExpression(left, expr.operator, right)
        }

        is AssignExpression -> AssignExpression(expr.name, optimizeExpression(expr.value))

        is CallExpression -> CallExpression(
            calleeName = expr.calleeName,
            arguments  = expr.arguments.map { optimizeExpression(it) }
        )

        else -> expr
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Constant Folding: оба операнда — константы
    // ─────────────────────────────────────────────────────────────────────────

    private fun foldBinary(op: TokenType, l: Expression, r: Expression): Expression? {
        val result: Expression = when {

            // ── Число ○ Число ──────────────────────────────────────────────
            l is NumberExpression && r is NumberExpression -> {
                val a = l.value; val b = r.value
                when (op) {
                    TokenType.PLUS  -> NumberExpression(a + b)
                    TokenType.MINUS -> NumberExpression(a - b)
                    TokenType.STAR  -> NumberExpression(a * b)
                    TokenType.SLASH -> if (b != 0.0) NumberExpression(a / b) else return null
                    TokenType.LT    -> BoolExpression(a < b)
                    TokenType.LTEQ  -> BoolExpression(a <= b)
                    TokenType.GT    -> BoolExpression(a > b)
                    TokenType.GTEQ  -> BoolExpression(a >= b)
                    TokenType.EQEQ  -> BoolExpression(a == b)
                    TokenType.NEQ   -> BoolExpression(a != b)
                    else            -> return null
                }
            }

            // ── Строка + Строка (конкатенация) ─────────────────────────────
            op == TokenType.PLUS && l is StringExpression && r is StringExpression ->
                StringExpression(l.value + r.value)

            // ── Строка == / != Строка ───────────────────────────────────────
            l is StringExpression && r is StringExpression -> when (op) {
                TokenType.EQEQ -> BoolExpression(l.value == r.value)
                TokenType.NEQ  -> BoolExpression(l.value != r.value)
                else           -> return null
            }

            // ── Bool ○ Bool ─────────────────────────────────────────────────
            l is BoolExpression && r is BoolExpression -> {
                val a = l.value; val b = r.value
                when (op) {
                    TokenType.AND  -> BoolExpression(a && b)
                    TokenType.OR   -> BoolExpression(a || b)
                    TokenType.EQEQ -> BoolExpression(a == b)
                    TokenType.NEQ  -> BoolExpression(a != b)
                    else           -> return null
                }
            }

            else -> return null
        }

        _optimizations.add("[CF] ${exprDesc(l)} ${opStr(op)} ${exprDesc(r)} → ${exprDesc(result)}")
        return result
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Алгебраические тождества (один операнд — константа, второй — выражение)
    // ─────────────────────────────────────────────────────────────────────────

    private fun algebraicSimplify(op: TokenType, l: Expression, r: Expression): Expression? =
        when (op) {

            TokenType.STAR -> when {
                r is NumberExpression && r.value == 0.0 -> { log("expr * 0 → 0");    NumberExpression(0.0) }
                l is NumberExpression && l.value == 0.0 -> { log("0 * expr → 0");    NumberExpression(0.0) }
                r is NumberExpression && r.value == 1.0 -> { log("expr * 1 → expr"); l }
                l is NumberExpression && l.value == 1.0 -> { log("1 * expr → expr"); r }
                else -> null
            }

            TokenType.PLUS -> when {
                r is NumberExpression && r.value == 0.0 -> { log("expr + 0 → expr"); l }
                l is NumberExpression && l.value == 0.0 -> { log("0 + expr → expr"); r }
                else -> null
            }

            TokenType.MINUS -> when {
                r is NumberExpression && r.value == 0.0 -> { log("expr - 0 → expr"); l }
                else -> null
            }

            TokenType.AND -> when {
                // Ленивые вычисления: false && x → false (правую часть даже не вычисляем)
                l is BoolExpression && !l.value -> { log("false && expr → false"); BoolExpression(false) }
                l is BoolExpression &&  l.value -> { log("true && expr → expr");  r }
                r is BoolExpression && !r.value -> { log("expr && false → false"); BoolExpression(false) }
                r is BoolExpression &&  r.value -> { log("expr && true → expr");  l }
                else -> null
            }

            TokenType.OR -> when {
                // Ленивые вычисления: true || x → true
                l is BoolExpression &&  l.value -> { log("true || expr → true");   BoolExpression(true) }
                l is BoolExpression && !l.value -> { log("false || expr → expr");  r }
                r is BoolExpression &&  r.value -> { log("expr || true → true");   BoolExpression(true) }
                r is BoolExpression && !r.value -> { log("expr || false → expr");  l }
                else -> null
            }

            else -> null
        }

    // ─────────────────────────────────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────────────────────────────────

    private fun log(msg: String) { _optimizations.add("[CF] $msg") }

    /** Константа без side-effects: результат выражения как инструкция бессмысленен. */
    private fun isPureConstant(expr: Expression) =
        expr is NumberExpression || expr is StringExpression || expr is BoolExpression

    /**
     * Истинно, если вычисление выражения не производит наблюдаемых побочных эффектов.
     * Вызовы функций ([CallExpression]) и присваивания ([AssignExpression]) — имеют эффекты.
     */
    private fun isExprSideEffectFree(expr: Expression): Boolean = when (expr) {
        is NumberExpression, is StringExpression,
        is BoolExpression,  is VariableExpression -> true
        is BinaryExpression -> isExprSideEffectFree(expr.left) && isExprSideEffectFree(expr.right)
        is UnaryExpression  -> isExprSideEffectFree(expr.right)
        else                -> false   // CallExpression, AssignExpression
    }

    fun exprDesc(expr: Expression): String = when (expr) {
        is NumberExpression   -> numStr(expr.value)
        is StringExpression   -> "\"${expr.value}\""
        is BoolExpression     -> expr.value.toString()
        is VariableExpression -> expr.name
        is BinaryExpression   -> "${exprDesc(expr.left)} ${opStr(expr.operator)} ${exprDesc(expr.right)}"
        is UnaryExpression    -> "${opStr(expr.operator)}${exprDesc(expr.right)}"
        else                  -> "(${expr::class.simpleName})"
    }

    private fun numStr(v: Double) =
        if (v == floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()

    private fun opStr(op: TokenType): String = when (op) {
        TokenType.PLUS  -> "+";  TokenType.MINUS -> "-"
        TokenType.STAR  -> "*";  TokenType.SLASH -> "/"
        TokenType.LT    -> "<";  TokenType.LTEQ  -> "<="
        TokenType.GT    -> ">";  TokenType.GTEQ  -> ">="
        TokenType.EQEQ  -> "=="; TokenType.NEQ   -> "!="
        TokenType.AND   -> "&&"; TokenType.OR    -> "||"
        TokenType.EXCL  -> "!"
        else            -> op.name
    }

    private fun stmtDesc(stmt: Statement): String = when (stmt) {
        is PrintStatement      -> "print ..."
        is VarStatement        -> "var ${stmt.name}"
        is IfStatement         -> "if (...)"
        is WhileStatement      -> "while (...)"
        is ExpressionStatement -> "expr-statement"
        is ReturnStatement     -> "return"
        is BlockStatement      -> "{ ... }"
        is FunctionStatement   -> "fun ${stmt.name}(...)"
        else                   -> stmt::class.simpleName ?: "?"
    }
}
