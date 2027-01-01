package com.app.statussaver.utils

/**
 * Parser JSON minimal tanpa ketergantungan Android supaya parser media bisa diuji di JVM.
 * Mendukung objek, array, string (termasuk escape unicode), angka, boolean, dan null.
 */
object Json {
    fun parse(text: String): Any? {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        return value
    }

    private class Parser(private val source: String) {
        private var index = 0

        fun skipWhitespace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (index >= source.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val c = source[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                index++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        index++
                        continue
                    }
                    '}' -> {
                        index++
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $index")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                index++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        index++
                        continue
                    }
                    ']' -> {
                        index++
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $index")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val builder = StringBuilder()
            while (index < source.length) {
                val c = source[index++]
                when (c) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        if (index >= source.length) throw IllegalArgumentException("Bad escape")
                        when (val esc = source[index++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (index + 4 > source.length) {
                                    throw IllegalArgumentException("Bad unicode escape")
                                }
                                val hex = source.substring(index, index + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Bad unicode escape")
                                builder.append(code.toChar())
                                index += 4
                            }
                            else -> builder.append(esc)
                        }
                    }
                    else -> builder.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Any {
            val start = index
            if (peek() == '-') index++
            while (index < source.length && source[index].isDigit()) index++
            if (index < source.length && source[index] == '.') {
                index++
                while (index < source.length && source[index].isDigit()) index++
            }
            if (index < source.length && (source[index] == 'e' || source[index] == 'E')) {
                index++
                if (index < source.length && (source[index] == '+' || source[index] == '-')) index++
                while (index < source.length && source[index].isDigit()) index++
            }
            val raw = source.substring(start, index)
            return raw.toDoubleOrNull() ?: throw IllegalArgumentException("Bad number: $raw")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!source.startsWith(literal, index)) {
                throw IllegalArgumentException("Unexpected literal at $index")
            }
            index += literal.length
            return value
        }

        private fun peek(): Char? = if (index < source.length) source[index] else null

        private fun expect(expected: Char) {
            if (index >= source.length || source[index] != expected) {
                throw IllegalArgumentException("Expected '$expected' at $index")
            }
            index++
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asJsonObject(): Map<String, Any?>? = this as? Map<String, Any?>

@Suppress("UNCHECKED_CAST")
fun Any?.asJsonArray(): List<Any?>? = this as? List<Any?>

fun Map<String, Any?>.str(key: String): String? = this[key] as? String

fun Map<String, Any?>.obj(key: String): Map<String, Any?>? = this[key].asJsonObject()

fun Map<String, Any?>.arr(key: String): List<Any?>? = this[key].asJsonArray()

fun Map<String, Any?>.num(key: String): Double? = (this[key] as? Number)?.toDouble()

fun Map<String, Any?>.bool(key: String): Boolean? = this[key] as? Boolean

/** Menelusuri semua objek JSON. Visitor mengembalikan true untuk menghentikan penelusuran. */
fun Any?.forEachJsonObject(visitor: (Map<String, Any?>) -> Boolean) {
    if (this == null) return
    val stack = ArrayDeque<Any?>()
    stack.addLast(this)
    while (stack.isNotEmpty()) {
        when (val current = stack.removeLast()) {
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                val map = current as Map<String, Any?>
                if (visitor(map)) return
                for (value in map.values) {
                    if (value is Map<*, *> || value is List<*>) stack.addLast(value)
                }
            }
            is List<*> -> {
                for (i in current.indices.reversed()) {
                    val value = current[i]
                    if (value is Map<*, *> || value is List<*>) stack.addLast(value)
                }
            }
        }
    }
}
