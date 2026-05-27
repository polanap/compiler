package org.example.ir

/**
 * Инструкция LLMR (Low-Level Machine Representation).
 *
 * Набор инструкций трёхадресного кода с явными метками переходов.
 * Каждая инструкция работает с виртуальными регистрами [IrValue].
 */
sealed class IrInstruction {
    abstract fun pretty(): String
}

// ─────────────────────────────────────────────────────────────────────────────
// Операции с данными
// ─────────────────────────────────────────────────────────────────────────────

/**
 * %dest := <value>
 * Объявление новой переменной — всегда создаёт слот в ТЕКУЩЕМ фрейме.
 * Соответствует VarStatement в AST.
 */
data class IrVarDecl(val dest: String, val value: IrValue) : IrInstruction() {
    override fun pretty() = "  %$dest := ${value.pretty()}"
}

/**
 * %dest = <value>
 * Присваивание существующей переменной — ищет слот в текущем или глобальном фрейме.
 * Соответствует AssignExpression в AST.
 */
data class IrAssign(val dest: String, val value: IrValue) : IrInstruction() {
    override fun pretty() = "  %$dest = ${value.pretty()}"
}

/**
 * %dest = <left> <op> <right>
 * Бинарная арифметическая/логическая/сравнительная операция.
 */
data class IrBinOp(
    val dest: String,
    val left: IrValue,
    val op: String,
    val right: IrValue
) : IrInstruction() {
    override fun pretty() = "  %$dest = ${left.pretty()} $op ${right.pretty()}"
}

/**
 * %dest = <op> <operand>
 * Унарная операция: "neg" (отрицание числа) или "not" (логическое НЕ).
 */
data class IrUnOp(
    val dest: String,
    val op: String,
    val operand: IrValue
) : IrInstruction() {
    override fun pretty() = "  %$dest = $op ${operand.pretty()}"
}

// ─────────────────────────────────────────────────────────────────────────────
// Переходы и метки
// ─────────────────────────────────────────────────────────────────────────────

/**
 * .label:
 * Точка перехода — цель для jump и jumpif.
 */
data class IrLabel(val name: String) : IrInstruction() {
    override fun pretty() = "${name}:"
}

/**
 * jump <label>
 * Безусловный переход.
 */
data class IrJump(val label: String) : IrInstruction() {
    override fun pretty() = "  jump $label"
}

/**
 * jumpif <cond> then <trueLabel> else <falseLabel>
 * Условный переход: если cond истинен → trueLabel, иначе → falseLabel.
 */
data class IrJumpIf(
    val cond: IrValue,
    val trueLabel: String,
    val falseLabel: String
) : IrInstruction() {
    override fun pretty() = "  jumpif ${cond.pretty()} then $trueLabel else $falseLabel"
}

// ─────────────────────────────────────────────────────────────────────────────
// Вызовы и возврат
// ─────────────────────────────────────────────────────────────────────────────

/**
 * %dest? = call <name>(<args>)
 * Вызов именованной функции. dest может быть null для вызовов без сохранения результата.
 */
data class IrCall(
    val dest: String?,
    val name: String,
    val args: List<IrValue>
) : IrInstruction() {
    override fun pretty(): String {
        val argStr = args.joinToString(", ") { it.pretty() }
        return if (dest != null) "  %$dest = call $name($argStr)"
               else              "  call $name($argStr)"
    }
}

/**
 * ret <value?>
 * Возврат из функции с необязательным значением.
 */
data class IrReturn(val value: IrValue?) : IrInstruction() {
    override fun pretty() = "  ret ${value?.pretty() ?: "void"}"
}

// ─────────────────────────────────────────────────────────────────────────────
// Встроенные операции
// ─────────────────────────────────────────────────────────────────────────────

/**
 * print <value>
 * Вывод значения в стандартный вывод.
 */
data class IrPrint(val value: IrValue) : IrInstruction() {
    override fun pretty() = "  print ${value.pretty()}"
}
