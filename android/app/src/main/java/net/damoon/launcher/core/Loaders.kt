package net.damoon.launcher.core

import java.net.URLEncoder

/** 모드 로더: Fabric / Quilt (같은 메타 API 형식). 프로필 JSON 을 versions/<id>/<id>.json 으로 저장 */
enum class Loader(val id: String, val label: String, val meta: String?) {
    VANILLA("vanilla", "바닐라", null),
    FABRIC("fabric", "Fabric", "https://meta.fabricmc.net/v2"),
    QUILT("quilt", "Quilt", "https://meta.quiltmc.org/v3");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: VANILLA
    }
}

object Loaders {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** 해당 MC 버전의 로더 버전 목록 (안정 버전이 앞) */
    suspend fun versions(loader: Loader, mc: String): List<String> {
        val meta = loader.meta ?: return listOf(mc)
        val arr = Http.getJsonArray("$meta/versions/loader/${enc(mc)}")
        val stable = mutableListOf<String>()
        val others = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val l = arr.getJSONObject(i).getJSONObject("loader")
            val v = l.getString("version")
            if (l.optBoolean("stable", true) && !Regex("beta|pre", RegexOption.IGNORE_CASE).containsMatchIn(v)) stable += v else others += v
        }
        return stable + others
    }

    /** 프로필 설치 후 실행할 버전 ID 반환 */
    suspend fun install(loader: Loader, mc: String, loaderVersion: String?): String {
        val meta = loader.meta ?: return mc
        val lv = loaderVersion ?: versions(loader, mc).firstOrNull()
            ?: throw IllegalStateException("${loader.label} 는 $mc 를 지원하지 않습니다.")
        val profile = Http.getJson("$meta/versions/loader/${enc(mc)}/${enc(lv)}/profile/json")
        val id = profile.getString("id")
        Paths.versionDir(id).mkdirs()
        Paths.versionJson(id).writeText(profile.toString(2))
        return id
    }
}
