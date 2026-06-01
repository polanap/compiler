package org.example

fun main() {
    println("══════════════════════════════════════════════")
    println(" Demo 1: LLMR — базовые инструкции")
    println("══════════════════════════════════════════════")
    Compiller.interpretViaIr("""
        var x = 10;
        var y = 3;
        print x + y;
        print x * y - 1;
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 2: LLMR — if/else → jumpif")
    println("══════════════════════════════════════════════")
    Compiller.interpretViaIr("""
        var score = 75;
        if (score >= 90) {
            print "отлично";
        } else {
            if (score >= 60) {
                print "зачёт";
            } else {
                print "незачёт";
            }
        }
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 3: LLMR — while → cond/body/end")
    println("══════════════════════════════════════════════")
    Compiller.interpretViaIr("""
        var i = 1;
        var sum = 0;
        while (i <= 5) {
            sum = sum + i;
            i = i + 1;
        }
        print sum;
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 4: LLMR — функция + рекурсия")
    println("══════════════════════════════════════════════")
    Compiller.interpretViaIr("""
        fun factorial(n) {
            if (n <= 1) { return 1; }
            return n * factorial(n - 1);
        }
        print factorial(5);
        print factorial(7);
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 5: LLMR — массивы (литерал, индекс, мутация)")
    println("══════════════════════════════════════════════")
    Compiller.interpretViaIr("""
        var a = [10, 20, 30];
        print a;
        print a[0] + a[2];
        a[1] = 99;
        print a;
        var i = 0;
        var sum = 0;
        while (i < 3) {
            sum = sum + a[i];
            i = i + 1;
        }
        print sum;
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 6: LLMR — только IR без запуска")
    println("══════════════════════════════════════════════")
    val ir = Compiller.emitIr("""
        fun add(a, b) { return a + b; }
        var result = add(3, 4);
        print result;
    """.trimIndent())
    println(ir.pretty())
    println("Всего инструкций: ${ir.totalInstructions}")
}