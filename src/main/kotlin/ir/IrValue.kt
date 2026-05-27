package org.example.ir

import kotlin.math.floor

/**
 * Значение в LLMR — либо литеральная константа, либо виртуальный регистр.
 *
 * Виртуальные регистры бывают двух видов:
 *   %name   — именованный регистр (переменная языка: var x, параметр функции)
 *   %tN     — безымянный временный (результат подвыражения)
 */
sealed class IrValue {
    abstract fun pretty(): String
}

/** Литеральная константа: число, строка, булев, null. */
data class IrConst(val value: Any?) : IrValue() {
    override fun pretty(): String = when (val v = value) {
        is Double  -> if (v == floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        is String  -> "\"$v\""
        is Boolean -> v.toString()
        null       -> "null"
        else       -> v.toString()
    }
}

/** Виртуальный регистр: %name или %tN (для временных). */
data class IrReg(val name: String) : IrValue() {
    override fun pretty(): String = "%$name"
}
