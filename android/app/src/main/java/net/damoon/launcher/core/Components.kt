package net.damoon.launcher.core

import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File

/** 자바 런타임 정보 (앱 안 assets/runtimes/index.json 에서 읽음) */
data class RuntimeInfo(
    val name: String,
    val major: Int,
    val file: String,
    val home: String,
    val libs: String,
) {
    val dir get() = File(Paths.runtimes, name)
    val javaHome get() = File(dir, home)
    val libDir get() = File(dir, libs)
}

/** 렌더러(데스크톱 OpenGL → 안드로이드 GLES 변환기) */
enum class Renderer(val id: String, val label: String, val lib: String?, val glesMajor: Int) {
    AUTO("auto", "자동 선택", null, 2),
    GL4ES("gl4es", "GL4ES (1.13 ~ 1.16 권장)", "libgl4es.so", 2),
    MOBILEGLUES("mobileglues", "MobileGlues (1.17 이상)", "libmobileglues.so", 3),
    CUSTOM("custom", "직접 넣은 렌더러 파일", null, 3);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/**
 * 앱에 포함된 외부 부품 관리
 *  - 자바 런타임: assets/runtimes/<이름>.tar.xz → 내부 저장소에 압축 해제
 *  - LWJGL jar: assets/components/lwjgl 폴더의 jar → 내부 저장소로 복사
 *  - 네이티브(.so): APK 의 네이티브 라이브러리 폴더 (LWJGL, 렌더러, 소리)
 */
object Components {
    private val appStamp: String by lazy {
        val pm = Paths.context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(Paths.context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(Paths.context.packageName, 0)
        }
        "${info.lastUpdateTime}"
    }

    fun runtimes(): List<RuntimeInfo> = runCatching {
        val text = Paths.context.assets.open("runtimes/index.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).getJSONArray("runtimes")
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RuntimeInfo(o.getString("name"), o.getInt("major"), o.getString("file"), o.optString("home", "jre"), o.optString("libs", "deps"))
        }.sortedBy { it.major }
    }.getOrDefault(emptyList())

    /** 필요한 자바 버전 이상인 런타임 중 가장 낮은 것 (Java 8 용 버전도 17 로 실행) */
    fun pickRuntime(requiredMajor: Int): RuntimeInfo? {
        val list = runtimes()
        return list.firstOrNull { it.major >= maxOf(requiredMajor, 17) } ?: list.lastOrNull()
    }

    fun ensureRuntime(rt: RuntimeInfo, onProgress: (Progress) -> Unit) {
        val marker = File(rt.dir, ".installed")
        if (marker.isFile && marker.readText() == appStamp && rt.javaHome.isDirectory) return
        rt.dir.deleteRecursively()
        rt.dir.mkdirs()
        var count = 0
        onProgress(Progress("자바 ${rt.major} 런타임 설치", 0, 0))
        Paths.context.assets.open("runtimes/${rt.file}").use { input ->
            TarXz.extract(input, rt.dir) {
                count++
                if (count % 25 == 0) onProgress(Progress("자바 ${rt.major} 런타임 설치", count, 0))
            }
        }
        marker.writeText(appStamp)
    }

    val lwjglDir get() = File(Paths.components, "lwjgl")

    /** 앱에 넣어 둔 LWJGL jar 목록 (필요하면 내부 저장소로 복사) */
    fun ensureLwjgl(): List<File> {
        val marker = File(lwjglDir, ".installed")
        val names = Paths.context.assets.list("components/lwjgl")?.filter { it.endsWith(".jar") }.orEmpty()
        if (!(marker.isFile && marker.readText() == appStamp)) {
            lwjglDir.deleteRecursively()
            lwjglDir.mkdirs()
            for (n in names) {
                Paths.context.assets.open("components/lwjgl/$n").use { input ->
                    File(lwjglDir, n).outputStream().use { input.copyTo(it) }
                }
            }
            marker.writeText(appStamp)
        }
        return names.map { File(lwjglDir, it) }
    }

    fun nativeLib(name: String) = File(Paths.nativeLibDir, name)
    fun hasNative(name: String) = nativeLib(name).isFile

    val customRendererFile get() = File(Paths.components, "renderer/libcustom_renderer.so")

    fun rendererAvailable(r: Renderer) = when (r) {
        Renderer.AUTO -> true
        Renderer.CUSTOM -> customRendererFile.isFile
        else -> hasNative(r.lib!!)
    }

    /** 실제로 쓸 렌더러 결정. 1.17 부터는 OpenGL 3.2 가 필요해서 GL4ES 로는 실행되지 않음 */
    fun resolveRenderer(choice: Renderer, mc: String): Renderer {
        if (choice != Renderer.AUTO && rendererAvailable(choice)) return choice
        val modern = Versions.compare(mc, "1.17") >= 0
        val order = if (modern) listOf(Renderer.MOBILEGLUES, Renderer.CUSTOM, Renderer.GL4ES) else listOf(Renderer.GL4ES, Renderer.MOBILEGLUES, Renderer.CUSTOM)
        return order.firstOrNull { rendererAvailable(it) } ?: Renderer.GL4ES
    }

    fun rendererLibPath(r: Renderer): String? = when (r) {
        Renderer.CUSTOM -> customRendererFile.absolutePath
        Renderer.AUTO -> null
        else -> nativeLib(r.lib!!).absolutePath
    }

    /** 부품 상태 요약 (설정 화면 표시용) */
    data class Status(val name: String, val ok: Boolean, val detail: String)

    fun status(): List<Status> {
        val rts = runtimes()
        return listOf(
            Status("자바 런타임", rts.isNotEmpty(), if (rts.isEmpty()) "포함되지 않음" else rts.joinToString { "자바 ${it.major}" }),
            Status("LWJGL (게임 라이브러리)", hasNative("liblwjgl.so") && Paths.context.assets.list("components/lwjgl")?.isNotEmpty() == true,
                if (hasNative("liblwjgl.so")) "안드로이드용 포함" else "네이티브 파일 없음"),
            Status("GL4ES 렌더러", hasNative("libgl4es.so"), if (hasNative("libgl4es.so")) "포함" else "없음"),
            Status("MobileGlues 렌더러", hasNative("libmobileglues.so"), if (hasNative("libmobileglues.so")) "포함" else "없음 (1.17 이상 실행에 필요)"),
            Status("글꼴 (FreeType)", hasNative("libfreetype.so"), if (hasNative("libfreetype.so")) "포함" else "없음 (1.21 이상 일부 버전에 필요)"),
            Status("소리 (OpenAL)", hasNative("libopenal.so"), if (hasNative("libopenal.so")) "포함" else "없음 (소리 없이 실행)"),
        )
    }
}
