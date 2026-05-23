package org.example

fun main() {
    println("══════════════════════════════════════════════")
    println(" Demo 1: Constant Folding")
    println("══════════════════════════════════════════════")
    // 2 + 3 сворачивается в 5, "hello" + " world" в "hello world"
    Compiller.optimizeAndInterpret("""
        print 2 + 3;
        print 10 - 4 * 2;
        print "hello" + " " + "world";
        var x = 5;
        print x + 0;
        print x * 1;
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 2: Dead Branch Elimination (if/while)")
    println("══════════════════════════════════════════════")
    // if (false) полностью удаляется, while (false) тоже
    Compiller.optimizeAndInterpret("""
        var x = 42;
        if (1 > 2) {
            print "мёртвая ветка — это не выведется";
        } else {
            print "живая ветка";
        }
        while (3 < 1) {
            print "мёртвый цикл";
        }
        print x;
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 3: Unreachable code after return")
    println("══════════════════════════════════════════════")
    Compiller.optimizeAndInterpret("""
        fun clamp(value) {
            if (value > 100) {
                return 100;
                print "недостижимо";
            }
            if (value < 0) {
                return 0;
                var dead = 999;
            }
            return value;
        }
        print clamp(150);
        print clamp(-5);
        print clamp(42);
    """.trimIndent(), verbose = true)

    println()
    println("══════════════════════════════════════════════")
    println(" Demo 4: Algebraic identities")
    println("══════════════════════════════════════════════")
    Compiller.optimizeAndInterpret("""
        var n = 7;
        print n * 0;
        print n * 1;
        print n + 0;
        print 0 + n;
        print n - 0;
        print 1 == 1;
        print 1 != 2;
    """.trimIndent(), verbose = true)
}