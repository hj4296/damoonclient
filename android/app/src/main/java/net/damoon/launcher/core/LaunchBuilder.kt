package net.damoon.launcher.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 실행 준비: 버전 설치 → 자바 런타임·LWJGL 준비 → 실행 인자 생성
 * 결과(LaunchSpec)는 게임 화면 프로세스가 읽어서 그대로 실행함
 */
object LaunchBuilder {

    private fun substitute(s: String, vars: Map<String, String>): String =
        Regex("\\$\\{([a-zA-Z_]+)\\}").replace(s) { m -> vars[m.groupValues[1]] ?: m.value }

    /** 새 형식(arguments.game/jvm) 항목을 규칙에 따라 평탄화 */
    private fun flatten(list: JSONArray?, features: Map<String, Boolean>): List<String> {
        val out = mutableListOf<String>()
        if (list == null) return out
        for (i in 0 until list.length()) {
            when (val a = list.get(i)) {
                is String -> out += a
                is JSONObject -> if (Rules.allowed(a.optJSONArray("rules"), features)) {
                    when (val v = a.get("value")) {
                        is JSONArray -> for (k in 0 until v.length()) out += v.getString(k)
                        else -> out += v.toString()
                    }
                }
            }
        }
        return out
    }

    /**
     * java 실행 파일용 인자를 JNI_CreateJavaVM 옵션으로 바꿈
     * (-cp → -Djava.class.path, --add-opens X → --add-opens=X 등. java 런처가 하던 일)
     */
    fun toVmOptions(args: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        val joinWithEquals = setOf("--add-opens", "--add-exports", "--add-reads", "--add-modules", "--patch-module",
            "--limit-modules", "--enable-native-access")
        while (i < args.size) {
            val a = args[i]
            val next = args.getOrNull(i + 1)
            when {
                (a == "-cp" || a == "-classpath" || a == "--class-path") && next != null -> { out += "-Djava.class.path=$next"; i++ }
                (a == "-p" || a == "--module-path") && next != null -> { out += "-Djdk.module.path=$next"; i++ }
                a == "--upgrade-module-path" && next != null -> { out += "-Djdk.module.upgrade.path=$next"; i++ }
                a in joinWithEquals && next != null -> { out += "$a=$next"; i++ }
                a == "-XstartOnFirstThread" -> {}   // macOS 전용
                else -> out += a
            }
            i++
        }
        return out
    }

    class Prepared(val spec: LaunchSpec, val instance: Instance)

    suspend fun prepare(
        inst0: Instance,
        account: Account,
        verify: Boolean,
        onProgress: (Progress) -> Unit,
    ): Prepared {
        var inst = inst0
        // 오프라인 계정: 멀티플레이 차단 옵션(--disableMultiplayer)이 있는 1.16 이상만 실행
        val offline = account.offline
        if (offline && !supportsDisableMultiplayer(inst.mc)) {
            throw IllegalStateException("오프라인 계정은 1.16 이상 버전에서만 실행할 수 있어요. 그 아래 버전은 Microsoft 계정으로 로그인하세요.")
        }
        // 1) 로더 프로필 설치
        if (inst.versionId == null || !Paths.versionJson(inst.versionId!!).isFile && inst.loader != Loader.VANILLA) {
            onProgress(Progress("${inst.loader.label} 설치", 0, 1))
            val vid = Loaders.install(inst.loader, inst.mc, inst.loaderVersion)
            inst = Instances.update(inst.copy(versionId = vid))
        }
        val versionId = inst.versionId ?: inst.mc

        // 2) 게임 파일
        val version = Versions.resolve(versionId)
        val install = Installer.install(version, verify, onProgress)

        // 3) 자바 런타임
        val major = Versions.javaMajor(version)
        val runtime = Components.pickRuntime(major)
            ?: throw IllegalStateException("앱에 자바 런타임이 들어 있지 않습니다. 자동 빌드로 만든 설치 파일을 사용하세요.")
        Components.ensureRuntime(runtime, onProgress)

        // 4) 안드로이드용 LWJGL
        val lwjgl = Components.ensureLwjgl()
        if (lwjgl.isEmpty()) throw IllegalStateException("앱에 LWJGL 이 들어 있지 않습니다.")

        // 5) 렌더러
        val renderer = Components.resolveRenderer(inst.renderer, inst.mc)
        val rendererLib = Components.rendererLibPath(renderer)

        val gameDir = inst.dir.apply { mkdirs() }
        File(gameDir, "mods").mkdirs()

        val playUuid = if (offline) Accounts.offlineUuid(account.name, if (Skins.hasCustom) Settings.skinSlim else null) else account.uuid
        Skins.applyToInstance(gameDir, install.clientJar, enabled = offline)
        val nativeDir = Paths.nativeLibDir
        val classpath = (lwjgl + install.classpath).joinToString(":") { it.absolutePath }

        val features = mapOf("has_custom_resolution" to false, "is_demo_user" to false)
        val vars = mapOf(
            "auth_player_name" to account.name,
            "version_name" to version.getString("id"),
            "game_directory" to gameDir.absolutePath,
            "assets_root" to install.assetsRoot.absolutePath,
            "game_assets" to install.assetsRoot.absolutePath,
            "assets_index_name" to install.assetsIndex,
            "auth_uuid" to playUuid,
            "auth_access_token" to (if (offline) "0" else account.accessToken ?: "0"),
            "auth_session" to (if (offline) "-" else "token:${account.accessToken}:${account.uuid}"),
            "auth_xuid" to (if (offline) "0" else account.xuid),
            "clientid" to (if (offline) "" else Settings.clientId),
            "user_type" to (if (offline) "legacy" else "msa"),
            "user_properties" to "{}",
            "version_type" to "Damoon Android",
            "natives_directory" to nativeDir,
            "launcher_name" to "damoon-android",
            "launcher_version" to "0.1.0",
            "classpath" to classpath,
            "classpath_separator" to ":",
            "library_directory" to Paths.libraries.absolutePath,
            "resolution_width" to "854",
            "resolution_height" to "480",
            "quickPlayPath" to File(gameDir, "quickPlay/log.json").absolutePath,
        )

        val tmp = File(Paths.cache, "tmp").apply { mkdirs() }
        val jvm = mutableListOf(
            "-Xms${minOf(inst.memoryMb, 512)}M",
            "-Xmx${inst.memoryMb}M",
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=50",
            "-XX:-UsePerfData",   // /tmp 에 성능 기록 파일을 만들지 않음 (안드로이드에는 /tmp 가 없음)
            "-XX:ErrorFile=${gameDir.absolutePath}/hs_err_pid%p.log",
            "-Djava.io.tmpdir=${tmp.absolutePath}",
            "-Duser.home=${Paths.gameRoot.absolutePath}",
            "-Djava.awt.headless=true",
            "-Dfile.encoding=UTF-8",
            "-Dlog4j2.formatMsgNoLookups=true",
            // LWJGL: 안드로이드용 네이티브와 다문 GLFW 구현 사용
            "-Dorg.lwjgl.librarypath=$nativeDir",
            "-Dorg.lwjgl.glfw.libname=$nativeDir/libdamoon.so",
            "-Dorg.lwjgl.opengl.libname=${rendererLib ?: "libGLESv2.so"}",
            "-Dorg.lwjgl.opengles.libname=libGLESv2.so",
            "-Dorg.lwjgl.egl.libname=libEGL.so",
            "-Dorg.lwjgl.openal.libname=$nativeDir/libopenal.so",
            "-Dorg.lwjgl.freetype.libname=$nativeDir/libfreetype.so",
            "-Dorg.lwjgl.system.allocator=system",
            "-Dorg.lwjgl.util.NoChecks=true",
            // 모드 로더가 별도 창을 띄우지 않게
            "-Dfml.earlyprogresswindow=false",
            "-Dloader.disable_forked_guis=true",
        )
        install.loggingArg?.let { jvm += it }

        val jsonJvm = version.optJSONObject("arguments")?.optJSONArray("jvm")
        if (jsonJvm != null && jsonJvm.length() > 0) {
            jvm += flatten(jsonJvm, features).map { substitute(it, vars) }
        } else {
            jvm += listOf("-Djava.library.path=$nativeDir", "-cp", classpath)
        }
        jvm += inst.jvmArgs.split(Regex("\\s+")).filter { it.isNotBlank() }

        val game = (version.optJSONObject("arguments")?.optJSONArray("game")?.let { flatten(it, features).map { a -> substitute(a, vars) } }
            ?: version.optString("minecraftArguments").split(" ").filter { it.isNotBlank() }.map { substitute(it, vars) }).toMutableList()
        if (offline) game += "--disableMultiplayer"   // 멀티플레이·렐름 버튼을 막음

        // 자바 런타임이 필요로 하는 라이브러리 (런타임 폴더의 deps + 자바 기본 라이브러리)
        val javaHome = runtime.javaHome
        val preload = buildList {
            runtime.libDir.listFiles()?.filter { it.name.contains(".so") }?.sortedBy { it.name }?.forEach { add(it.absolutePath) }
            val lib = File(javaHome, "lib")
            listOf("server/libjvm.so", "libjli.so", "libjimage.so", "libjava.so", "libverify.so", "libzip.so", "libnet.so", "libnio.so",
                "libextnet.so", "libprefs.so", "libmanagement.so", "libmanagement_ext.so")
                .map { File(lib, it) }.filter { it.isFile }.forEach { add(it.absolutePath) }
        }
        val linkerPath = listOf(runtime.libDir, File(javaHome, "lib"), File(javaHome, "lib/server")).joinToString(":") { it.absolutePath } + ":$nativeDir"

        val env = mutableMapOf(
            "JAVA_HOME" to javaHome.absolutePath,
            "HOME" to Paths.gameRoot.absolutePath,
            "TMPDIR" to tmp.absolutePath,
            "LIBGL_ES" to renderer.glesMajor.toString(),
            "LIBGL_MIPMAP" to "3",
            "LIBGL_NORMALIZE" to "1",
            "LIBGL_NOINTOVLHACK" to "1",
            "LIBGL_NOERROR" to "1",
            "LIBGL_GL" to "21",
            // MobileGlues: 설정·로그 폴더
            "MG_DIR_PATH" to File(Paths.gameRoot, "MobileGlues").apply { mkdirs() }.absolutePath,
        )

        val spec = LaunchSpec(
            javaHome = javaHome.absolutePath,
            preload = preload,
            linkerPath = linkerPath,
            env = env,
            jvmArgs = toVmOptions(jvm),
            mainClass = version.getString("mainClass"),
            gameArgs = game,
            workDir = gameDir.absolutePath,
            rendererLib = rendererLib,
            glesMajor = if (renderer == Renderer.AUTO) 2 else renderer.glesMajor,
            renderScale = Settings.renderScale,
            mcVersion = inst.mc,
            title = inst.name,
        )
        inst = Instances.update(inst.copy(lastPlayed = System.currentTimeMillis()))
        return Prepared(spec, inst)
    }

    /** 1.16 부터 게임에 --disableMultiplayer 옵션이 있음. 스냅샷 등은 출시 시점으로 판단 */
    private suspend fun supportsDisableMultiplayer(mc: String): Boolean {
        if (Regex("^\\d+\\.\\d+(\\.\\d+)?$").matches(mc)) return Versions.compare(mc, "1.16") >= 0
        val released = runCatching { Versions.ensureVanillaJson(mc).optString("releaseTime") }.getOrDefault("")
        return released >= "2020-06-23"
    }

    /** 로그에 토큰이 보이지 않게 가림 */
    fun redact(args: List<String>): List<String> = args.mapIndexed { i, a ->
        if (i > 0 && (args[i - 1] == "--accessToken" || args[i - 1] == "--session")) "********" else a
    }
}
