package org.example.ir

import kotlin.math.floor

/**
 * Исполнитель LLMR — выполняет инструкции модуля в памяти.
 *
 * ─── Модель памяти ────────────────────────────────────────────────────────
 *
 *  Глобальный фрейм (globalFrame):
 *    Регистры верхнего уровня: переменные, объявленные в блоке entry.
 *
 *  Локальный фрейм (callFrame):
 *    Создаётся при вызове функции. Содержит параметры + локальные переменные.
 *    При поиске регистра: localFrame → globalFrame (цепочка видимости).
 *
 * ─── Алгоритм исполнения ─────────────────────────────────────────────────
 *
 *  Программный счётчик PC перебирает инструкции.
 *  jump/jumpif меняют PC через карту меток (индекс позиции IrLabel).
 *  IrReturn прерывает цикл и возвращает значение вызывающему.
 *
 * ─── Различие IrVarDecl vs IrAssign ──────────────────────────────────────
 *
 *  IrVarDecl  (:=)  → всегда создаёт новый слот в ТЕКУЩЕМ фрейме (var x = ...)
 *  IrAssign   (=)   → ищет существующий слот: local → global (x = x + 1)
 */
class IrInterpreter {

    private val globalFrame = mutableMapOf<String, Any?>()
    private val functions   = mutableMapOf<String, IrFunction>()

    // ─────────────────────────────────────────────────────────────────────────
    // Публичный API
    // ─────────────────────────────────────────────────────────────────────────

    fun execute(module: IrModule) {
        // Все функции регистрируем до запуска entry (порядок объявления не важен)
        for (fn in module.functions) functions[fn.name] = fn

        try {
            runBlock(module.entry, globalFrame)
        } catch (ex: Exception) {
            System.err.println("[IR RUNTIME ERROR]: ${ex.message}")
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Основной цикл исполнения
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Исполняет список инструкций с заданным фреймом.
     * Возвращает значение из [IrReturn] или null если конец блока.
     */
    private fun runBlock(
        instrs: List<IrInstruction>,
        frame: MutableMap<String, Any?>
    ): Any? {
        // Строим индекс меток: name → позиция в списке
        val labelIndex: Map<String, Int> = buildLabelIndex(instrs)

        var pc = 0
        while (pc < instrs.size) {
            when (val instr = instrs[pc]) {

                // %dest := value  →  всегда в текущем фрейме
                is IrVarDecl -> {
                    frame[instr.dest] = resolve(instr.value, frame)
                    pc++
                }

                // %dest = value  →  ищем где переменная уже существует
                is IrAssign -> {
                    val v = resolve(instr.value, frame)
                    writeReg(instr.dest, v, frame)
                    pc++
                }

                // %dest = left op right
                is IrBinOp -> {
                    val l = resolve(instr.left, frame)
                    val r = resolve(instr.right, frame)
                    frame[instr.dest] = evalBinOp(instr.op, l, r)
                    pc++
                }

                // %dest = op operand
                is IrUnOp -> {
                    val v = resolve(instr.operand, frame)
                    frame[instr.dest] = evalUnOp(instr.op, v)
                    pc++
                }

                // %dest = [v1, v2, ...]
                is IrArrayNew -> {
                    frame[instr.dest] = instr.elements.map { resolve(it, frame) }.toMutableList()
                    pc++
                }

                // %dest = target[index]
                is IrIndexGet -> {
                    val target = resolve(instr.target, frame)
                    val list   = asList(target)
                    val idx    = indexToInt(resolve(instr.index, frame), list.size)
                    frame[instr.dest] = list[idx]
                    pc++
                }

                // target[index] = value
                is IrIndexSet -> {
                    val target = resolve(instr.target, frame)
                    val list   = asList(target)
                    val idx    = indexToInt(resolve(instr.index, frame), list.size)
                    @Suppress("UNCHECKED_CAST")
                    (list as MutableList<Any?>)[idx] = resolve(instr.value, frame)
                    pc++
                }

                // .label:  →  nop (просто точка для jump)
                is IrLabel -> pc++

                // jump .label  →  безусловный переход
                is IrJump -> {
                    pc = labelIndex[instr.label]
                        ?: error("Неизвестная метка: ${instr.label}")
                }

                // jumpif cond then .L1 else .L2
                is IrJumpIf -> {
                    val cond  = resolve(instr.cond, frame)
                    val label = if (isTruthy(cond)) instr.trueLabel else instr.falseLabel
                    pc = labelIndex[label] ?: error("Неизвестная метка: $label")
                }

                // %dest? = call name(args)
                is IrCall -> {
                    val fn = functions[instr.name]
                        ?: error("Неизвестная функция: '${instr.name}'")

                    // Новый фрейм: параметры → значения аргументов
                    val callFrame = mutableMapOf<String, Any?>()
                    for ((param, arg) in fn.params.zip(instr.args)) {
                        callFrame[param] = resolve(arg, frame)
                    }

                    val returnVal = runBlock(fn.instructions, callFrame)
                    if (instr.dest != null) frame[instr.dest] = returnVal
                    pc++
                }

                // ret value?  →  возвращаем из функции
                is IrReturn -> return instr.value?.let { resolve(it, frame) }

                // print value
                is IrPrint -> {
                    println(fmt(resolve(instr.value, frame)))
                    pc++
                }
            }
        }
        return null
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Разрешает IrValue в конкретное значение.
     * Для IrReg ищет: localFrame → globalFrame.
     */
    private fun resolve(v: IrValue, frame: Map<String, Any?>): Any? = when (v) {
        is IrConst -> v.value
        is IrReg   -> when {
            frame.containsKey(v.name)       -> frame[v.name]
            globalFrame.containsKey(v.name) -> globalFrame[v.name]
            else -> error("Неизвестный регистр: %${v.name}")
        }
    }

    /**
     * Записывает значение в правильный фрейм:
     *  • Если регистр уже есть в локальном — обновляем локальный (local shadow).
     *  • Иначе если регистр есть в глобальном — обновляем глобальный (global var).
     *  • Иначе — создаём в текущем фрейме.
     */
    private fun writeReg(name: String, value: Any?, localFrame: MutableMap<String, Any?>) {
        when {
            localFrame.containsKey(name)                                       -> localFrame[name] = value
            localFrame !== globalFrame && globalFrame.containsKey(name)        -> globalFrame[name] = value
            else                                                               -> localFrame[name] = value
        }
    }

    private fun evalBinOp(op: String, l: Any?, r: Any?): Any? = when (op) {
        "+"  -> if (l is Double && r is Double) l + r else fmt(l) + fmt(r)
        "-"  -> (l as Double) - (r as Double)
        "*"  -> (l as Double) * (r as Double)
        "/"  -> {
            if ((r as Double) == 0.0) error("Деление на ноль!")
            (l as Double) / r
        }
        "<"  -> (l as Double) < (r as Double)
        "<=" -> (l as Double) <= (r as Double)
        ">"  -> (l as Double) > (r as Double)
        ">=" -> (l as Double) >= (r as Double)
        "==" -> l == r
        "!=" -> l != r
        else -> error("Неизвестная бинарная операция: $op")
    }

    private fun evalUnOp(op: String, v: Any?): Any? = when (op) {
        "neg" -> -(v as Double)
        "not" -> !isTruthy(v)
        else  -> error("Неизвестная унарная операция: $op")
    }

    private fun isTruthy(v: Any?): Boolean {
        if (v == null)    return false
        if (v is Boolean) return v
        return true
    }

    /** Строит карту {имя метки → индекс инструкции}. */
    private fun buildLabelIndex(instrs: List<IrInstruction>): Map<String, Int> =
        instrs.mapIndexedNotNull { i, instr ->
            if (instr is IrLabel) instr.name to i else null
        }.toMap()

    /** Форматирует значение для вывода (Double без лишнего .0, массивы как [a, b]). */
    private fun fmt(v: Any?): String {
        if (v is Double && v == floor(v) && !v.isInfinite()) return v.toLong().toString()
        if (v is List<*>) return v.joinToString(prefix = "[", postfix = "]") { fmt(it) }
        return v?.toString() ?: "null"
    }

    /** Приводит значение к изменяемому списку или бросает понятную ошибку. */
    private fun asList(v: Any?): MutableList<*> {
        if (v !is MutableList<*>) {
            error("Индексация по не-массиву: ${v?.let { it::class.simpleName } ?: "null"}.")
        }
        return v
    }

    /** Преобразует значение индекса в Int и проверяет границы массива. */
    private fun indexToInt(rawIndex: Any?, size: Int): Int {
        if (rawIndex !is Double) {
            error("Индекс массива должен быть числом, получено: ${rawIndex?.let { it::class.simpleName } ?: "null"}.")
        }
        if (rawIndex != floor(rawIndex) || rawIndex.isInfinite()) {
            error("Индекс массива должен быть целым, получено: $rawIndex.")
        }
        val idx = rawIndex.toInt()
        if (idx < 0 || idx >= size) {
            error("Выход за границы массива: индекс $idx, размер $size.")
        }
        return idx
    }
}
