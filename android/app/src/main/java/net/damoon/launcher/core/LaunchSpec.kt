package net.damoon.launcher.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 런처(메인 프로세스) → 게임 화면(:game 프로세스)으로 넘기는 실행 정보 */
data class LaunchSpec(
    val javaHome: String,
    val preload: List<String>,
    val linkerPath: String,
    val env: Map<String, String>,
    val jvmArgs: List<String>,
    val mainClass: String,
    val gameArgs: List<String>,
    val workDir: String,
    val rendererLib: String?,
    val glesMajor: Int,
    val renderScale: Float,
    val mcVersion: String,
    val title: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("javaHome", javaHome)
        .put("preload", JSONArray(preload))
        .put("linkerPath", linkerPath)
        .put("env", JSONObject(env as Map<*, *>))
        .put("jvmArgs", JSONArray(jvmArgs))
        .put("mainClass", mainClass)
        .put("gameArgs", JSONArray(gameArgs))
        .put("workDir", workDir)
        .put("rendererLib", rendererLib ?: "")
        .put("glesMajor", glesMajor)
        .put("renderScale", renderScale.toDouble())
        .put("mcVersion", mcVersion)
        .put("title", title)

    fun write(file: File) {
        file.parentFile?.mkdirs()
        file.writeText(toJson().toString())
    }

    companion object {
        private fun JSONArray.strings() = (0 until length()).map { getString(it) }

        fun read(file: File): LaunchSpec {
            val j = JSONObject(file.readText())
            val env = j.getJSONObject("env")
            return LaunchSpec(
                javaHome = j.getString("javaHome"),
                preload = j.getJSONArray("preload").strings(),
                linkerPath = j.getString("linkerPath"),
                env = env.keys().asSequence().associateWith { env.getString(it) },
                jvmArgs = j.getJSONArray("jvmArgs").strings(),
                mainClass = j.getString("mainClass"),
                gameArgs = j.getJSONArray("gameArgs").strings(),
                workDir = j.getString("workDir"),
                rendererLib = j.optString("rendererLib").ifEmpty { null },
                glesMajor = j.optInt("glesMajor", 2),
                renderScale = j.optDouble("renderScale", 0.7).toFloat(),
                mcVersion = j.optString("mcVersion"),
                title = j.optString("title"),
            )
        }
    }
}
