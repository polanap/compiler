package org.example.parser

/**
 * Инструкция-обертка над выражением.
 * Позволяет использовать выражение там, где ожидается инструкция (например: "x = 5;" или "foo();")
 */
class ExpressionStatement(
    val expression: Expression
) : Statement()

/**
 * Вывод в консоль: print x + 2;
 */
class PrintStatement(
    val expression: Expression
) : Statement()

/**
 * Объявление новой переменной: var x = 5;
 */
class VarStatement(
    val name: String,
    val initializer: Expression? = null // Может быть null, если разрешено писать просто "var x;"
) : Statement()

/**
 * Блок кода. Группирует несколько инструкций в одну (всё, что внутри { ... }).
 * Жизненно необходимо для if и while.
 */
class BlockStatement(
    val statements: List<Statement>
) : Statement()

/**
 * Инструкция ветвления: if (условие) { ... } else { ... }
 */
class IfStatement(
    val condition: Expression,
    val thenBranch: Statement, // То, что выполняется, если true
    val elseBranch: Statement? = null // Может быть null, если блока else нет
) : Statement()

/**
 * Цикл: while (условие) { ... }
 */
class WhileStatement(
    val condition: Expression,
    val body: Statement
) : Statement()

/**
 * Объявление функции: fun имя(параметры) { тело }
 */
class FunctionStatement(
    val name: String,
    val parameters: List<String>,
    val body: BlockStatement
) : Statement()

/**
 * Оператор возврата значения: return выражение;
 */
class ReturnStatement(
    val value: Expression? = null
) : Statement()
