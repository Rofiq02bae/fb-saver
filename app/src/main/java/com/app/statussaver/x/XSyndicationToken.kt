package com.app.statussaver.x

import kotlin.math.floor

object XSyndicationToken {
    private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val MAX_ID_LENGTH = 40
    private val TWEET_ID_REGEX = Regex("^[0-9]+$")
    private val STRIP_REGEX = Regex("(0+|\\.)")

    /**
     * Menghasilkan parameter `token` untuk endpoint publik milik X:
     * https://cdn.syndication.twimg.com/tweet-result?id={tweetId}&token={token}&lang=en
     *
     * Rumus mengikuti react-tweet (dieksekusi di JavaScript/V8):
     * ((Number(id) / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, '')
     *
     * Konversi basis-36 meniru persis algoritme `DoubleToRadixStringView` milik V8
     * (fraksi dihitung dengan aritmetika IEEE-754 double + delta setengah ULP)
     * supaya hasilnya cocok karakter-per-karakter dengan `node -e`.
     */
    fun getToken(id: String): String {
        require(id.length <= MAX_ID_LENGTH && TWEET_ID_REGEX.matches(id)) {
            "Tweet ID tidak valid: $id"
        }

        val value = (id.toDouble() / 1e15) * Math.PI
        if (!value.isFinite() || value <= 0.0) return ""

        return doubleToBase36Digits(value).replace(STRIP_REGEX, "")
    }

    fun buildEndpointUrl(tweetId: String): String {
        val token = getToken(tweetId)
        return "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&token=$token&lang=en"
    }

    /**
     * Port langsung `DoubleToRadixStringView(value, 36)` V8 untuk value positif finite.
     * Mengembalikan gabungan digit integer + fraksi tanpa titik desimal.
     */
    internal fun doubleToBase36Digits(value: Double): String {
        var integer = floor(value)
        var fraction = value - integer

        // V8: delta = max(Double(0.0).NextDouble(), 0.5 * (NextDouble(value) - value))
        var delta = 0.5 * (Math.nextUp(value) - value)
        if (delta < Double.MIN_VALUE) delta = Double.MIN_VALUE

        val fractionDigits = StringBuilder()
        if (fraction >= delta) {
            while (true) {
                fraction *= 36.0
                delta *= 36.0
                val digit = fraction.toInt()
                fractionDigits.append(DIGITS[digit])
                fraction -= digit
                if (fraction > 0.5 || (fraction == 0.5 && (digit and 1) != 0)) {
                    if (fraction + delta > 1.0) {
                        var carryToInteger = true
                        while (fractionDigits.isNotEmpty()) {
                            val index = fractionDigits.length - 1
                            val prev = DIGITS.indexOf(fractionDigits[index])
                            if (prev + 1 < DIGITS.length) {
                                fractionDigits.setCharAt(index, DIGITS[prev + 1])
                                carryToInteger = false
                                break
                            }
                            fractionDigits.setLength(index)
                        }
                        if (carryToInteger) integer += 1.0
                        break
                    }
                }
                if (fraction < delta) break
            }
        }

        // Bagian integer, persis seperti V8 (termasuk zero padding untuk nilai sangat besar).
        var paddingZeros = 0
        // V8 Double::Exponent() = biased exponent - 1075; > 0 berarti nilai >= 2^52.
        while (integer > 0.0 && biasedExponent(integer / 36.0) > 1075) {
            integer /= 36.0
            paddingZeros++
        }
        val integerDigits = StringBuilder()
        if (integer > 0.0) {
            do {
                val remainder = integer % 36.0
                integerDigits.append(DIGITS[remainder.toInt()])
                integer = (integer - remainder) / 36.0
            } while (integer > 0.0)
        } else {
            integerDigits.append('0')
        }
        integerDigits.reverse()
        repeat(paddingZeros) { integerDigits.append('0') }

        return integerDigits.toString() + fractionDigits.toString()
    }

    /** Field exponent ber-bias (bit 52..62) dari double positif. */
    private fun biasedExponent(value: Double): Int {
        if (value == 0.0) return 0
        return (value.toRawBits() ushr 52).toInt() and 0x7FF
    }
}
