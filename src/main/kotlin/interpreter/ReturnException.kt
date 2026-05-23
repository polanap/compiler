package org.example.interpreter

/**
 * Исключение, используемое как механизм выхода из функции с возвращаемым значением.
 * Не является ошибкой — это нормальный поток управления.
 */
class ReturnException(val value: Any?) : Exception()
