package org.example.parser

import org.example.lexer.Token
import org.example.lexer.TokenType

class Parser(
    private val tokens: List<Token>
) {
    private var position: Int = 0

    fun parse(): List<Statement> {
        val statements = mutableListOf<Statement>()
        while (!isAtEnd()) {
            statements.add(parseDeclaration())
        }
        return statements
    }

    private fun parseDeclaration(): Statement {
        if (match(TokenType.FUN)) return parseFunctionDeclaration()
        if (match(TokenType.VAR)) return parseVarDeclaration()
        return parseStatement()
    }

    private fun parseStatement(): Statement {
        if (match(TokenType.IF))     return parseIfStatement()
        if (match(TokenType.WHILE))  return parseWhileStatement()
        if (match(TokenType.PRINT))  return parsePrintStatement()
        if (match(TokenType.RETURN)) return parseReturnStatement()
        if (match(TokenType.LBRACE)) return BlockStatement(parseBlock())
        return parseExpressionStatement()
    }

    private fun parseFunctionDeclaration(): Statement {
        val name = consume(TokenType.ID, "Ожидается имя функции.")

        consume(TokenType.LPAREN, "Ожидается '(' после имени функции.")
        val parameters = mutableListOf<String>()
        if (!check(TokenType.RPAREN)) {
            do {
                val param = consume(TokenType.ID, "Ожидается имя параметра.")
                parameters.add(param.value)
            } while (match(TokenType.COMMA))
        }
        consume(TokenType.RPAREN, "Ожидается ')' после параметров функции.")
        consume(TokenType.LBRACE,  "Ожидается '{' перед телом функции.")

        val body = BlockStatement(parseBlock())
        return FunctionStatement(name.value, parameters, body)
    }

    private fun parseReturnStatement(): Statement {
        var value: Expression? = null
        if (!check(TokenType.SEMICOLON)) {
            value = parseExpression()
        }
        consume(TokenType.SEMICOLON, "Ожидается ';' после оператора return.")
        return ReturnStatement(value)
    }

    private fun parseVarDeclaration(): Statement {
        val name = consume(TokenType.ID, "Ожидается имя переменной.")
        var initializer: Expression? = null

        if (match(TokenType.EQ)) {
            initializer = parseExpression()
        }

        consume(TokenType.SEMICOLON, "Ожидается ';' после объявления переменной.")
        return VarStatement(name.value, initializer)
    }

    private fun parseIfStatement(): Statement {
        consume(TokenType.LPAREN, "Ожидается '(' после 'if'.")
        val condition = parseExpression()
        consume(TokenType.RPAREN, "Ожидается ')' после условия 'if'.")

        val thenBranch = parseStatement()
        var elseBranch: Statement? = null

        if (match(TokenType.ELSE)) {
            elseBranch = parseStatement()
        }

        return IfStatement(condition, thenBranch, elseBranch)
    }

    private fun parseWhileStatement(): Statement {
        consume(TokenType.LPAREN, "Ожидается '(' после 'while'.")
        val condition = parseExpression()
        consume(TokenType.RPAREN, "Ожидается ')' после условия 'while'.")

        val body = parseStatement()
        return WhileStatement(condition, body)
    }

    private fun parsePrintStatement(): Statement {
        val value = parseExpression()
        consume(TokenType.SEMICOLON, "Ожидается ';' после значения.")
        return PrintStatement(value)
    }

    private fun parseExpressionStatement(): Statement {
        val expr = parseExpression()
        consume(TokenType.SEMICOLON, "Ожидается ';' после выражения.")
        return ExpressionStatement(expr)
    }

    private fun parseBlock(): List<Statement> {
        val statements = mutableListOf<Statement>()

        while (!check(TokenType.RBRACE) && !isAtEnd()) {
            statements.add(parseDeclaration())
        }

        consume(TokenType.RBRACE, "Ожидается '}' после блока.")
        return statements
    }

    private fun parseExpression(): Expression {
        return parseAssignment()
    }

    // 1. Присваивание (самый низкий приоритет)
    private fun parseAssignment(): Expression {
        // Сначала парсим левую часть так, как будто это обычное логическое выражение
        var expr = parseLogicalOr()

        if (match(TokenType.EQ)) {
            val equals = previous()
            val value = parseAssignment() // Рекурсия для a = b = 5

            if (expr is VariableExpression) {
                return AssignExpression(expr.name, value)
            }
            if (expr is IndexExpression) {
                return IndexAssignExpression(expr.target, expr.index, value)
            }

            throw Exception("[Parser Error] Position ${equals.position}: Недопустимая цель для присваивания.")
        }

        return expr
    }

    // 2. Логическое ИЛИ (||)
    private fun parseLogicalOr(): Expression {
        var expr = parseLogicalAnd()

        while (match(TokenType.OR)) {
            val op = previous().type
            val right = parseLogicalAnd()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 3. Логическое И (&&)
    private fun parseLogicalAnd(): Expression {
        var expr = parseEquality()

        while (match(TokenType.AND)) {
            val op = previous().type
            val right = parseEquality()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 4. Сравнения на равенство (==, !=)
    private fun parseEquality(): Expression {
        var expr = parseComparison()

        while (match(TokenType.EQEQ, TokenType.NEQ)) {
            val op = previous().type
            val right = parseComparison()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 5. Меньше, больше (<, >, <=, >=)
    private fun parseComparison(): Expression {
        var expr = parseTerm()

        while (match(TokenType.LT, TokenType.LTEQ, TokenType.GT, TokenType.GTEQ)) {
            val op = previous().type
            val right = parseTerm()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 6. Сложение и вычитание (+, -)
    private fun parseTerm(): Expression {
        var expr = parseFactor()

        while (match(TokenType.PLUS, TokenType.MINUS)) {
            val op = previous().type
            val right = parseFactor()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 7. Умножение и деление (*, /)
    private fun parseFactor(): Expression {
        var expr = parseUnary()

        while (match(TokenType.STAR, TokenType.SLASH)) {
            val op = previous().type
            val right = parseUnary()
            expr = BinaryExpression(expr, op, right)
        }

        return expr
    }

    // 8. Унарные операции (!, -)
    private fun parseUnary(): Expression {
        if (match(TokenType.EXCL, TokenType.MINUS)) {
            val op = previous().type
            val right = parseUnary()
            return UnaryExpression(op, right)
        }

        return parseCall()
    }

    // 8.5. Вызов функции: имя(аргументы)  и  индексация: expr[index]
    private fun parseCall(): Expression {
        var expr = parsePrimary()

        while (true) {
            if (match(TokenType.LPAREN)) {
                val args = mutableListOf<Expression>()
                if (!check(TokenType.RPAREN)) {
                    do {
                        args.add(parseExpression())
                    } while (match(TokenType.COMMA))
                }
                consume(TokenType.RPAREN, "Ожидается ')' после аргументов.")

                if (expr !is VariableExpression) {
                    throw Exception("[Parser Error] Position ${previous().position}: Ожидается имя функции перед '('.")
                }
                expr = CallExpression(expr.name, args)
            } else if (match(TokenType.LBRACKET)) {
                val index = parseExpression()
                consume(TokenType.RBRACKET, "Ожидается ']' после индекса.")
                expr = IndexExpression(expr, index)
            } else {
                break
            }
        }

        return expr
    }

    // 9. Примитивы (Числа, Строки, Переменные, Скобки) - наивысший приоритет
    private fun parsePrimary(): Expression {
        if (match(TokenType.NUMBER)) {
            val value = previous().value.toDoubleOrNull()
                ?: throw Exception("[Parser Error] Position ${previous().position}: Не удалось распарсить число '${previous().value}'.")
            return NumberExpression(value)
        }

        if (match(TokenType.STRING)) {
            return StringExpression(previous().value)
        }

        if (match(TokenType.ID)) {
            return VariableExpression(previous().value)
        }

        if (match(TokenType.LPAREN)) {
            val expr = parseExpression()
            consume(TokenType.RPAREN, "Ожидается ')' после выражения.")
            return expr
        }

        if (match(TokenType.LBRACKET)) {
            val elements = mutableListOf<Expression>()
            if (!check(TokenType.RBRACKET)) {
                do {
                    elements.add(parseExpression())
                } while (match(TokenType.COMMA))
            }
            consume(TokenType.RBRACKET, "Ожидается ']' после элементов массива.")
            return ArrayExpression(elements)
        }

        throw Exception("[Parser Error] Position ${peek().position}: Ожидается выражение.")
    }

    private fun match(vararg types: TokenType): Boolean {
        for (type in types) {
            if (check(type)) {
                advance()
                return true
            }
        }
        return false
    }

    private fun check(type: TokenType): Boolean {
        if (isAtEnd()) return false
        return peek().type == type
    }

    private fun advance(): Token {
        if (!isAtEnd()) position++
        return previous()
    }

    private fun isAtEnd(): Boolean = peek().type == TokenType.EOF
    private fun peek(): Token = tokens[position]
    private fun previous(): Token = tokens[position - 1]

    private fun consume(type: TokenType, message: String): Token {
        if (check(type)) return advance()
        val token = peek()
        throw Exception("[Parser Error] Position ${token.position}: $message")
    }
}
