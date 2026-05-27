package org.example.ir

/**
 * Функция в LLMR.
 *
 * @param name   имя функции
 * @param params имена параметров (в том же порядке, что и в объявлении)
 * @param instructions тело функции — плоский список инструкций с метками
 */
class IrFunction(
    val name: String,
    val params: List<String>,
    val instructions: MutableList<IrInstruction> = mutableListOf()
) {
    fun pretty(): String = buildString {
        val paramStr = params.joinToString(", ") { "%$it" }
        appendLine("function $name($paramStr):")
        for (instr in instructions) appendLine(instr.pretty())
        append("end function")
    }
}

/**
 * Модуль LLMR — верхний контейнер, объединяет объявления функций и код уровня entry.
 *
 * Структура модуля:
 * ┌──────────────────────────────────────────────┐
 * │  ; LLMR — Low-Level Machine Representation   │
 * │                                              │
 * │  function foo(%a, %b):        ← объявления  │
 * │    ...                                       │
 * │  end function                                │
 * │                                              │
 * │  entry:                       ← главный код │
 * │    %x := 5                                   │
 * │    ...                                       │
 * └──────────────────────────────────────────────┘
 */
class IrModule {
    /** Объявления функций (fun foo(...) { ... }). */
    val functions: MutableList<IrFunction> = mutableListOf()

    /** Инструкции верхнего уровня (код вне функций). */
    val entry: MutableList<IrInstruction> = mutableListOf()

    /** Возвращает всё тело модуля в читаемом текстовом формате. */
    fun pretty(): String = buildString {
        appendLine("; ────────────────────────────────────────────────")
        appendLine("; LLMR  (Low-Level Machine Representation)")
        appendLine("; ────────────────────────────────────────────────")

        for (fn in functions) {
            appendLine()
            appendLine(fn.pretty())
        }

        if (entry.isNotEmpty()) {
            appendLine()
            appendLine("entry:")
            for (instr in entry) appendLine(instr.pretty())
        }
    }

    /** Суммарное число инструкций во всём модуле (функции + entry). */
    val totalInstructions: Int
        get() = functions.sumOf { it.instructions.size } + entry.size
}
