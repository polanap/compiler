package org.example.interpreter

import org.example.parser.FunctionStatement

/**
 * Среда выполнения — хранит значения переменных и объявления функций
 * в виде цепочки областей видимости (parent scope chain).
 */
class RuntimeEnvironment(
    private val parent: RuntimeEnvironment? = null
) {
    private val values: MutableMap<String, Any?> = mutableMapOf()
    private val functions: MutableMap<String, FunctionStatement> = mutableMapOf()

    /** Объявляет новую переменную в текущей области видимости. */
    fun define(name: String, value: Any?) {
        values[name] = value
    }

    /** Присваивает значение существующей переменной (ищет по цепочке scope). */
    fun assign(name: String, value: Any?) {
        if (values.containsKey(name)) {
            values[name] = value
            return
        }
        if (parent != null) {
            parent.assign(name, value)
            return
        }
        throw RuntimeException("[Runtime Error] Неизвестная переменная '$name'.")
    }

    /** Получает значение переменной (ищет по цепочке scope). */
    fun get(name: String): Any? {
        if (values.containsKey(name)) {
            return values[name]
        }
        if (parent != null) {
            return parent.get(name)
        }
        throw RuntimeException("[Runtime Error] Неизвестная переменная '$name'.")
    }

    /** Объявляет функцию в текущей области видимости. */
    fun defineFunction(name: String, function: FunctionStatement) {
        functions[name] = function
    }

    /** Получает объявление функции (ищет по цепочке scope). */
    fun getFunction(name: String): FunctionStatement {
        if (functions.containsKey(name)) {
            return functions[name]!!
        }
        if (parent != null) {
            return parent.getFunction(name)
        }
        throw RuntimeException("[Runtime Error] Неизвестная функция '$name'.")
    }
}
