package org.example.semantic

import org.example.parser.*

class SemanticAnalyzer {
    private var environment: SemanticEnvironment = SemanticEnvironment()
    private val errors: MutableList<String> = mutableListOf()
    private val warnings: MutableList<String> = mutableListOf()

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
                if (!environment.defineVariable(statement.name)) {
                    errors.add("Variable '${statement.name}' is already defined.")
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

                for (innerStatement in statement.statements) {
                    visitStatement(innerStatement)
                }

                // перед выходом из блока фиксируем предупреждения о неиспользуемых переменных этого scope
                addUnusedWarningsForCurrentScope()
                environment = previousEnvironment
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

                // Параметры регистрируем как инициализированные переменные
                for (param in statement.parameters) {
                    environment.defineVariable(param)
                    environment.initializeVariable(param)
                    environment.useVariable(param) // параметры не считаем неиспользуемыми
                }

                for (bodyStatement in statement.body.statements) {
                    visitStatement(bodyStatement)
                }

                environment = previousEnvironment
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
            else -> {
                errors.add("Unsupported expression type: ${expression::class.simpleName}")
            }
        }
    }

    private fun addUnusedWarningsForCurrentScope() {
        for (name in environment.getLocalUnusedVariables()) {
            warnings.add("Warning: variable '$name' is declared but never used.")
        }
    }

    val warningsList: List<String>
        get() = warnings

    val errorsList: List<String>
        get() = errors
}
