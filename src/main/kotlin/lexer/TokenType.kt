package org.example.lexer

enum class TokenType {
    NUMBER,
    ID,
    STRING,
    VAR,
    FUN,
    RETURN,

    PRINT,
    IF, ELSE,
    WHILE,

    //Operators
    PLUS, MINUS, STAR, SLASH,
    EQ, EQEQ, EXCL, NEQ,
    LT, GT, LTEQ, GTEQ,
    AND, OR,
    COMMA,

    //Grouping
    LPAREN, RPAREN,
    LBRACE, RBRACE,
    LBRACKET, RBRACKET,
    SEMICOLON,

    EOF;
}