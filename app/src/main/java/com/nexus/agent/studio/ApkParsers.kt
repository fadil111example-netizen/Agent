package com.nexus.agent.studio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Parser murni JVM untuk isi APK (tanpa Linux): XML biner Android dan daftar kelas DEX. */

object AxmlDecoder {
    private const val TYPE_XML = 0x0003
    private const val TYPE_STRINGS = 0x0001
    private const val TYPE_RES_MAP = 0x0180
    private const val TYPE_NS_START = 0x0100
    private const val TYPE_TAG_START = 0x0102
    private const val TYPE_TAG_END = 0x0103
    private const val TYPE_CDATA = 0x0104

    private val knownAttrs = mapOf(
        0x01010000 to "theme", 0x01010001 to "label", 0x01010002 to "icon", 0x01010003 to "name",
        0x01010006 to "permission", 0x0101000f to "debuggable", 0x01010010 to "exported", 0x0101001c to "priority",
        0x0101020c to "minSdkVersion", 0x0101021b to "versionCode", 0x0101021c to "versionName",
        0x01010270 to "targetSdkVersion", 0x01010280 to "allowBackup",
    )

    fun isBinaryXml(b: ByteArray): Boolean = b.size >= 8 && b[0] == 3.toByte() && b[1] == 0.toByte() && b[2] == 8.toByte()

    fun decode(bytes: ByteArray): String {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 8 && (buf.getShort(0).toInt() and 0xffff) == TYPE_XML) { "Bukan XML biner Android" }
        var strings: List<String> = emptyList()
        var resMap = IntArray(0)
        val namespaces = LinkedHashMap<String, String>()
        var nsPrinted = false
        val out = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        var depth = 0
        var openPending = false
        var pos = buf.getShort(2).toInt() and 0xffff
        fun str(i: Int) = strings.getOrNull(i).orEmpty()
        while (pos + 8 <= bytes.size) {
            val type = buf.getShort(pos).toInt() and 0xffff
            val header = buf.getShort(pos + 2).toInt() and 0xffff
            val size = buf.getInt(pos + 4)
            if (size < 8 || pos + size > bytes.size) break
            when (type) {
                TYPE_STRINGS -> strings = readStrings(buf, pos)
                TYPE_RES_MAP -> resMap = IntArray((size - header) / 4) { buf.getInt(pos + header + it * 4) }
                TYPE_NS_START -> namespaces[str(buf.getInt(pos + header + 4))] = str(buf.getInt(pos + header))
                TYPE_TAG_START -> {
                    if (openPending) out.append(">\n")
                    val ext = pos + header
                    val tag = str(buf.getInt(ext + 4))
                    val attrStart = buf.getShort(ext + 8).toInt() and 0xffff
                    val attrSize = buf.getShort(ext + 10).toInt() and 0xffff
                    val count = buf.getShort(ext + 12).toInt() and 0xffff
                    val pad = "    ".repeat(depth)
                    out.append(pad).append('<').append(tag)
                    if (!nsPrinted) {
                        namespaces.forEach { (uri, prefix) -> out.append("\n").append(pad).append("    xmlns:").append(prefix).append("=\"").append(uri).append('"') }
                        nsPrinted = true
                    }
                    for (i in 0 until count) {
                        val a = ext + attrStart + i * attrSize
                        if (a + 20 > pos + size) break
                        val ns = buf.getInt(a)
                        val nameIdx = buf.getInt(a + 4)
                        val raw = buf.getInt(a + 8)
                        val dataType = bytes[a + 15].toInt() and 0xff
                        val data = buf.getInt(a + 16)
                        val resId = resMap.getOrNull(nameIdx) ?: 0
                        val name = str(nameIdx).ifBlank { knownAttrs[resId] ?: "attr_0x%08x".format(resId) }
                        val prefix = if (ns >= 0) namespaces[str(ns)]?.let { "$it:" }.orEmpty() else ""
                        val value = if (raw >= 0) str(raw) else typed(dataType, data, ::str)
                        out.append("\n").append(pad).append("    ").append(prefix).append(name).append("=\"").append(escape(value)).append('"')
                    }
                    openPending = true
                    depth++
                }
                TYPE_TAG_END -> {
                    depth = (depth - 1).coerceAtLeast(0)
                    if (openPending) {
                        out.append(" />\n")
                    } else {
                        out.append("    ".repeat(depth)).append("</").append(str(buf.getInt(pos + header + 4))).append(">\n")
                    }
                    openPending = false
                }
                TYPE_CDATA -> {
                    if (openPending) { out.append(">\n"); openPending = false }
                    out.append("    ".repeat(depth)).append(escape(str(buf.getInt(pos + header)))).append('\n')
                }
            }
            pos += size
        }
        return out.toString()
    }

    private fun typed(type: Int, data: Int, str: (Int) -> String): String = when (type) {
        0x01 -> "@0x%08x".format(data)
        0x02 -> "?0x%08x".format(data)
        0x03 -> str(data)
        0x04 -> java.lang.Float.intBitsToFloat(data).toString()
        0x05 -> "${data shr 8}" + listOf("px", "dp", "sp", "pt", "in", "mm").getOrElse(data and 0xf) { "" }
        0x10 -> data.toString()
        0x11 -> "0x%x".format(data)
        0x12 -> if (data != 0) "true" else "false"
        in 0x1c..0x1f -> "#%08x".format(data)
        else -> "0x%08x".format(data)
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun readStrings(buf: ByteBuffer, start: Int): List<String> {
        val headerSize = buf.getShort(start + 2).toInt() and 0xffff
        val count = buf.getInt(start + 8)
        val utf8 = buf.getInt(start + 16) and 0x100 != 0
        val data = start + buf.getInt(start + 20)
        require(count in 0..200_000) { "Kumpulan string rusak" }
        return List(count) { i ->
            runCatching {
                var p = data + buf.getInt(start + headerSize + i * 4)
                if (utf8) {
                    // panjang UTF-16 (dilewati), lalu panjang byte UTF-8
                    p += if (buf.get(p).toInt() and 0x80 != 0) 2 else 1
                    var len = buf.get(p++).toInt() and 0xff
                    if (len and 0x80 != 0) len = ((len and 0x7f) shl 8) or (buf.get(p++).toInt() and 0xff)
                    String(buf.array(), p, len, Charsets.UTF_8)
                } else {
                    var len = buf.getShort(p).toInt() and 0xffff
                    p += 2
                    if (len and 0x8000 != 0) {
                        len = ((len and 0x7fff) shl 16) or (buf.getShort(p).toInt() and 0xffff)
                        p += 2
                    }
                    String(buf.array(), p, len * 2, Charsets.UTF_16LE)
                }
            }.getOrDefault("")
        }
    }
}

object DexReader {
    /** Nama kelas (format titik) yang didefinisikan di sebuah classes*.dex. */
    fun classNames(bytes: ByteArray): List<String> {
        require(bytes.size > 0x70 && bytes[0] == 'd'.code.toByte() && bytes[1] == 'e'.code.toByte() && bytes[2] == 'x'.code.toByte()) {
            "Bukan berkas DEX"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stringIdsOff = buf.getInt(0x3c)
        val typeIdsOff = buf.getInt(0x44)
        val classCount = buf.getInt(0x60)
        val classOff = buf.getInt(0x64)
        require(classCount in 0..(bytes.size / 32)) { "DEX rusak" }
        return List(classCount) { i ->
            val typeIdx = buf.getInt(classOff + i * 32)
            val stringIdx = buf.getInt(typeIdsOff + typeIdx * 4)
            var p = buf.getInt(stringIdsOff + stringIdx * 4)
            while (bytes[p].toInt() and 0x80 != 0) p++ // uleb128 panjang
            p++
            var end = p
            while (end < bytes.size && bytes[end] != 0.toByte()) end++
            String(bytes, p, end - p, Charsets.UTF_8).removePrefix("L").removeSuffix(";").replace('/', '.')
        }
    }
}
