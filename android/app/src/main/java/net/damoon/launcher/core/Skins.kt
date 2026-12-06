package net.damoon.launcher.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * 오프라인 계정 스킨
 *
 * 오프라인 계정은 스킨 서버에 스킨이 없으므로, 게임의 기본 스킨 그림을 고른 스킨으로 바꾸는
 * 리소스 팩(damoon-skin)을 실행할 때마다 인스턴스에 만들어 켭니다.
 * 팔 모양(보통/얇은)은 그림이 아니라 계정 고유 번호로 정해지므로 Accounts.offlineUuid 가 맞춰 줍니다.
 */
object Skins {
    private const val PACK = "damoon-skin"
    private const val PACK_ID = "file/$PACK"

    /** 1.19.3 이상의 기본 스킨 9종 (얇은 팔·보통 팔 각각) */
    private val DEFAULT_NAMES = listOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")

    val file get() = File(Paths.internal, "skins/offline.png")
    val hasCustom get() = file.isFile

    /* ---------- 스킨 파일 넣기 ---------- */

    /** 고른 그림을 검사하고 게임이 쓰는 모양(정사각형, 몸통 불투명)으로 바꿔 저장 */
    fun import(bytes: ByteArray) {
        val opts = BitmapFactory.Options().apply {
            inPremultiplied = false
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IllegalArgumentException("그림 파일을 읽을 수 없습니다. PNG 스킨 파일을 고르세요.")
        val w = src.width
        val h = src.height
        if (w < 64 || w % 64 != 0 || w > 1024 || (h != w && h * 2 != w)) {
            throw IllegalArgumentException("스킨 크기가 맞지 않습니다 (${w}×${h}). 64×64 또는 예전 형식인 64×32 스킨을 고르세요.")
        }
        val s = w / 64
        val px = IntArray(w * w)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val legacy = h * 2 == w
        if (legacy) convertLegacy(px, w, s)

        // 게임이 내려받은 스킨에 하는 처리와 같게: 몸통 층은 불투명, 예전 스킨의 꽉 찬 모자 층은 투명
        setNoAlpha(px, w, s, 0, 0, 32, 16)
        if (legacy) notchTransparencyHack(px, w, s, 32, 0, 64, 32)
        setNoAlpha(px, w, s, 0, 16, 64, 32)
        setNoAlpha(px, w, s, 16, 48, 48, 64)

        val out = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888)
        out.isPremultiplied = false
        out.setPixels(px, 0, w, 0, 0, w, w)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "offline.png.tmp")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    fun clear() {
        file.delete()
    }

    /** 64×32 예전 스킨 → 64×64 (게임의 변환 방식과 같음: 오른쪽 팔·다리를 좌우 반전해 왼쪽으로 복사) */
    private fun convertLegacy(px: IntArray, w: Int, s: Int) {
        for (i in w * (w / 2) until w * w) px[i] = 0
        fun copyRect(x: Int, y: Int, dx: Int, dy: Int, rw: Int, rh: Int) {
            for (j in 0 until rh * s) for (i in 0 until rw * s) {
                val sx = x * s + i
                val sy = y * s + j
                val tx = (x + dx) * s + (rw * s - 1 - i)
                val ty = (y + dy) * s + j
                px[ty * w + tx] = px[sy * w + sx]
            }
        }
        copyRect(4, 16, 16, 32, 4, 4)
        copyRect(8, 16, 16, 32, 4, 4)
        copyRect(0, 20, 24, 32, 4, 12)
        copyRect(4, 20, 16, 32, 4, 12)
        copyRect(8, 20, 8, 32, 4, 12)
        copyRect(12, 20, 16, 32, 4, 12)
        copyRect(44, 16, -8, 32, 4, 4)
        copyRect(48, 16, -8, 32, 4, 4)
        copyRect(40, 20, 0, 32, 4, 12)
        copyRect(44, 20, -8, 32, 4, 12)
        copyRect(48, 20, -16, 32, 4, 12)
        copyRect(52, 20, -8, 32, 4, 12)
    }

    private fun setNoAlpha(px: IntArray, w: Int, s: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0 * s until y1 * s) for (x in x0 * s until x1 * s) {
            val i = y * w + x
            px[i] = px[i] or (0xFF shl 24)
        }
    }

    private fun notchTransparencyHack(px: IntArray, w: Int, s: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0 * s until y1 * s) for (x in x0 * s until x1 * s) {
            if ((px[y * w + x] ushr 24) < 128) return
        }
        for (y in y0 * s until y1 * s) for (x in x0 * s until x1 * s) {
            val i = y * w + x
            px[i] = px[i] and 0x00FFFFFF
        }
    }

    /** 설정 화면 미리보기: 얼굴(모자 층 포함) */
    fun face(): Bitmap? {
        if (!hasCustom) return null
        val opts = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val skin = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val s = skin.width / 64
        if (s < 1) return null
        val n = 8 * s
        val base = IntArray(n * n)
        val hat = IntArray(n * n)
        skin.getPixels(base, 0, n, 8 * s, 8 * s, n, n)
        skin.getPixels(hat, 0, n, 40 * s, 8 * s, n, n)
        for (i in base.indices) {
            val a = hat[i] ushr 24
            if (a == 0) continue
            if (a == 255) { base[i] = hat[i]; continue }
            fun mix(shift: Int) = (((hat[i] shr shift) and 0xFF) * a + ((base[i] shr shift) and 0xFF) * (255 - a)) / 255
            base[i] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        return Bitmap.createBitmap(base, n, n, Bitmap.Config.ARGB_8888)
    }

    /* ---------- 실행할 때 인스턴스에 적용 ---------- */

    /**
     * enabled 이면 스킨 리소스 팩을 만들고 options.txt 에서 켬.
     * 아니면(정품 계정이거나 스킨 없음) 리소스 팩을 지우고 목록에서도 뺌 → 다른 사람의 기본 스킨이 바뀌지 않게
     */
    fun applyToInstance(gameDir: File, clientJar: File, enabled: Boolean) {
        val packDir = File(File(gameDir, "resourcepacks"), PACK)
        if (!enabled || !hasCustom) {
            if (packDir.exists()) packDir.deleteRecursively()
            editOptions(gameDir, add = false)
            return
        }
        packDir.deleteRecursively()
        val skin = file.readBytes()
        val tex = File(packDir, "assets/minecraft/textures/entity")
        val targets = listOf(File(tex, "steve.png"), File(tex, "alex.png")) +   // 1.19.2 이하
            listOf("slim", "wide").flatMap { m -> DEFAULT_NAMES.map { File(tex, "player/$m/$it.png") } }   // 1.19.3 이상
        for (t in targets) {
            t.parentFile?.mkdirs()
            t.writeBytes(skin)
        }
        File(packDir, "pack.mcmeta").writeText(packMeta(packFormat(clientJar)))
        editOptions(gameDir, add = true)
    }

    /** 게임 파일(version.json)에 적힌 리소스 팩 형식 번호. 없으면(1.13) 4 */
    private fun packFormat(clientJar: File): Int = runCatching {
        ZipFile(clientJar).use { zip ->
            val entry = zip.getEntry("version.json") ?: return@runCatching 4
            val j = JSONObject(zip.getInputStream(entry).bufferedReader().readText())
            when (val pv = j.opt("pack_version")) {
                is Number -> pv.toInt()
                is JSONObject -> if (pv.has("resource_major")) pv.getInt("resource_major") else pv.getInt("resource")
                else -> 4
            }
        }
    }.getOrDefault(4)

    /** 1.21.9(형식 65) 부터는 min_format/max_format, 그 전에는 pack_format 만 써야 함 */
    private fun packMeta(format: Int): String {
        val pack = JSONObject().put("description", "다문 런처 오프라인 스킨")
        if (format >= 65) pack.put("min_format", format).put("max_format", format) else pack.put("pack_format", format)
        return JSONObject().put("pack", pack).toString(2)
    }

    private fun jsonList(list: List<String>) =
        list.joinToString(",", "[", "]") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }

    /** options.txt 의 resourcePacks·incompatibleResourcePacks 에 스킨 팩을 넣거나 뺌 (다른 팩은 그대로) */
    private fun editOptions(gameDir: File, add: Boolean) {
        val f = File(gameDir, "options.txt")
        if (!f.isFile && !add) return
        val lines = if (f.isFile) f.readLines().toMutableList() else mutableListOf()
        var changed = false
        fun edit(key: String, default: List<String>) {
            val idx = lines.indexOfFirst { it.startsWith("$key:") }
            if (idx < 0 && !add) return
            val current = if (idx >= 0) runCatching {
                val a = JSONArray(lines[idx].substringAfter(':'))
                (0 until a.length()).map { a.getString(it) }
            }.getOrNull() ?: default else default
            val list = current.filter { it != PACK_ID }.toMutableList()
            if (add) list += PACK_ID   // 목록의 마지막 = 가장 위(우선)
            val line = "$key:${jsonList(list)}"
            if (idx >= 0) {
                if (lines[idx] != line) { lines[idx] = line; changed = true }
            } else {
                lines += line
                changed = true
            }
        }
        edit("resourcePacks", listOf("vanilla"))
        // 형식 번호가 맞지 않다고 판단돼도 켜진 채로 불러오게 함
        edit("incompatibleResourcePacks", emptyList())
        if (changed) {
            gameDir.mkdirs()
            f.writeText(lines.joinToString("\n") + "\n")
        }
    }
}
