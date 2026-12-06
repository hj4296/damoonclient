package net.damoon.launcher.core

import org.json.JSONObject
import java.io.File

/** 설치 결과: 실행에 필요한 경로들 */
data class InstallResult(
    val clientJar: File,
    val classpath: List<File>,
    val assetsRoot: File,
    val assetsIndex: String,
    val loggingArg: String?,
)

/** 게임 파일 설치: 클라이언트 jar, 라이브러리, 에셋, 로깅 설정 */
object Installer {
    private const val RESOURCES_URL = "https://resources.download.minecraft.net"
    private val FALLBACK_MAVENS = listOf(
        "https://libraries.minecraft.net/",
        "https://maven.fabricmc.net/",
        "https://maven.quiltmc.org/repository/release/",
        "https://repo1.maven.org/maven2/",
    )

    private fun joinUrl(base: String, rel: String) = (if (base.endsWith("/")) base else "$base/") + rel

    /** LWJGL 은 앱에 들어 있는 안드로이드용으로 바꿔 쓰므로 원래 것은 받지 않음 */
    fun isReplacedLibrary(name: String) = name.startsWith("org.lwjgl:") || name.startsWith("org.lwjgl.lwjgl:")

    data class LibraryPlan(val tasks: List<DownloadTask>, val classpath: List<File>)

    fun planLibraries(version: JSONObject): LibraryPlan {
        val tasks = mutableListOf<DownloadTask>()
        val classpath = mutableListOf<File>()
        val libs = version.optJSONArray("libraries") ?: return LibraryPlan(tasks, classpath)
        for (i in 0 until libs.length()) {
            val lib = libs.getJSONObject(i)
            val name = lib.getString("name")
            if (!Rules.allowed(lib.optJSONArray("rules"))) continue
            if (lib.has("clientreq") && !lib.optBoolean("clientreq", true)) continue
            if (isReplacedLibrary(name)) continue
            // 데스크톱용 네이티브(.so/.dll)는 안드로이드에서 쓸 수 없음
            if (lib.has("natives") || name.contains(":natives-")) continue

            val downloads = lib.optJSONObject("downloads")
            val art = downloads?.optJSONObject("artifact")
            if (downloads != null && art == null) continue   // 네이티브 분류자만 있는 라이브러리
            val rel = art?.optString("path")?.ifEmpty { null } ?: Paths.mavenPath(name)
            val dest = File(Paths.libraries, rel)
            val urls = if (art != null) {
                listOfNotNull(art.optString("url").ifEmpty { null })
            } else {
                listOfNotNull(lib.optString("url").ifEmpty { null }?.let { joinUrl(it, rel) }) + FALLBACK_MAVENS.map { joinUrl(it, rel) }
            }
            val sha1 = art?.optString("sha1")?.ifEmpty { null } ?: lib.optString("sha1").ifEmpty { null }
            val size = art?.optLong("size", -1) ?: lib.optLong("size", -1)
            if (urls.isNotEmpty()) tasks += DownloadTask(urls, dest, sha1, size)
            classpath += dest
        }
        return LibraryPlan(tasks, classpath)
    }

    private suspend fun installClientJar(version: JSONObject): File {
        val baseId = version.getString("clientJarId")
        val baseJar = Paths.versionJar(baseId)
        version.optJSONObject("downloads")?.optJSONObject("client")?.let { c ->
            Http.download(DownloadTask(listOf(c.getString("url")), baseJar, c.optString("sha1").ifEmpty { null }, c.optLong("size", -1)))
        }
        return baseJar
    }

    private suspend fun installAssets(version: JSONObject, quick: Boolean, onProgress: (Progress) -> Unit): String {
        val ai = version.optJSONObject("assetIndex") ?: return version.optString("assets", "legacy")
        val id = ai.getString("id")
        val idxFile = File(Paths.assets, "indexes/$id.json")
        Http.download(DownloadTask(listOf(ai.getString("url")), idxFile, ai.optString("sha1").ifEmpty { null }))
        val objects = JSONObject(idxFile.readText()).getJSONObject("objects")
        val tasks = mutableListOf<DownloadTask>()
        val seen = HashSet<String>()
        for (key in objects.keys()) {
            val obj = objects.getJSONObject(key)
            val hash = obj.getString("hash")
            if (!seen.add(hash)) continue
            val sub = hash.substring(0, 2)
            tasks += DownloadTask(listOf("$RESOURCES_URL/$sub/$hash"), File(Paths.assets, "objects/$sub/$hash"), hash, obj.optLong("size", -1))
        }
        Http.downloadAll(tasks, "에셋", concurrency = 24, quick = quick, onProgress = onProgress)
        return id
    }

    private suspend fun installLogging(version: JSONObject): String? {
        val lc = version.optJSONObject("logging")?.optJSONObject("client") ?: return null
        val file = lc.optJSONObject("file") ?: return null
        val dest = File(Paths.assets, "log_configs/${file.getString("id")}")
        Http.download(DownloadTask(listOf(file.getString("url")), dest, file.optString("sha1").ifEmpty { null }))
        return lc.getString("argument").replace("\${path}", dest.absolutePath)
    }

    /** 전체 설치. 한 번 전체 검증을 통과하면 표시 파일을 남기고, 다음부터는 크기만 비교해 빨리 시작 */
    suspend fun install(version: JSONObject, verify: Boolean = false, onProgress: (Progress) -> Unit): InstallResult {
        val marker = File(Paths.versionDir(version.getString("id")), ".damoon-verified")
        val quick = !verify && marker.isFile
        onProgress(Progress("클라이언트", 0, 1))
        val clientJar = installClientJar(version)
        val plan = planLibraries(version)
        Http.downloadAll(plan.tasks, "라이브러리", concurrency = 12, quick = quick, onProgress = onProgress)
        val index = installAssets(version, quick, onProgress)
        val logging = installLogging(version)
        marker.parentFile?.mkdirs()
        marker.writeText(System.currentTimeMillis().toString())
        return InstallResult(clientJar, plan.classpath + clientJar, Paths.assets, index, logging)
    }

    /** 새 인스턴스의 첫 options.txt (휴대폰에 맞춘 가벼운 설정). 이미 있으면 건드리지 않음 */
    fun writeDefaultOptions(gameDir: File, mc: String) {
        val file = File(gameDir, "options.txt")
        if (file.exists()) return
        val lines = mutableListOf(
            "lang:ko_kr",
            "renderDistance:6",
            "maxFps:60",
            "enableVsync:true",
            "entityShadows:false",
            "mipmapLevels:0",
            "biomeBlendRadius:0",
            "particles:1",
            "pauseOnLostFocus:true",
            "autoJump:true",   // 터치 조작에서는 자동 점프가 편함
        )
        // 1.19 부터는 문자열 값이 따옴표로 저장됨
        lines += if (Versions.compare(mc, "1.19") >= 0) "renderClouds:\"false\"" else "renderClouds:false"
        if (Versions.compare(mc, "1.18") >= 0) lines += "simulationDistance:5"
        if (Versions.compare(mc, "1.19") >= 0) lines += "onboardAccessibility:false"
        gameDir.mkdirs()
        file.writeText(lines.joinToString("\n") + "\n")
    }
}
