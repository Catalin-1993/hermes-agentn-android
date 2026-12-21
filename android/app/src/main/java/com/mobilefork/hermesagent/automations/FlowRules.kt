package com.mobilefork.hermesagent.automations

/** A rule that cannot be read: [code] says why and [arg] where, for the page to put into words. */
class RuleError(val code: String, val arg: String = "") : IllegalArgumentException(code)

/**
 * The rule of a condition step: `priority = high and count > 2`. The words are English or Romanian:
 * and / și / si / &&, or / sau / ||, not / nu / !, contains / conține / contine; parentheses group.
 *
 * A path (`count`, `output`, `steps.n_ab12.score`) is looked up in the values the step sees, and a word
 * that names no value stands for itself, so `priority = high` compares with the text "high".
 */
object FlowRules {
    private enum class Kind { Num, Str, Op, Word }
    private data class Tok(val kind: Kind, val text: String)
    private object Missing

    private val token = Regex(
        "\\s*(?:(-?\\d+(?:\\.\\d+)?)(?![\\w.])|\"((?:[^\"\\\\]|\\\\.)*)\"|'((?:[^'\\\\]|\\\\.)*)'|" +
            "(==|!=|<>|>=|<=|&&|\\|\\||[=<>!()])|([^\\s=<>!()\"']+))",
    )
    private val or = setOf("or", "sau", "||")
    private val and = setOf("and", "și", "si", "&&")
    private val not = setOf("not", "nu", "!")
    private val contains = setOf("contains", "conține", "contine")
    private val compare = setOf("=", "==", "!=", "<>", ">", ">=", "<", "<=") + contains

    fun evaluate(rule: String, values: Map<String, Any?>): Boolean = Parser(tokens(rule), values).parse()

    /** Null when the rule reads. */
    fun problem(rule: String): RuleError? = try {
        evaluate(rule, emptyMap())
        null
    } catch (error: RuleError) {
        error
    }

    private fun tokens(raw: String): List<Tok> {
        val rule = raw.trim()
        val found = mutableListOf<Tok>()
        var pos = 0
        while (pos < rule.length) {
            val match = token.matchAt(rule, pos) ?: throw RuleError("rule_unreadable", rule.substring(pos).take(12))
            pos = match.range.last + 1
            val groups = match.groups
            found += when {
                groups[1] != null -> Tok(Kind.Num, groups[1]!!.value)
                groups[2] != null -> Tok(Kind.Str, unescape(groups[2]!!.value))
                groups[3] != null -> Tok(Kind.Str, unescape(groups[3]!!.value))
                groups[4] != null -> Tok(Kind.Op, groups[4]!!.value)
                else -> Tok(Kind.Word, groups[5]!!.value)
            }
        }
        return found
    }

    private fun unescape(text: String) = text.replace(Regex("\\\\(.)"), "$1")

    private class Parser(private val tokens: List<Tok>, private val values: Map<String, Any?>) {
        private var pos = 0
        private fun peek() = tokens.getOrNull(pos)

        private fun keyword(words: Set<String>): Boolean {
            val tok = peek() ?: return false
            if (tok.kind != Kind.Word && tok.kind != Kind.Op || tok.text.lowercase() !in words) return false
            pos++
            return true
        }

        fun parse(): Boolean {
            if (tokens.isEmpty()) throw RuleError("rule_empty")
            val result = anyOf()
            peek()?.let { throw RuleError("rule_unknown", it.text) }
            return result
        }

        private fun anyOf(): Boolean {
            var result = allOf()
            while (keyword(or)) result = allOf() || result
            return result
        }

        private fun allOf(): Boolean {
            var result = negated()
            while (keyword(and)) result = negated() && result
            return result
        }

        private fun negated(): Boolean = if (keyword(not)) !negated() else comparison()

        private fun comparison(): Boolean {
            if (peek()?.let { it.kind == Kind.Op && it.text == "(" } == true) {
                pos++
                val result = anyOf()
                if (!keyword(setOf(")"))) throw RuleError("rule_paren")
                return result
            }
            val left = value(asPath = true)
            val op = peek()?.text?.lowercase()
            if (op == null || op !in compare || peek()?.kind == Kind.Str) return truthy(left)
            pos++
            val right = value(asPath = false)
            return when (op) {
                "=", "==" -> equal(left, right)
                "!=", "<>" -> !equal(left, right)
                in contains -> holds(left, right)
                else -> ordered(op, left, right)
            }
        }

        private fun value(asPath: Boolean): Any? {
            val tok = peek()
            if (tok == null || tok.kind == Kind.Op) throw RuleError("rule_value")
            pos++
            if (tok.kind == Kind.Num) return tok.text.toDouble()
            if (tok.kind == Kind.Str) return tok.text
            when (tok.text.lowercase()) {
                "true", "adevărat", "da" -> return true
                "false", "fals" -> return false
            }
            val found = lookup(values, tok.text.split('.'))
            if (found !== Missing) return found
            // A path that names nothing is empty; a word on the right is literal text.
            return if (asPath && '.' in tok.text) null else tok.text
        }
    }

    private fun lookup(values: Any?, path: List<String>): Any? {
        var current = values
        for (part in path) {
            current = when (val here = current) {
                is Map<*, *> -> if (here.containsKey(part)) here[part] else {
                    val wanted = fold(part)
                    here.entries.firstOrNull { (key, _) -> key is String && fold(key) == wanted }?.value ?: return Missing
                }
                is List<*> -> part.toIntOrNull()?.takeIf { it in here.indices }?.let { here[it] } ?: return Missing
                else -> return Missing
            }
        }
        return current
    }

    private fun number(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().replace(',', '.').toDoubleOrNull()
        else -> null
    }

    private fun text(value: Any?): String = value?.toString().orEmpty()

    private fun truthy(value: Any?): Boolean = when (value) {
        null -> false
        is Boolean -> value
        is String -> value.trim().lowercase() !in setOf("", "false", "0", "no", "nu", "null", "none")
        is Number -> value.toDouble() != 0.0
        is Collection<*> -> value.isNotEmpty()
        is Map<*, *> -> value.isNotEmpty()
        else -> true
    }

    private fun equal(left: Any?, right: Any?): Boolean {
        val a = number(left)
        val b = number(right)
        return when {
            a != null && b != null -> a == b
            left is Boolean || right is Boolean -> truthy(left) == truthy(right)
            else -> text(left).trim().equals(text(right).trim(), ignoreCase = true)
        }
    }

    private fun ordered(op: String, left: Any?, right: Any?): Boolean {
        val a = number(left)
        val b = number(right)
        val order = if (a != null && b != null) a.compareTo(b) else text(left).lowercase().compareTo(text(right).lowercase())
        return when (op) {
            ">" -> order > 0
            ">=" -> order >= 0
            "<" -> order < 0
            else -> order <= 0
        }
    }

    private fun holds(left: Any?, right: Any?): Boolean = when (left) {
        is List<*> -> left.any { equal(it, right) }
        is Map<*, *> -> left.containsKey(text(right))
        else -> text(left).contains(text(right), ignoreCase = true)
    }
}
