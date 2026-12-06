package net.damoon.launcher.core

import android.system.Os
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** tar.xz 압축 해제 (일반 파일·폴더·심볼릭 링크·긴 이름 지원) */
object TarXz {
    fun extract(input: InputStream, destDir: File, onFile: (String) -> Unit = {}) {
        val root = destDir.canonicalFile
        XZInputStream(BufferedInputStream(input, 1 shl 16)).use { xz ->
            val header = ByteArray(512)
            var longName: String? = null
            var longLink: String? = null
            while (true) {
                if (!readFully(xz, header)) break
                if (header.all { it.toInt() == 0 }) break
                var name = longName ?: cString(header, 0, 100)
                val prefix = cString(header, 345, 155)
                if (longName == null && prefix.isNotEmpty()) name = "$prefix/$name"
                val link = longLink ?: cString(header, 157, 100)
                longName = null
                longLink = null
                val size = parseOctal(header, 124, 12)
                val mode = parseOctal(header, 100, 8).toInt()
                val type = header[156].toInt().toChar()

                when (type) {
                    'L' -> { longName = String(readBytes(xz, size)).trimEnd('\u0000'); skipPadding(xz, size); continue }
                    'K' -> { longLink = String(readBytes(xz, size)).trimEnd('\u0000'); skipPadding(xz, size); continue }
                    'x' -> {
                        val pax = String(readBytes(xz, size))
                        skipPadding(xz, size)
                        // "길이 키=값\n" 형식에서 path 만 사용
                        pax.lines().forEach { line ->
                            val sp = line.indexOf(' ')
                            if (sp > 0) {
                                val kv = line.substring(sp + 1)
                                if (kv.startsWith("path=")) longName = kv.removePrefix("path=")
                                if (kv.startsWith("linkpath=")) longLink = kv.removePrefix("linkpath=")
                            }
                        }
                        continue
                    }
                    'g' -> { skip(xz, size); skipPadding(xz, size); continue }
                }

                val out = File(root, name).canonicalFile
                if (!out.path.startsWith(root.path)) throw IOException("잘못된 경로: $name")
                when (type) {
                    '5' -> out.mkdirs()
                    '2' -> {
                        out.parentFile?.mkdirs()
                        out.delete()
                        Os.symlink(link, out.path)
                    }
                    '0', '\u0000', '7' -> {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { o ->
                            var left = size
                            val buf = ByteArray(1 shl 16)
                            while (left > 0) {
                                val n = xz.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                                if (n < 0) throw IOException("압축 파일이 잘렸습니다")
                                o.write(buf, 0, n)
                                left -= n
                            }
                        }
                        skipPadding(xz, size)
                        if (mode and 0b001_001_001 != 0) out.setExecutable(true, false)
                        onFile(name)
                    }
                    else -> { skip(xz, size); skipPadding(xz, size) }
                }
            }
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) {
                if (off == 0) return false
                throw IOException("압축 파일이 잘렸습니다")
            }
            off += n
        }
        return true
    }

    private fun readBytes(input: InputStream, size: Long): ByteArray {
        val b = ByteArray(size.toInt())
        readFully(input, b)
        return b
    }

    private fun skip(input: InputStream, n: Long) {
        var left = n
        val buf = ByteArray(8192)
        while (left > 0) {
            val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) throw IOException("압축 파일이 잘렸습니다")
            left -= r
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val pad = (512 - size % 512) % 512
        if (pad > 0) skip(input, pad)
    }

    private fun cString(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end].toInt() != 0) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    private fun parseOctal(b: ByteArray, off: Int, len: Int): Long {
        // GNU 큰 숫자 형식 (첫 바이트 0x80)
        if (b[off].toInt() and 0x80 != 0) {
            var v = 0L
            for (i in off + 1 until off + len) v = (v shl 8) or (b[i].toLong() and 0xff)
            return v
        }
        val s = cString(b, off, len).trim()
        return if (s.isEmpty()) 0 else s.toLong(8)
    }
}
