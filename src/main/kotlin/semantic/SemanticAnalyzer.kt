package org.example.semantic

import org.example.parser.*

class SemanticAnalyzer {
    private var environment: SemanticEnvironment = SemanticEnvironment()
    private val errors: MutableList<String> = mutableListOf()
    private val warnings: MutableList<String> = mutableListOf()

    /**
     * Стек карт «имя → узел VarStatement» — по одной карте на каждый scope.
     * Глобальный scope инициализируется сразу.
     */
    private val scopeVarNodes: MutableList<MutableMap<String, VarStatement>> =
        mutableListOf(mutableMapOf())

    /** Узлы VarStatement, переменные которых ни разу не были использованы. */
    private val _unusedVarStatements: MutableSet<VarStatement> = mutableSetOf()
    val unusedVarStatements: Set<VarStatement> get() = _unusedVarStatements

    fun analyze(statements: List<Statement>) {
        for (statement in statements) {
            visitStatement(statement)
        }

        // warnings по неиспользуемым переменным в глобальном scope
        addUnusedWarningsForCurrentScope()
    }

    fun visitStatement(statement: Statement) {
        when (statement) {
            is VarStatement -> {
                // Сначала объявляем, чтобы внутри initializer можно было видеть уже объявленные переменные этого scope.
                val defined = environment.defineVariable(statement.name)
                if (!defined) {
                    errors.add("Variable '${statement.name}' is already defined.")
                } else {
                    // Запоминаем узел для последующего DCE (только если объявление успешно)
                    scopeVarNodes.last()[statement.name] = statement
                }

                // Затем анализируем initializer, и только после этого помечаем переменную как инициализированную.
                if (statement.initializer != null) {
                    visitExpression(statement.initializer)
                    if (environment.isVariableDefined(statement.name)) {
                        environment.initializeVariable(statement.name)
                    }
                }
            }
            is PrintStatement -> {
                visitExpression(statement.expression)
            }
            is ExpressionStatement -> {
                visitExpression(statement.expression)
            }
            is BlockStatement -> {
                val previousEnvironment = environment
                environment = SemanticEnvironment(previousEnvironment)
                scopeVarNodes.add(mutableMapOf())

                for (innerStatement in statement.statements) {
                    visitStatement(innerStatement)
                }

                // перед выходом из блока фиксируем предупреждения о неиспользуемых переменных этого scope
                addUnusedWarningsForCurrentScope()
                environment = previousEnvironment
                scopeVarNodes.removeLast()
            }
            is IfStatement -> {
                visitExpression(statement.condition)
                visitStatement(statement.thenBranch)
                if (statement.elseBranch != null) {
                    visitStatement(statement.elseBranch)
                }
            }
            is WhileStatement -> {
                visitExpression(statement.condition)
                visitStatement(statement.body)
            }
            is FunctionStatement -> {
                if (!environment.defineFunction(statement.name)) {
                    errors.add("Function '${statement.name}' is already defined.")
                }
                val previousEnvironment = environment
                environment = SemanticEnvironment(previousEnvironment)
                scopeVarNodes.add(mutableMapOf())

                // Параметры регистрируем как инициализированные переменные
                for (param in statement.parameters) {
                    environment.defineVariable(param)
                    environment.initializeVariable(param)
                    environment.useVariable(param) // параметры не считаем неиспользуемыми
                }

                for (bodyStatement in statement.body.statements) {
                    visitStatement(bodyStatement)
                }

                addUnusedWarningsForCurrentScope()
                environment = previousEnvironment
                scopeVarNodes.removeLast()
            }
            is ReturnStatement -> {
                if (statement.value != null) {
                    visitExpression(statement.value)
                }
            }
            else -> {
                errors.add("Unsupported statement type: ${statement::class.simpleName}")
            }
        }
    }

    fun visitExpression(expression: Expression) {
        when (expression) {
            is NumberExpression,
            is StringExpression,
            is BoolExpression -> {
                // Литералы не требуют проверки
            }
            is VariableExpression -> {
                if (!environment.isVariableDefined(expression.name)) {
                    errors.add("Variable '${expression.name}' is not defined.")
                    return
                }

                if (!environment.isVariableInitialized(expression.name)) {
                    errors.add("Variable '${expression.name}' is used before initialization.")
                    return
                }

                environment.useVariable(expression.name)
            }
            is AssignExpression -> {
                visitExpression(expression.value)
                if (!environment.isVariableDefined(expression.name)) {
                    // Инициализация до объявления
                    errors.add("Variable '${expression.name}' is not defined.")
                    return
                }

                environment.initializeVariable(expression.name)
            }
            is BinaryExpression -> {
                visitExpression(expression.left)
                visitExpression(expression.right)
            }
            is UnaryExpression -> {
                visitExpression(expression.right)
            }
            is CallExpression -> {
                if (!environment.isFunctionDefined(expression.calleeName)) {
                    errors.add("Function '${expression.calleeName}' is not defined.")
                }
                for (arg in expression.arguments) {
                    visitExpression(arg)
                }
            }
            is ArrayExpression -> {
                for (element in expression.elements) {
                    visitExpression(element)
                }
                checkArrayElementsSameType(expression)
            }
            is IndexExpression -> {
                visitExpression(expression.target)
                visitExpression(expression.index)
            }
            is IndexAssignExpression -> {src/main/kotlin/Main.kt
                visitExpression(expression.target)
                visitExpression(expression.index)
                visitExpression(expression.value)
            }
            else -> {
                errors.add("Unsupported expression type: ${expression::class.simpleName}")
            }
        }
    }

    /**
     * Проверка, что все элементы массива имеют один и тот же статически известный тип.
     * Тип определяется только для литералов (число/строка/булево); для переменных и
     * прочих динамических выражений тип считается неизвестным и пропускается.
     */
    private fun checkArrayElementsSameType(array: ArrayExpression) {
        var knownType: String? = null
        for (element in array.elements) {
            val t = staticTypeOf(element) ?: continue
            if (knownType == null) {
                knownType = t
            } else if (knownType != t) {
                errors.add("Array literal contains elements of different types: '$knownType' and '$t'.")
                return
            }
        }
    }

    private fun staticTypeOf(expr: Expression): String? = when (expr) {
        is NumberExpression -> "number"
        is StringExpression -> "string"
        is BoolExpression   -> "bool"
        is ArrayExpression  -> "array"
        else                -> null
    }

    private fun addUnusedWarningsForCurrentScope() {
        val currentNodes = scopeVarNodes.last()
        for (name in environment.getLocalUnusedVariables()) {
            warnings.add("Warning: variable '$name' is declared but never used.")
            // Запоминаем узел по ссылке — оптимизатор использует именно его для DCE
            currentNodes[name]?.let { _unusedVarStatements.add(it) }
        }
    }

    val warningsList: List<String>
        get() = warnings

    val errorsList: List<String>
        get() = errors
}
