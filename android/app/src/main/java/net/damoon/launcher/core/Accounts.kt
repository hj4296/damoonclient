package net.damoon.launcher.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.coroutineContext

data class Account(
    val uuid: String,
    val name: String,
    val accessToken: String? = null,
    val expiresAt: Long = 0,
    val refreshToken: String? = null,
    val xuid: String = "0",
    val skin: String? = null,
)

data class DeviceCode(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val interval: Int,
    val expiresIn: Int,
)

class AuthException(message: String) : Exception(message)

/**
 * Microsoft 계정 로그인 (기기 코드 방식) → Xbox Live → XSTS → Minecraft
 * 데스크톱 다문 클라이언트와 같은 방식이며, 직접 등록한 Azure 앱 Client ID 가 필요합니다.
 * 리프레시 토큰은 안드로이드 키스토어 키로 암호화해서 저장합니다.
 */
object Accounts {
    private const val MS = "https://login.microsoftonline.com/consumers/oauth2/v2.0"
    private const val SCOPE = "XboxLive.signin offline_access"

    private val XSTS_ERRORS = mapOf(
        2148916233L to "이 Microsoft 계정에는 Xbox 프로필이 없습니다. minecraft.net 에서 먼저 로그인하세요.",
        2148916235L to "이 국가/지역에서는 Xbox Live 를 사용할 수 없습니다.",
        2148916236L to "성인 인증이 필요한 계정입니다 (Xbox 페이지에서 확인).",
        2148916237L to "성인 인증이 필요한 계정입니다 (Xbox 페이지에서 확인).",
        2148916238L to "미성년자 계정입니다. 보호자가 가족 그룹에 추가해야 합니다.",
    )

    suspend fun startDeviceLogin(clientId: String): DeviceCode {
        if (clientId.isBlank()) throw AuthException("Microsoft Client ID 가 설정되지 않았습니다. 설정에서 입력하세요.")
        val r = Http.postForm("$MS/devicecode", mapOf("client_id" to clientId, "scope" to SCOPE))
        val j = r.json()
        if (!r.ok) throw AuthException(j.optString("error_description").ifEmpty { "기기 코드 요청 실패 (${r.code})" })
        return DeviceCode(j.getString("user_code"), j.getString("device_code"), j.getString("verification_uri"), j.optInt("interval", 5), j.optInt("expires_in", 900))
    }

    /** 사용자가 브라우저에서 승인할 때까지 기다린 뒤 Minecraft 계정까지 로그인 */
    suspend fun pollDeviceLogin(clientId: String, dc: DeviceCode): Account {
        val deadline = System.currentTimeMillis() + dc.expiresIn * 1000L
        var interval = dc.interval * 1000L
        while (System.currentTimeMillis() < deadline) {
            coroutineContext.ensureActive()
            delay(interval)
            val r = Http.postForm("$MS/token", mapOf(
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                "client_id" to clientId,
                "device_code" to dc.deviceCode,
            ))
            val j = r.json()
            if (r.ok) {
                val mc = msToMinecraft(j.getString("access_token"))
                return mc.copy(refreshToken = j.optString("refresh_token").ifEmpty { null })
            }
            when (j.optString("error")) {
                "authorization_pending" -> continue
                "slow_down" -> interval += 5000
                else -> throw AuthException(j.optString("error_description").ifEmpty { "로그인 실패" })
            }
        }
        throw AuthException("코드가 만료되었습니다. 다시 시도하세요.")
    }

    private suspend fun msToMinecraft(msToken: String): Account {
        val xbl = Http.postJson("https://user.auth.xboxlive.com/user/authenticate", JSONObject()
            .put("Properties", JSONObject().put("AuthMethod", "RPS").put("SiteName", "user.auth.xboxlive.com").put("RpsTicket", "d=$msToken"))
            .put("RelyingParty", "http://auth.xboxlive.com").put("TokenType", "JWT"))
        if (!xbl.ok) throw AuthException("Xbox Live 인증 실패 (${xbl.code})")
        val xblJson = xbl.json()
        val uhs = xblJson.getJSONObject("DisplayClaims").getJSONArray("xui").getJSONObject(0).getString("uhs")

        val xsts = Http.postJson("https://xsts.auth.xboxlive.com/xsts/authorize", JSONObject()
            .put("Properties", JSONObject().put("SandboxId", "RETAIL").put("UserTokens", JSONArray().put(xblJson.getString("Token"))))
            .put("RelyingParty", "rp://api.minecraftservices.com/").put("TokenType", "JWT"))
        val xstsJson = xsts.json()
        if (!xsts.ok) throw AuthException(XSTS_ERRORS[xstsJson.optLong("XErr")] ?: "XSTS 인증 실패 (${xsts.code})")
        val xuid = xstsJson.optJSONObject("DisplayClaims")?.optJSONArray("xui")?.optJSONObject(0)?.optString("xid")?.ifEmpty { null } ?: "0"

        val mc = Http.postJson("https://api.minecraftservices.com/authentication/login_with_xbox",
            JSONObject().put("identityToken", "XBL3.0 x=$uhs;${xstsJson.getString("Token")}"))
        if (!mc.ok) throw AuthException("Minecraft 서비스 인증 실패 (Client ID 가 Minecraft API 사용 승인을 받았는지 확인하세요)")
        val mcJson = mc.json()
        val token = mcJson.getString("access_token")

        val profile = try {
            Http.getJson("https://api.minecraftservices.com/minecraft/profile", mapOf("Authorization" to "Bearer $token"))
        } catch (e: HttpException) {
            if (e.code == 404) throw AuthException("이 계정은 Minecraft: Java Edition 을 보유하고 있지 않습니다.")
            throw AuthException("프로필 조회 실패 (${e.code})")
        }
        var skin: String? = null
        profile.optJSONArray("skins")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                if (s.optString("state") == "ACTIVE") skin = s.optString("url")
            }
        }
        return Account(
            uuid = profile.getString("id"),
            name = profile.getString("name"),
            accessToken = token,
            expiresAt = System.currentTimeMillis() + mcJson.optLong("expires_in", 86400) * 1000,
            xuid = xuid,
            skin = skin,
        )
    }

    /** 실행 직전: 토큰이 만료됐으면 갱신 */
    suspend fun ensureFresh(account: Account, clientId: String): Account {
        if (account.accessToken != null && account.expiresAt > System.currentTimeMillis() + 60_000) return account
        val rt = account.refreshToken ?: throw AuthException("세션이 만료되었습니다. 계정을 다시 추가하세요.")
        val r = Http.postForm("$MS/token", mapOf("grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to rt, "scope" to SCOPE))
        if (!r.ok) throw AuthException("세션이 만료되었습니다. 계정을 다시 추가하세요.")
        val j = r.json()
        val mc = msToMinecraft(j.getString("access_token"))
        val updated = mc.copy(refreshToken = j.optString("refresh_token").ifEmpty { rt })
        upsert(updated)
        return updated
    }

    /* ---------- 저장 ---------- */

    data class Store(val accounts: List<Account>, val selected: String?)

    @Synchronized
    fun load(): Store {
        val f = Paths.accountsFile
        if (!f.isFile) return Store(emptyList(), null)
        return runCatching {
            val j = JSONObject(f.readText())
            val arr = j.getJSONArray("accounts")
            val list = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Account(
                    uuid = o.getString("uuid"),
                    name = o.getString("name"),
                    expiresAt = 0,
                    refreshToken = o.optString("refreshEnc").ifEmpty { null }?.let { enc -> runCatching { decrypt(enc) }.getOrNull() },
                    xuid = o.optString("xuid", "0"),
                    skin = o.optString("skin").ifEmpty { null },
                )
            }
            Store(list, j.optString("selected").ifEmpty { null })
        }.getOrDefault(Store(emptyList(), null))
    }

    @Synchronized
    fun save(store: Store) {
        val arr = JSONArray()
        for (a in store.accounts) {
            arr.put(JSONObject()
                .put("uuid", a.uuid).put("name", a.name).put("xuid", a.xuid).put("skin", a.skin ?: "")
                .put("refreshEnc", a.refreshToken?.let { encrypt(it) } ?: ""))
        }
        Paths.accountsFile.writeText(JSONObject().put("accounts", arr).put("selected", store.selected ?: "").toString())
    }

    // 액세스 토큰은 메모리에만 보관 (파일에는 리프레시 토큰만 암호화해서 저장)
    private val memoryTokens = HashMap<String, Pair<String, Long>>()

    @Synchronized
    fun upsert(a: Account, select: Boolean = false) {
        a.accessToken?.let { memoryTokens[a.uuid] = it to a.expiresAt }
        val s = load()
        val list = s.accounts.filter { it.uuid != a.uuid } + a
        save(Store(list, if (select || s.selected == null) a.uuid else s.selected))
    }

    @Synchronized
    fun remove(uuid: String) {
        memoryTokens.remove(uuid)
        val s = load()
        val list = s.accounts.filter { it.uuid != uuid }
        save(Store(list, if (s.selected == uuid) list.firstOrNull()?.uuid else s.selected))
    }

    @Synchronized
    fun select(uuid: String) {
        val s = load()
        save(Store(s.accounts, uuid))
    }

    @Synchronized
    fun selected(): Account? {
        val s = load()
        val a = s.accounts.firstOrNull { it.uuid == s.selected } ?: s.accounts.firstOrNull() ?: return null
        val t = memoryTokens[a.uuid]
        return if (t != null) a.copy(accessToken = t.first, expiresAt = t.second) else a
    }

    /* ---------- 키스토어 암호화 ---------- */

    private const val KEY_ALIAS = "damoon_accounts"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(enc: String): String {
        val raw = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}
