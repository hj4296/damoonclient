package net.damoon.launcher.core

import org.json.JSONObject
import java.io.File

/** 인스턴스: 버전 + 로더 + 개별 설정. 인스턴스마다 mods·saves·options 가 분리됨 */
data class Instance(
    val id: String,
    val name: String,
    val mc: String,
    val loader: Loader = Loader.VANILLA,
    val loaderVersion: String? = null,
    val versionId: String? = null,
    val memoryMb: Int = 2048,
    val renderer: Renderer = Renderer.AUTO,
    val jvmArgs: String = "",
    val created: Long = System.currentTimeMillis(),
    val lastPlayed: Long = 0,
) {
    val dir get() = Paths.instanceDir(id)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("mc", mc)
        .put("loader", loader.id).put("loaderVersion", loaderVersion ?: "")
        .put("versionId", versionId ?: "").put("memoryMb", memoryMb)
        .put("renderer", renderer.id).put("jvmArgs", jvmArgs)
        .put("created", created).put("lastPlayed", lastPlayed)

    companion object {
        fun fromJson(j: JSONObject) = Instance(
            id = j.getString("id"),
            name = j.getString("name"),
            mc = j.getString("mc"),
            loader = Loader.of(j.optString("loader")),
            loaderVersion = j.optString("loaderVersion").ifEmpty { null },
            versionId = j.optString("versionId").ifEmpty { null },
            memoryMb = j.optInt("memoryMb", 2048),
            renderer = Renderer.of(j.optString("renderer")),
            jvmArgs = j.optString("jvmArgs"),
            created = j.optLong("created"),
            lastPlayed = j.optLong("lastPlayed"),
        )
    }
}

object Instances {
    private fun file(id: String) = File(Paths.instanceDir(id), "instance.json")

    fun list(): List<Instance> = (Paths.instances.listFiles() ?: emptyArray())
        .mapNotNull { d -> runCatching { Instance.fromJson(JSONObject(File(d, "instance.json").readText())) }.getOrNull() }
        .sortedByDescending { maxOf(it.lastPlayed, it.created) }

    fun save(inst: Instance): Instance {
        inst.dir.mkdirs()
        file(inst.id).writeText(inst.toJson().toString(2))
        return inst
    }

    private fun slug(s: String): String {
        val r = s.lowercase().replace(Regex("[^a-z0-9가-힣._-]+"), "-").trim('-')
        return r.ifEmpty { "instance" }
    }

    fun create(name: String, mc: String, loader: Loader, memoryMb: Int, renderer: Renderer): Instance {
        var id = slug(name.ifBlank { "$mc-${loader.id}" })
        while (Paths.instanceDir(id).exists()) id += "-2"
        val inst = Instance(
            id = id,
            name = name.ifBlank { "$mc ${loader.label}" },
            mc = mc,
            loader = loader,
            versionId = if (loader == Loader.VANILLA) mc else null,
            memoryMb = memoryMb,
            renderer = renderer,
        )
        save(inst)
        Installer.writeDefaultOptions(inst.dir, mc)
        return inst
    }

    fun update(inst: Instance): Instance = save(inst)

    fun delete(id: String) {
        Paths.instanceDir(id).deleteRecursively()
    }
}
