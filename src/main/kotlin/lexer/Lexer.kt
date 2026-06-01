package org.example.lexer

class Lexer(input: String) {
    private val input: String = input
    private val length: Int = input.length
    private var position: Int = 0
    private val tokens: MutableList<Token> = mutableListOf()

    fun tokenize(): MutableList<Token> {
        while (position < length) {
            val current = peek()

            when {
                current.isWhitespace() -> next()
                current.isDigit() -> tokenizeNumber()
                current.isLetter() || current == '_' -> tokenizeWord()
                current == '"' -> tokenizeString()
                else -> tokenizeOperator()
            }
        }

        addToken(TokenType.EOF, "", position)
        return tokens
    }

    fun tokenizeNumber() {
        val start = position

        while (peek().isDigit()) {
            next()
        }

        val numberStr = input.substring(start, position)

        addToken(TokenType.NUMBER, numberStr, start)
    }

    fun tokenizeWord() {
        val start = position

        while (peek().isLetterOrDigit() || peek() == '_') {
            next()
        }

        val word = input.substring(start, position)

        when (word) {
            "var"    -> addToken(TokenType.VAR,    word, start)
            "fun"    -> addToken(TokenType.FUN,    word, start)
            "return" -> addToken(TokenType.RETURN, word, start)
            "print"  -> addToken(TokenType.PRINT,  word, start)
            "if"     -> addToken(TokenType.IF,     word, start)
            "else"   -> addToken(TokenType.ELSE,   word, start)
            "while"  -> addToken(TokenType.WHILE,  word, start)
            else     -> addToken(TokenType.ID,     word, start)
        }
    }

    fun tokenizeString() {
        next() // пропускаем открывающую кавычку
        val start = position
        val sb = StringBuilder()

        while (position < length && peek() != '"') {
            if (peek() == '\\') {
                next() // пропускаем обратный слэш
                when (peek()) {
                    'n'  -> { sb.append('\n'); next() }
                    't'  -> { sb.append('\t'); next() }
                    '"'  -> { sb.append('"');  next() }
                    '\\' -> { sb.append('\\'); next() }
                    else -> { sb.append('\\'); sb.append(next()) }
                }
            } else {
                sb.append(next())
            }
        }

        if (position >= length) throw Exception("Незакрытая строка, начиная с позиции $start")
        next() // пропускаем закрывающую кавычку
        addToken(TokenType.STRING, sb.toString(), start)
    }

    fun tokenizeOperator() {
        val current = peek()
        val start = position
        next() // потребляем текущий символ

        when (current) {
            '+' -> addToken(TokenType.PLUS,      "+",  start)
            '-' -> addToken(TokenType.MINUS,     "-",  start)
            '*' -> addToken(TokenType.STAR,      "*",  start)
            '/' -> addToken(TokenType.SLASH,     "/",  start)
            ';' -> addToken(TokenType.SEMICOLON, ";",  start)
            ',' -> addToken(TokenType.COMMA,     ",",  start)
            '(' -> addToken(TokenType.LPAREN,    "(",  start)
            ')' -> addToken(TokenType.RPAREN,    ")",  start)
            '{' -> addToken(TokenType.LBRACE,    "{",  start)
            '}' -> addToken(TokenType.RBRACE,    "}",  start)
            '[' -> addToken(TokenType.LBRACKET,  "[",  start)
            ']' -> addToken(TokenType.RBRACKET,  "]",  start)
            '=' -> if (peek() == '=') { next(); addToken(TokenType.EQEQ, "==", start) }
                   else addToken(TokenType.EQ, "=", start)
            '!' -> if (peek() == '=') { next(); addToken(TokenType.NEQ,  "!=", start) }
                   else addToken(TokenType.EXCL, "!", start)
            '<' -> if (peek() == '=') { next(); addToken(TokenType.LTEQ, "<=", start) }
                   else addToken(TokenType.LT, "<", start)
            '>' -> if (peek() == '=') { next(); addToken(TokenType.GTEQ, ">=", start) }
                   else addToken(TokenType.GT, ">", start)
            '&' -> if (peek() == '&') { next(); addToken(TokenType.AND, "&&", start) }
                   else throw Exception("Неожиданный символ '&' на позиции $start")
            '|' -> if (peek() == '|') { next(); addToken(TokenType.OR,  "||", start) }
                   else throw Exception("Неожиданный символ '|' на позиции $start")
            else -> throw Exception("Неожиданный символ '$current' на позиции $start")
        }
    }

    /*
     Выполняет просмотр текущего символа без его потребления (не двигает позицию)
     */
    fun peek(): Char {
        if (position >= length)
            return '\u0000' // Конец файла

        return input[position]
    }

    /*
    Выполняет потребление текущего символа и двигает позицию на следующий символ
     */
    fun next(): Char {
        if (position >= length)
            return '\u0000' // Конец файла

        val ch = input[position]
        position++
        return ch
    }

    fun addToken(type: TokenType, value: String, start: Int) {
        tokens.add(Token(type, value, start))
    }
}