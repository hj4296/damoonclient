package net.damoon.launcher.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VersionEntry(val id: String, val type: String, val releaseTime: String, val url: String, val sha1: String?)

/** Mojang 버전 목록 조회 + 버전 JSON 로드와 inheritsFrom 병합 */
object Versions {
    private const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

    /** 안드로이드 실행을 지원하는 범위: LWJGL3 + GLFW 를 쓰는 1.13 ~ 1.21.x
     *  (1.12.2 이하는 LWJGL2, 26.x 는 SDL3 기반이라 아직 지원하지 않음) */
    const val MIN_SUPPORTED = "1.13"
    const val MAX_SUPPORTED_EXCLUSIVE = "26"

    suspend fun manifest(): JSONObject =
        Http.getJsonCached(MANIFEST_URL, File(Paths.cache, "version_manifest_v2.json"))

    suspend fun list(includeSnapshots: Boolean = false): List<VersionEntry> {
        val arr = manifest().getJSONArray("versions")
        val out = mutableListOf<VersionEntry>()
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            val type = v.getString("type")
            if (type != "release" && !(includeSnapshots && type == "snapshot")) continue
            out += VersionEntry(v.getString("id"), type, v.getString("releaseTime"), v.getString("url"), v.optString("sha1").ifEmpty { null })
        }
        return out
    }

    fun isSupported(entry: VersionEntry, floorTime: String?): Boolean {
        if (entry.type == "release") {
            return compare(entry.id, MIN_SUPPORTED) >= 0 && compare(entry.id, MAX_SUPPORTED_EXCLUSIVE) < 0
        }
        // 스냅샷: 출시 시점으로 판단 (1.13 이후 ~ 26.x 이전)
        return floorTime != null && entry.releaseTime >= floorTime && !entry.id.startsWith("26")
    }

    /** 1.8.9 < 1.20.1 < 1.21.11 < 26.1 */
    fun compare(a: String, b: String): Int {
        val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** 바닐라 버전 JSON 확보 (없으면 Mojang 에서 받음) */
    suspend fun ensureVanillaJson(id: String): JSONObject {
        val file = Paths.versionJson(id)
        if (file.isFile) return JSONObject(file.readText())
        val arr = manifest().getJSONArray("versions")
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            if (v.getString("id") == id) {
                Http.download(DownloadTask(listOf(v.getString("url")), file, v.optString("sha1").ifEmpty { null }))
                return JSONObject(file.readText())
            }
        }
        throw IllegalArgumentException("알 수 없는 버전: $id")
    }

    private fun libKey(lib: JSONObject): String {
        val p = lib.getString("name").split(":")
        return listOf(p[0], p[1], p.getOrElse(3) { "" }, if (lib.has("natives")) "natives" else "").joinToString(":")
    }

    /** 자식(Fabric 등) 프로필을 부모(바닐라)와 병합. 라이브러리는 자식 쪽 버전이 우선 */
    fun merge(child: JSONObject, parent: JSONObject): JSONObject {
        val merged = JSONObject(parent.toString())
        for (key in child.keys()) merged.put(key, child.get(key))
        val seen = HashSet<String>()
        val libs = JSONArray()
        for (src in listOf(child.optJSONArray("libraries"), parent.optJSONArray("libraries"))) {
            if (src == null) continue
            for (i in 0 until src.length()) {
                val lib = src.getJSONObject(i)
                if (seen.add(libKey(lib))) libs.put(lib)
            }
        }
        merged.put("libraries", libs)
        val pa = parent.optJSONObject("arguments")
        val ca = child.optJSONObject("arguments")
        if (pa != null || ca != null) {
            val args = JSONObject()
            for (k in listOf("game", "jvm")) {
                val arr = JSONArray()
                pa?.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) arr.put(a.get(i)) }
                ca?.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) arr.put(a.get(i)) }
                args.put(k, arr)
            }
            merged.put("arguments", args)
        }
        for (k in listOf("minecraftArguments", "mainClass", "assetIndex", "assets", "downloads", "javaVersion", "logging")) {
            if (child.has(k)) merged.put(k, child.get(k)) else if (parent.has(k)) merged.put(k, parent.get(k))
        }
        merged.put("clientJarId", parent.optString("clientJarId", parent.getString("id")))
        merged.put("baseVersion", parent.optString("baseVersion", parent.getString("id")))
        merged.remove("inheritsFrom")
        return merged
    }

    /** 버전 JSON 로드 + inheritsFrom 체인 병합 */
    suspend fun resolve(id: String): JSONObject {
        val file = Paths.versionJson(id)
        val json = if (file.isFile) JSONObject(file.readText()) else ensureVanillaJson(id)
        val parentId = json.optString("inheritsFrom")
        if (parentId.isNotEmpty()) return merge(json, resolve(parentId))
        json.put("clientJarId", json.getString("id"))
        json.put("baseVersion", json.getString("id"))
        return json
    }

    fun javaMajor(version: JSONObject): Int {
        val jv = version.optJSONObject("javaVersion") ?: return 8
        val major = jv.optInt("majorVersion", 0)
        if (major > 0) return major
        return when (jv.optString("component")) {
            "java-runtime-alpha" -> 16
            "java-runtime-beta", "java-runtime-gamma", "java-runtime-gamma-snapshot" -> 17
            "java-runtime-delta" -> 21
            "java-runtime-epsilon" -> 25
            else -> 8
        }
    }
}
