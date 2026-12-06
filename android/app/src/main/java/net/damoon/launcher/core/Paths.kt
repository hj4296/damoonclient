package net.damoon.launcher.core

import android.content.Context
import java.io.File

/**
 * 데이터 폴더 구조
 *  - 게임 파일(버전, 라이브러리, 에셋, 인스턴스): 외부 앱 폴더 (파일 관리자로 mods·saves 접근 가능)
 *      Android/data/net.damoon.launcher/files/
 *  - 자바 런타임·부품·로그: 내부 앱 폴더 (네이티브 코드를 불러와야 하므로 외부 저장소 불가)
 */
object Paths {
    lateinit var context: Context
        private set

    lateinit var gameRoot: File
        private set
    lateinit var internal: File
        private set

    fun init(ctx: Context) {
        context = ctx.applicationContext
        internal = ctx.filesDir
        gameRoot = ctx.getExternalFilesDir(null) ?: File(ctx.filesDir, "game")
        listOf(versions, libraries, assets, instances, runtimes, components, logs, cache).forEach { it.mkdirs() }
    }

    val versions get() = File(gameRoot, "versions")
    val libraries get() = File(gameRoot, "libraries")
    val assets get() = File(gameRoot, "assets")
    val instances get() = File(gameRoot, "instances")

    val runtimes get() = File(internal, "runtimes")
    val components get() = File(internal, "components")
    val logs get() = File(internal, "logs")
    val cache get() = File(context.cacheDir, "damoon")
    val accountsFile get() = File(internal, "accounts.json")
    val launchSpecFile get() = File(internal, "launch.json")
    val gameLogFile get() = File(logs, "latest.log")
    val exitCodeFile get() = File(logs, "exit_code")

    val nativeLibDir: String get() = context.applicationInfo.nativeLibraryDir

    fun versionDir(id: String) = File(versions, id)
    fun versionJson(id: String) = File(versionDir(id), "$id.json")
    fun versionJar(id: String) = File(versionDir(id), "$id.jar")
    fun instanceDir(id: String) = File(instances, id)

    /** "group:artifact:version[:classifier][@ext]" → 상대 경로 */
    fun mavenPath(name: String): String {
        var ext = "jar"
        var n = name
        val at = n.indexOf('@')
        if (at >= 0) {
            ext = n.substring(at + 1)
            n = n.substring(0, at)
        }
        val parts = n.split(":")
        val group = parts[0]
        val artifact = parts[1]
        val version = parts[2]
        val classifier = parts.getOrNull(3)
        val file = "$artifact-$version${if (classifier != null) "-$classifier" else ""}.$ext"
        return (group.split(".") + listOf(artifact, version, file)).joinToString("/")
    }
}
