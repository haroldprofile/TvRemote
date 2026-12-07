package com.harold.tvremote

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Tiny protobuf codec, just enough for the Android TV Remote protocol (varints and
 * length-delimited fields). Avoids the protobuf runtime and the protoc build plugin.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    private fun varint(value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private fun tag(field: Int, wire: Int) = varint(((field shl 3) or wire).toLong())

    fun int(field: Int, value: Long) = apply { tag(field, 0); varint(value) }
    fun int(field: Int, value: Int) = int(field, value.toLong())
    fun bytes(field: Int, value: ByteArray) = apply { tag(field, 2); varint(value.size.toLong()); out.write(value) }
    fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))
    fun message(field: Int, value: ProtoWriter) = bytes(field, value.build())

    fun build(): ByteArray = out.toByteArray()
}

/** Parsed message: field number -> values (Long for numbers, ByteArray for strings/bytes/messages). */
class ProtoMessage(private val fields: Map<Int, List<Any>>) {
    fun has(field: Int) = fields.containsKey(field)
    fun long(field: Int, default: Long = 0): Long = fields[field]?.firstOrNull() as? Long ?: default
    fun bytes(field: Int): ByteArray? = fields[field]?.firstOrNull() as? ByteArray
    fun string(field: Int): String? = bytes(field)?.toString(Charsets.UTF_8)
    fun message(field: Int): ProtoMessage? = bytes(field)?.let { Proto.parse(it) }
    fun messages(field: Int): List<ProtoMessage> =
        fields[field].orEmpty().filterIsInstance<ByteArray>().map { Proto.parse(it) }
}

object Proto {
    const val MAX_FRAME_BYTES = 1_048_576

    /** Prefixes a message with its length as a varint, the framing used on both TV ports. */
    fun frame(message: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var n = message.size
        while (n and 0x7F.inv() != 0) {
            out.write((n and 0x7F) or 0x80)
            n = n ushr 7
        }
        out.write(n)
        out.write(message)
        return out.toByteArray()
    }

    /** Reads one framed message, or null when the stream ended. */
    fun readFrame(input: InputStream): ByteArray? {
        var rawSize = 0L
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            rawSize = rawSize or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw IllegalStateException("Bad frame length")
        }
        if (rawSize < 0L || rawSize > MAX_FRAME_BYTES.toLong()) {
            throw IllegalStateException("Invalid frame length: $rawSize")
        }
        val size = rawSize.toInt()
        val data = ByteArray(size)
        var read = 0
        while (read < size) {
            val n = input.read(data, read, size - read)
            if (n < 0) return null
            read += n
        }
        return data
    }

    fun parse(data: ByteArray): ProtoMessage {
        val fields = mutableMapOf<Int, MutableList<Any>>()
        var pos = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (pos >= data.size) throw IllegalStateException("Truncated varint")
                val b = data[pos++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                if (shift > 63) throw IllegalStateException("Varint overflow")
            }
        }
        while (pos < data.size) {
            val key = varint().toInt()
            val value: Any = when (key and 7) {
                0 -> varint()
                2 -> {
                    val rawLen = varint()
                    if (rawLen < 0L || rawLen > Int.MAX_VALUE.toLong()) {
                        throw IllegalStateException("Corrupt field length: $rawLen")
                    }
                    val len = rawLen.toInt()
                    if (len > data.size - pos) {
                        throw IllegalStateException("Corrupt field length: $len")
                    }
                    data.copyOfRange(pos, pos + len).also { pos += len }
                }
                1 -> {
                    if (pos + 8 > data.size) throw IllegalStateException("Truncated 64-bit field")
                    pos += 8
                    0L
                }
                5 -> {
                    if (pos + 4 > data.size) throw IllegalStateException("Truncated 32-bit field")
                    pos += 4
                    0L
                }
                else -> throw IllegalStateException("Unsupported wire type")
            }
            fields.getOrPut(key ushr 3) { mutableListOf() }.add(value)
        }
        return ProtoMessage(fields)
    }
}
