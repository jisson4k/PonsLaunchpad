package com.nabil.ponslauncher.crypto

import java.math.BigInteger

/**
 * Pure-Kotlin Base58 encoder/decoder (Bitcoin / Solana alphabet).
 */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val INDEXES = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) this[ALPHABET[i].code] = i
    }
    private val BASE = BigInteger.valueOf(58)

    fun encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var zeros = 0
        while (zeros < input.size && input[zeros].toInt() == 0) zeros++
        var value = BigInteger(1, input)
        val sb = StringBuilder()
        while (value > BigInteger.ZERO) {
            val divRem = value.divideAndRemainder(BASE)
            value = divRem[0]
            sb.append(ALPHABET[divRem[1].toInt()])
        }
        repeat(zeros) { sb.append('1') }
        return sb.reverse().toString()
    }

    fun decode(input: String): ByteArray {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ByteArray(0)
        var zeros = 0
        while (zeros < trimmed.length && trimmed[zeros] == '1') zeros++
        var value = BigInteger.ZERO
        for (ch in trimmed) {
            val idx = if (ch.code < 128) INDEXES[ch.code] else -1
            require(idx >= 0) { "Invalid Base58 character: '$ch'" }
            value = value.multiply(BASE).add(BigInteger.valueOf(idx.toLong()))
        }
        val raw = if (value == BigInteger.ZERO) ByteArray(0) else value.toByteArray()
        val stripped = if (raw.isNotEmpty() && raw[0].toInt() == 0) raw.copyOfRange(1, raw.size) else raw
        val out = ByteArray(zeros + stripped.size)
        System.arraycopy(stripped, 0, out, zeros, stripped.size)
        return out
    }
}
