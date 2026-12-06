package net.damoon.launcher.core

import org.json.JSONArray
import org.json.JSONObject

/** Mojang 버전 JSON 의 "rules" 평가. 안드로이드는 리눅스로 취급 */
object Rules {
    const val OS_NAME = "linux"
    val ARCH: String = System.getProperty("os.arch") ?: "aarch64"

    private fun matches(rule: JSONObject, features: Map<String, Boolean>): Boolean {
        rule.optJSONObject("os")?.let { os ->
            val name = os.optString("name")
            if (name.isNotEmpty() && name != OS_NAME) return false
            val arch = os.optString("arch")
            // Mojang 규칙의 arch 는 "x86"(32비트) 만 쓰임 → 64비트 안드로이드는 해당 없음
            if (arch.isNotEmpty() && arch != ARCH) return false
        }
        rule.optJSONObject("features")?.let { f ->
            for (k in f.keys()) if ((features[k] ?: false) != f.getBoolean(k)) return false
        }
        return true
    }

    /** rules 가 없으면 허용, 있으면 마지막으로 일치한 규칙을 따름 */
    fun allowed(rules: JSONArray?, features: Map<String, Boolean> = emptyMap()): Boolean {
        if (rules == null || rules.length() == 0) return true
        var result = false
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (matches(r, features)) result = r.optString("action") == "allow"
        }
        return result
    }
}
