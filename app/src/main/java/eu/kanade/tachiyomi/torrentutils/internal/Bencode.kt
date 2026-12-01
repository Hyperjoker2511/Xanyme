package eu.kanade.tachiyomi.torrentutils.internal

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.util.SortedMap
import java.util.TreeMap

/**
 * Bencode reader/writer + value model, behaviour copy of Aniyomi's
 * core-common torrent bencode implementation (1.1.5), moved into a
 * host-internal package — extensions never reference these types
 * (the full-catalogue linkage audit shows no such references); only
 * the source-api surface in eu.kanade.tachiyomi.torrentutils is
 * extension-facing.
 */

sealed interface BencodeValue {
    data class Integer(val value: Long) : BencodeValue

    data class ByteString(val value: ByteArray) : BencodeValue, Comparable<ByteString> {
        companion object {
            fun fromUTF8String(s: String): ByteString {
                val encoder = Charsets.UTF_8.newEncoder()
                val buffer = encoder.encode(CharBuffer.wrap(s))
                val array = ByteArray(buffer.remaining())
                buffer.get(array)
                return ByteString(array)
            }
        }

        fun toUTF8String(): String {
            val decoder = Charsets.UTF_8.newDecoder()
            return decoder.decode(ByteBuffer.wrap(this.value)).toString()
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as ByteString
            return value.contentEquals(other.value)
        }

        override fun hashCode(): Int {
            return value.contentHashCode()
        }

        override fun compareTo(other: ByteString): Int {
            if ((this === other) || (this.value === other.value)) return 0
            this.value.zip(other.value).forEach { pair ->
                val comp = pair.first - pair.second
                if (comp != 0) return comp
            }
            return this.value.size - other.value.size
        }
    }

    data class List(val value: kotlin.collections.List<BencodeValue>) : BencodeValue

    data class Dictionary(val value: SortedMap<ByteString, BencodeValue>) : BencodeValue {
        fun getByString(key: String): BencodeValue? {
            return this.value[ByteString.fromUTF8String(key)]
        }
    }
}

class BencodeParser private constructor(val input: InputStream) {
    companion object {
        fun parse(input: InputStream): BencodeValue {
            val parser = BencodeParser(input)
            val result = parser.parseValue(parser.readNextByte())
            require(input.read() == -1) { "Unexpected extra data" }
            return result
        }

        private const val BYTE_CHAR_LOWERCASE_I: Byte = 'i'.code.toByte()
        private const val BYTE_CHAR_LOWERCASE_L: Byte = 'l'.code.toByte()
        private const val BYTE_CHAR_LOWERCASE_D: Byte = 'd'.code.toByte()
        private const val BYTE_CHAR_LOWERCASE_E: Byte = 'e'.code.toByte()
        private const val BYTE_CHAR_COLON: Byte = ':'.code.toByte()
        private const val BYTE_CHAR_HYPHEN: Byte = '-'.code.toByte()
        private const val BYTE_CHAR_0: Byte = '0'.code.toByte()
        private const val BYTE_CHAR_1: Byte = '1'.code.toByte()
        private const val BYTE_CHAR_9: Byte = '9'.code.toByte()
    }

    private fun parseValue(head: Byte): BencodeValue {
        return when (head) {
            BYTE_CHAR_LOWERCASE_I -> parseInteger()
            in BYTE_CHAR_0..BYTE_CHAR_9 -> parseByteString(head)
            BYTE_CHAR_LOWERCASE_L -> parseList()
            BYTE_CHAR_LOWERCASE_D -> parseDictionary()
            else -> throw IllegalArgumentException("Unexpected value type")
        }
    }

    private fun parseInteger(): BencodeValue.Integer {
        val result = parseNumberHelper(readNextByte(), BYTE_CHAR_LOWERCASE_E)
        return BencodeValue.Integer(result)
    }

    private fun parseByteString(head: Byte): BencodeValue.ByteString {
        val length = parseStringLength(head)
        val result = ByteArray(length)
        for (i in 0..<length) {
            result[i] = readNextByte()
        }
        return BencodeValue.ByteString(result)
    }

    private fun parseStringLength(head: Byte): Int {
        val result = parseNumberHelper(head, BYTE_CHAR_COLON)
        require(result in 0..Int.MAX_VALUE) { "Invalid string length" }
        return result.toInt()
    }

    private fun parseList(): BencodeValue.List {
        val result = ArrayList<BencodeValue>()
        while (true) {
            val b = readNextByte()
            if (b == BYTE_CHAR_LOWERCASE_E) {
                break
            }
            result.add(parseValue(b))
        }
        return BencodeValue.List(result)
    }

    private fun parseDictionary(): BencodeValue.Dictionary {
        val result = TreeMap<BencodeValue.ByteString, BencodeValue>()
        while (true) {
            val b = readNextByte()
            if (b == BYTE_CHAR_LOWERCASE_E) {
                break
            }
            val key = parseByteString(b)
            require(result.isEmpty() || result.lastKey() < key) { "Dictionary keys out of order" }
            result[key] = parseValue(readNextByte())
        }
        return BencodeValue.Dictionary(result)
    }

    private fun parseNumberHelper(head: Byte, terminatingCharacter: Byte): Long {
        val sb = StringBuilder()
        var b = head
        do {
            val ok: Boolean = when {
                sb.isEmpty() -> b == BYTE_CHAR_HYPHEN || (b in BYTE_CHAR_0..BYTE_CHAR_9)
                sb.contentEquals("0") -> false
                sb.contentEquals("-") -> (b in BYTE_CHAR_1..BYTE_CHAR_9)
                else -> (b in BYTE_CHAR_0..BYTE_CHAR_9)
            }
            require(ok) { "Unexpected integer character" }
            sb.append(Char(b.toUShort()))
        } while ((readNextByte().also { b = it }) != terminatingCharacter)
        return sb.toString().toLong()
    }

    private fun readNextByte(): Byte {
        val result = input.read()
        if (result == -1) {
            throw EOFException()
        }
        return result.toByte()
    }
}

class BencodeWriter private constructor(val output: OutputStream) {
    companion object {
        fun write(v: BencodeValue, output: OutputStream) {
            val writer = BencodeWriter(output)
            writer.writeValue(v)
        }
    }

    private fun writeValue(v: BencodeValue) {
        when (v) {
            is BencodeValue.Integer -> writeInteger(v)
            is BencodeValue.ByteString -> writeByteString(v)
            is BencodeValue.List -> writeList(v)
            is BencodeValue.Dictionary -> writeDictionary(v)
        }
    }

    private fun writeInteger(v: BencodeValue.Integer) {
        output.write('i'.code)
        writeNumberHelper(v.value)
        output.write('e'.code)
    }

    private fun writeByteString(v: BencodeValue.ByteString) {
        writeNumberHelper(v.value.size.toLong())
        output.write(':'.code)
        output.write(v.value)
    }

    private fun writeList(v: BencodeValue.List) {
        output.write('l'.code)
        for (subval in v.value) {
            writeValue(subval)
        }
        output.write('e'.code)
    }

    private fun writeDictionary(v: BencodeValue.Dictionary) {
        output.write('d'.code)
        var prevKey: BencodeValue.ByteString? = null
        for (entry in v.value) {
            require(prevKey === null || entry.key > prevKey) { "Dictionary keys not in order" }
            prevKey = entry.key
            writeByteString(entry.key)
            writeValue(entry.value)
        }
        output.write('e'.code)
    }

    private fun writeNumberHelper(n: Long) {
        val encoder = Charsets.UTF_8.newEncoder()
        val str = n.toString(10)
        val buffer = encoder.encode(CharBuffer.wrap(str))
        val array = ByteArray(buffer.remaining())
        buffer.get(array)
        output.write(array)
    }
}
