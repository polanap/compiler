package org.example.ir

/**
 * Оптимизатор LLMR — три прохода по плоскому списку инструкций.
 *
 * Работает независимо от AstOptimizer — применяется уже после генерации кода.
 *
 * ─── Проходы ──────────────────────────────────────────────────────────────
 *  1. [RJE] Redundant Jump Elimination
 *     jump .L  →  .L:   ⟹  удаляем jump (перепрыгиваем на следующую строку)
 *
 *  2. [CP] Constant Propagation
 *     %tN = <const>   → подставляем <const> на место всех последующих %tN
 *     в пределах одного линейного блока (до ближайшей метки/перехода)
 *
 *  3. [DAE] Dead Assignment Elimination
 *     %tN = ...  где %tN нигде не читается → удаляем присваивание
 *     (только для временных %tN, не для именованных переменных)
 */
class IrOptimizer {

    private val _log = mutableListOf<String>()

    /** Лог применённых оптимизаций. */
    val log: List<String> get() = _log

    fun optimize(module: IrModule): IrModule {
        _log.clear()
        val result = IrModule()

        for (fn in module.functions) {
            val optimized = runPasses(fn.instructions, fn.name)
            result.functions.add(IrFunction(fn.name, fn.params, optimized.toMutableList()))
        }

        result.entry.addAll(runPasses(module.entry, "entry"))
        return result
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Три прохода
    // ─────────────────────────────────────────────────────────────────────────

    private fun runPasses(instrs: List<IrInstruction>, ctx: String): List<IrInstruction> {
        val p1 = eliminateRedundantJumps(instrs, ctx)
        val p2 = propagateConstants(p1, ctx)
        val p3 = eliminateDeadAssignments(p2, ctx)
        return p3
    }

    // ─── Проход 1: Redundant Jump Elimination ────────────────────────────────

    /**
     * Если `jump .L` стоит непосредственно перед `.L:`, убираем jump —
     * управление и так перейдёт на эту метку.
     */
    private fun eliminateRedundantJumps(
        instrs: List<IrInstruction>, ctx: String
    ): List<IrInstruction> {
        val result = mutableListOf<IrInstruction>()
        for (i in instrs.indices) {
            val instr = instrs[i]
            if (instr is IrJump) {
                val next = instrs.getOrNull(i + 1)
                if (next is IrLabel && next.name == instr.label) {
                    _log.add("[RJE/$ctx] Удалён избыточный: jump ${instr.label}")
                    continue
                }
            }
            result.add(instr)
        }
        return result
    }

    // ─── Проход 2: Constant Propagation ─────────────────────────────────────

    /**
     * В линейном блоке (без меток/переходов) отслеживаем присвоения вида
     * `%tN = <const>` и подставляем константу вместо регистра в последующих инструкциях.
     * При достижении метки или перехода сбрасываем карту (конец линейного блока).
     */
    private fun propagateConstants(
        instrs: List<IrInstruction>, ctx: String
    ): List<IrInstruction> {
        val known  = mutableMapOf<String, IrConst>()   // reg → константа
        val result = mutableListOf<IrInstruction>()

        for (instr in instrs) {
            // Конец линейного блока — сбрасываем известные константы
            if (instr is IrLabel || instr is IrJump || instr is IrJumpIf) {
                known.clear()
                result.add(instr)
                continue
            }

            // Подставляем константы в операнды
            val replaced = substituteConsts(instr, known)

            // Если результат — присваивание временного константой, запоминаем
            if (replaced is IrAssign && replaced.dest.startsWith("t")) {
                val v = replaced.value
                if (v is IrConst) {
                    if (known[replaced.dest] != v)
                        _log.add("[CP/$ctx] Распространена константа: %${replaced.dest} ← ${v.pretty()}")
                    known[replaced.dest] = v
                } else {
                    known.remove(replaced.dest)
                }
            }

            result.add(replaced)
        }
        return result
    }

    // ─── Проход 3: Dead Assignment Elimination ───────────────────────────────

    /**
     * Собираем все регистры, которые ЧИТАЮТСЯ в инструкциях.
     * Присваивания временным (%tN), которые никогда не читаются, — мёртвый код.
     * Именованные переменные (%name) не трогаем — они могут иметь наблюдаемые эффекты.
     */
    private fun eliminateDeadAssignments(
        instrs: List<IrInstruction>, ctx: String
    ): List<IrInstruction> {
        val usedRegs = mutableSetOf<String>()
        for (instr in instrs) collectUsed(instr, usedRegs)

        return instrs.filter { instr ->
            when {
                instr is IrAssign && instr.dest.startsWith("t") && instr.dest !in usedRegs
                    && isSideEffectFree(instr.value) -> {
                    _log.add("[DAE/$ctx] Удалено мёртвое присваивание: %${instr.dest} = ${instr.value.pretty()}")
                    false
                }
                instr is IrBinOp && instr.dest.startsWith("t") && instr.dest !in usedRegs -> {
                    _log.add("[DAE/$ctx] Удалена мёртвая операция: %${instr.dest} = ${instr.left.pretty()} ${instr.op} ${instr.right.pretty()}")
                    false
                }
                instr is IrUnOp && instr.dest.startsWith("t") && instr.dest !in usedRegs -> {
                    _log.add("[DAE/$ctx] Удалена мёртвая операция: %${instr.dest} = ${instr.op} ${instr.operand.pretty()}")
                    false
                }
                else -> true
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Вспомогательные методы
    // ─────────────────────────────────────────────────────────────────────────

    /** Заменяет регистры, известные как константы, в операндах инструкции. */
    private fun substituteConsts(
        instr: IrInstruction, known: Map<String, IrConst>
    ): IrInstruction {
        fun rep(v: IrValue): IrValue =
            if (v is IrReg) known[v.name] ?: v else v

        return when (instr) {
            is IrVarDecl -> IrVarDecl(instr.dest, rep(instr.value))
            is IrAssign  -> IrAssign(instr.dest, rep(instr.value))
            is IrBinOp   -> IrBinOp(instr.dest, rep(instr.left), instr.op, rep(instr.right))
            is IrUnOp    -> IrUnOp(instr.dest, instr.op, rep(instr.operand))
            is IrJumpIf  -> IrJumpIf(rep(instr.cond), instr.trueLabel, instr.falseLabel)
            is IrCall    -> IrCall(instr.dest, instr.name, instr.args.map { rep(it) })
            is IrReturn  -> IrReturn(instr.value?.let { rep(it) })
            is IrPrint   -> IrPrint(rep(instr.value))
            is IrArrayNew -> IrArrayNew(instr.dest, instr.elements.map { rep(it) })
            is IrIndexGet -> IrIndexGet(instr.dest, rep(instr.target), rep(instr.index))
            is IrIndexSet -> IrIndexSet(rep(instr.target), rep(instr.index), rep(instr.value))
            else         -> instr
        }
    }

    /** Добавляет имена всех регистров, которые ЧИТАЮТСЯ в инструкции. */
    private fun collectUsed(instr: IrInstruction, into: MutableSet<String>) {
        fun add(v: IrValue) { if (v is IrReg) into.add(v.name) }
        when (instr) {
            is IrVarDecl -> add(instr.value)
            is IrAssign  -> add(instr.value)
            is IrBinOp   -> { add(instr.left); add(instr.right) }
            is IrUnOp    -> add(instr.operand)
            is IrJumpIf  -> add(instr.cond)
            is IrCall    -> instr.args.forEach { add(it) }
            is IrReturn  -> instr.value?.let { add(it) }
            is IrPrint   -> add(instr.value)
            is IrArrayNew -> instr.elements.forEach { add(it) }
            is IrIndexGet -> { add(instr.target); add(instr.index) }
            is IrIndexSet -> { add(instr.target); add(instr.index); add(instr.value) }
            else         -> {}
        }
    }

    /** Истинно, если вычисление значения не даёт побочных эффектов. */
    private fun isSideEffectFree(v: IrValue): Boolean = v is IrConst || v is IrReg
}
