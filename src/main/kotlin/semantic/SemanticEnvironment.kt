package org.example.semantic

class SemanticEnvironment(
    private val parent: SemanticEnvironment? = null
) {
    private val variables: MutableMap<String, VariableFlags> = mutableMapOf()
    private val functions: MutableSet<String> = mutableSetOf()

    fun defineFunction(name: String): Boolean {
        if (functions.contains(name)) return false
        functions.add(name)
        return true
    }

    fun isFunctionDefined(name: String): Boolean {
        return functions.contains(name) || parent?.isFunctionDefined(name) == true
    }

    fun defineVariable(name: String): Boolean {
        if (variables.containsKey(name)) {
            return false
        }

        variables[name] = VariableFlags(isDefined = true)
        return true
    }

    fun isVariableDefined(name: String): Boolean {
        if (variables.containsKey(name)) {
            return true
        }

        return parent?.isVariableDefined(name) ?: false
    }

    fun initializeVariable(name: String): Boolean {
        val flags = variables[name]
        if (flags != null) {
            flags.isInitialised = true
            variables[name] = flags
            return true
        }

        return parent?.initializeVariable(name) ?: false
    }

    fun isVariableInitialized(name: String): Boolean {
        val flags = variables[name]
        if (flags != null) {
            return flags.isInitialised
        }

        return parent?.isVariableInitialized(name) ?: false
    }

    fun useVariable(name: String): Boolean {
        val flags = variables[name]
        if (flags != null) {
            flags.isUsed = true
            variables[name] = flags
            return true
        }

        return parent?.useVariable(name) ?: false
    }

    fun isVariableUsed(name: String): Boolean {
        val flags = variables[name]
        if (flags != null) {
            return flags.isUsed
        }

        return parent?.isVariableUsed(name) ?: false
    }

    fun getLocalUnusedVariables(): List<String> {
        return variables
            .filter { (_, flags) -> flags.isDefined && !flags.isUsed }
            .map { (name, _) -> name }
    }
}
