package org.example.parser

import org.example.lexer.TokenType

/**
 * Числовой литерал
 */
class NumberExpression(
    val value: Double
): Expression()

/**
 * Булев литерал — появляется после свёртки константных условий оптимизатором.
 * Интерпретатор, семантический анализатор и оптимизатор обязаны его поддерживать.
 */
class BoolExpression(
    val value: Boolean
): Expression()

/**
 * Строковый литерал
 */
class StringExpression(
    val value: String
): Expression()

/**
 * Обращение к переменной по имени
 */
class VariableExpression(
    val name: String
): Expression()

/**
 * Бинарная операция
 */
class BinaryExpression(
    val left: Expression,
    val operator: TokenType, // Храним тип оператора (PLUS, MINUS, EQEQ, AND и т.д.)
    val right: Expression
): Expression()

/**
 * Унарная операция
 */
class UnaryExpression(
    val operator: TokenType, // MINUS или EXCL (!)
    val right: Expression
): Expression()

/**
 * Выражение присваивания
 */
class AssignExpression(
    val name: String,
    val value: Expression
): Expression()

/**
 * Вызов функции: имя(аргументы)
 */
class CallExpression(
    val calleeName: String,
    val arguments: List<Expression>
): Expression()

/**
 * Литерал массива: [e1, e2, ..., eN]
 */
class ArrayExpression(
    val elements: List<Expression>
): Expression()

/**
 * Обращение по индексу: target[index]
 */
class IndexExpression(
    val target: Expression,
    val index: Expression
): Expression()

/**
 * Присваивание по индексу: target[index] = value
 */
class IndexAssignExpression(
    val target: Expression,
    val index: Expression,
    val value: Expression
): Expression()