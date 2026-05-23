package org.example.semantic

data class VariableFlags (
    var isDefined: Boolean = false,
    var isInitialised: Boolean = false,
    var isUsed: Boolean = false
)