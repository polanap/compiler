package org.example

fun main() {

    /*
     * Поддерживаемый синтаксис:
     *   var x = 5;
     *   print x + 2;
     *   if (условие) { ... } else { ... }
     *   while (условие) { ... }
     *   fun имя(a, b) { return a + b; }
     *   имя(1, 2);
     *   ops: + - * / == != < > <= >= && ||
     */

    val code = """
        fun fibonacci(n) {
            if (n <= 1) {
                return n;
            }
            return fibonacci(n - 1) + fibonacci(n - 2);
        }

        var i = 0;
        while (i <= 7) {
            print fibonacci(i);
            i = i + 1;
        }
    """.trimIndent()

    println("=== Interpreter Demo ===")
    Compiller.interpret(code)
}