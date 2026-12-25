package com.dumese.qi.core.adblock

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Compact binary serialization for precompiled filter rule lines (engine.bin).
 * Enables fast startup without parsing comments, blank lines, or unsupported syntax.
 */
object FilterEngineBinaryCodec {
    private val MAGIC = byteArrayOf('Q'.code.toByte(), 'I'.code.toByte(), 'A'.code.toByte(), 'B'.code.toByte())
    private const val VERSION = 1

    fun compileLines(rawLines: Iterable<String>): List<String> = buildList {
        for (raw in rawLines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('!') || line.startsWith('[')) continue
            if (line.contains("#?#") || line.contains("##+js") || line.contains("\$redirect") || line.contains("\$csp")) {
                continue
            }
            add(line)
        }
    }

    fun write(rawLines: Iterable<String>, out: OutputStream): Int {
        val compiled = compileLines(rawLines)
        val dos = DataOutputStream(out.buffered())
        dos.write(MAGIC)
        dos.writeInt(VERSION)
        dos.writeInt(compiled.size)
        for (rule in compiled) {
            val bytes = rule.toByteArray(StandardCharsets.UTF_8)
            dos.writeInt(bytes.size)
            dos.write(bytes)
        }
        dos.flush()
        return compiled.size
    }

    fun read(input: InputStream): List<String> {
        val dis = DataInputStream(input.buffered())
        val magic = ByteArray(4)
        dis.readFully(magic)
        if (!magic.contentEquals(MAGIC)) return emptyList()
        val version = dis.readInt()
        if (version != VERSION) return emptyList()
        val count = dis.readInt()
        if (count <= 0 || count > 2_000_000) return emptyList()
        val result = ArrayList<String>(count)
        repeat(count) {
            val len = dis.readInt()
            if (len < 0 || len > 16_384) return emptyList()
            val bytes = ByteArray(len)
            dis.readFully(bytes)
            result.add(String(bytes, StandardCharsets.UTF_8))
        }
        return result
    }

    fun toBytes(rawLines: Iterable<String>): ByteArray {
        val baos = ByteArrayOutputStream()
        write(rawLines, baos)
        return baos.toByteArray()
    }

    fun fromBytes(bytes: ByteArray): List<String> =
        read(ByteArrayInputStream(bytes))
}
