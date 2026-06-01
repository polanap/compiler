package org.example.interpreter

import org.example.lexer.TokenType
import org.example.parser.*

/**
 * Интерпретатор AST — обходит дерево разбора и выполняет инструкции.
 * Аналог TreeInterpreter из CompilerLabs.Core.Interpreter (C#).
 */
class TreeInterpreter {

    private var environment = RuntimeEnvironment()

    /** Запускает интерпретацию списка инструкций. */
    fun interpret(statements: List<Statement>) {
        try {
            for (statement in statements) {
                execute(statement)
            }
        } catch (ex: Exception) {
            System.err.println("[CRITICAL RUNTIME ERROR]: ${ex.message}")
        }
    }

    // ─────────────────────────────────────────────
    // Выполнение инструкций
    // ─────────────────────────────────────────────

    private fun execute(stmt: Statement) {
        when (stmt) {
            is PrintStatement -> {
                val value = evaluate(stmt.expression)
                println(formatValue(value))
            }

            is VarStatement -> {
                val initValue = if (stmt.initializer != null) evaluate(stmt.initializer) else null
                environment.define(stmt.name, initValue)
            }

            is ExpressionStatement -> {
                evaluate(stmt.expression)
            }

            is BlockStatement -> {
                val previousEnv = environment
                environment = RuntimeEnvironment(previousEnv)
                try {
                    for (innerStmt in stmt.statements) {
                        execute(innerStmt)
                    }
                } finally {
                    environment = previousEnv
                }
            }

            is IfStatement -> {
                if (isTruthy(evaluate(stmt.condition))) {
                    execute(stmt.thenBranch)
                } else if (stmt.elseBranch != null) {
                    execute(stmt.elseBranch)
                }
            }

            is WhileStatement -> {
                while (isTruthy(evaluate(stmt.condition))) {
                    execute(stmt.body)
                }
            }

            is FunctionStatement -> {
                environment.defineFunction(stmt.name, stmt)
            }

            is ReturnStatement -> {
                val returnValue = if (stmt.value != null) evaluate(stmt.value) else null
                throw ReturnException(returnValue)
            }

            else -> throw RuntimeException("Неизвестная инструкция: ${stmt::class.simpleName}")
        }
    }

    // ─────────────────────────────────────────────
    // Вычисление выражений
    // ─────────────────────────────────────────────

    private fun evaluate(expr: Expression): Any? {
        return when (expr) {
            is NumberExpression -> expr.value
            is StringExpression -> expr.value
            is BoolExpression   -> expr.value

            is VariableExpression -> environment.get(expr.name)

            is AssignExpression -> {
                val value = evaluate(expr.value)
                environment.assign(expr.name, value)
                value
            }

            is BinaryExpression -> evaluateBinary(expr)

            is UnaryExpression -> {
                val right = evaluate(expr.right)
                when (expr.operator) {
                    TokenType.MINUS -> -(right as Double)
                    TokenType.EXCL  -> !isTruthy(right)
                    else            -> right
                }
            }

            is ArrayExpression -> {
                expr.elements.map { evaluate(it) }.toMutableList()
            }

            is IndexExpression -> {
                val target = evaluate(expr.target)
                if (target !is MutableList<*>) {
                    throw RuntimeException("Индексация по не-массиву: ${target?.let { it::class.simpleName } ?: "null"}.")
                }
                val idx = indexToInt(evaluate(expr.index), target.size)
                target[idx]
            }

            is IndexAssignExpression -> {
                val target = evaluate(expr.target)
                if (target !is MutableList<*>) {
                    throw RuntimeException("Присваивание по индексу не-массиву: ${target?.let { it::class.simpleName } ?: "null"}.")
                }
                val idx = indexToInt(evaluate(expr.index), target.size)
                val value = evaluate(expr.value)
                @Suppress("UNCHECKED_CAST")
                (target as MutableList<Any?>)[idx] = value
                value
            }

            is CallExpression -> {
                val functionDecl = environment.getFunction(expr.calleeName)
                val args = expr.arguments.map { evaluate(it) }

                // Создаём новую среду выполнения для вызова функции
                val callEnv = RuntimeEnvironment(environment)
                for (i in functionDecl.parameters.indices) {
                    val paramName = functionDecl.parameters[i]
                    val argValue  = if (i < args.size) args[i] else null
                    callEnv.define(paramName, argValue)
                }

                val previousEnv = environment
                environment = callEnv
                try {
                    for (bodyStmt in functionDecl.body.statements) {
                        execute(bodyStmt)
                    }
                } catch (ret: ReturnException) {
                    return ret.value
                } finally {
                    environment = previousEnv
                }
                null
            }

            else -> throw RuntimeException("Неизвестное выражение: ${expr::class.simpleName}")
        }
    }

    private fun evaluateBinary(b: BinaryExpression): Any? {
        // Ленивые вычисления для || и &&
        if (b.operator == TokenType.OR) {
            val left = evaluate(b.left)
            if (isTruthy(left)) return true
            return isTruthy(evaluate(b.right))
        }
        if (b.operator == TokenType.AND) {
            val left = evaluate(b.left)
            if (!isTruthy(left)) return false
            return isTruthy(evaluate(b.right))
        }

        val left  = evaluate(b.left)
        val right = evaluate(b.right)

        return when (b.operator) {
            TokenType.MINUS -> (left as Double) - (right as Double)
            TokenType.STAR  -> (left as Double) * (right as Double)
            TokenType.SLASH -> {
                if ((right as Double) == 0.0) throw RuntimeException("Деление на ноль!")
                (left as Double) / right
            }
            TokenType.PLUS  -> when {
                left is Double && right is Double -> left + right
                left is String || right is String -> formatValue(left) + formatValue(right)
                else -> throw RuntimeException("Неподдерживаемые типы для '+'.")
            }
            TokenType.GT    -> (left as Double) > (right as Double)
            TokenType.GTEQ  -> (left as Double) >= (right as Double)
            TokenType.LT    -> (left as Double) < (right as Double)
            TokenType.LTEQ  -> (left as Double) <= (right as Double)
            TokenType.EQEQ  -> isEqual(left, right)
            TokenType.NEQ   -> !isEqual(left, right)
            else -> throw RuntimeException("Неизвестный бинарный оператор: ${b.operator}.")
        }
    }

    // ─────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────

    /** Всё, что не null и не false, считается истиной. */
    private fun isTruthy(obj: Any?): Boolean {
        if (obj == null)       return false
        if (obj is Boolean)    return obj
        return true
    }

    private fun isEqual(a: Any?, b: Any?): Boolean {
        if (a == null && b == null) return true
        if (a == null)              return false
        return a == b
    }

    /** Форматирует значение для вывода: целые double выводим без ".0". */
    private fun formatValue(value: Any?): String {
        if (value is Double && value == kotlin.math.floor(value) && !value.isInfinite()) {
            return value.toLong().toString()
        }
        if (value is MutableList<*>) {
            return value.joinToString(prefix = "[", postfix = "]") { formatValue(it) }
        }
        return value?.toString() ?: "null"
    }

    /** Преобразует значение индекса в Int и проверяет границы массива. */
    private fun indexToInt(rawIndex: Any?, size: Int): Int {
        if (rawIndex !is Double) {
            throw RuntimeException("Индекс массива должен быть числом, получено: ${rawIndex?.let { it::class.simpleName } ?: "null"}.")
        }
        if (rawIndex != kotlin.math.floor(rawIndex) || rawIndex.isInfinite()) {
            throw RuntimeException("Индекс массива должен быть целым, получено: $rawIndex.")
        }
        val idx = rawIndex.toInt()
        if (idx < 0 || idx >= size) {
            throw RuntimeException("Выход за границы массива: индекс $idx, размер $size.")
        }
        return idx
    }
}
