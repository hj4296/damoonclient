package net.damoon.launcher.core

import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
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
    /** 오프라인 계정: 인증 없이 혼자 플레이 (멀티플레이 차단) */
    val offline: Boolean = false,
)

data class DeviceCode(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val interval: Int,
    val expiresIn: Int,
)

/** 앱 안 로그인 화면용: 로그인 주소와, 돌아온 응답을 확인할 값 */
class WebLogin(val url: String, val state: String, val verifier: String)

class AuthException(message: String) : Exception(message)

/**
 * Microsoft 계정 로그인 → Xbox Live → XSTS → Minecraft
 *  - 앱 안 로그인 화면(Microsoft 로그인 페이지에 아이디·비밀번호 입력, 인증 코드 + PKCE)
 *  - 기기 코드 방식(다른 기기의 브라우저에서 코드 입력)
 * 직접 등록한 Azure 앱 Client ID 가 필요합니다. 리프레시 토큰은 안드로이드 키스토어 키로 암호화해서 저장합니다.
 * 오프라인 계정은 인증 없이 이름만으로 만들며, 실행 시 멀티플레이가 차단됩니다.
 */
object Accounts {
    private const val MS = "https://login.microsoftonline.com/consumers/oauth2/v2.0"
    private const val SCOPE = "XboxLive.signin offline_access"

    /** 로그인 후 돌아오는 주소. Azure 앱 등록 → 인증 → '모바일 및 데스크톱 애플리케이션' 에 등록해야 함 */
    const val REDIRECT_URI = "https://login.microsoftonline.com/common/oauth2/nativeclient"

    private val random = SecureRandom()

    private fun randomToken(bytes: Int): String {
        val b = ByteArray(bytes).also { random.nextBytes(it) }
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    /** 앱 안 로그인 화면에 띄울 Microsoft 로그인 주소 만들기 */
    fun startWebLogin(clientId: String): WebLogin {
        if (clientId.isBlank()) throw AuthException("Microsoft Client ID 가 설정되지 않았습니다. 설정에서 입력하세요.")
        val verifier = randomToken(48)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        val state = randomToken(16)
        val url = Uri.parse("$MS/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_mode", "query")
            .appendQueryParameter("scope", SCOPE)
            .appendQueryParameter("prompt", "select_account")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .build().toString()
        return WebLogin(url, state, verifier)
    }

    fun isRedirect(url: String) = url.startsWith(REDIRECT_URI)

    /** 로그인 화면이 돌려준 주소에서 코드를 꺼내 토큰으로 바꾸고 Minecraft 계정까지 로그인 */
    suspend fun finishWebLogin(clientId: String, login: WebLogin, redirected: String): Account {
        val uri = Uri.parse(redirected)
        uri.getQueryParameter("error")?.let { err ->
            throw AuthException(describeError(err, uri.getQueryParameter("error_description").orEmpty()))
        }
        if (uri.getQueryParameter("state") != login.state) throw AuthException("로그인 응답이 올바르지 않습니다. 다시 시도하세요.")
        val code = uri.getQueryParameter("code") ?: throw AuthException("로그인 코드를 받지 못했습니다. 다시 시도하세요.")
        val r = Http.postForm("$MS/token", mapOf(
            "client_id" to clientId,
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT_URI,
            "code_verifier" to login.verifier,
            "scope" to SCOPE,
        ))
        val j = r.json()
        if (!r.ok) throw AuthException(describeError(j.optString("error"), j.optString("error_description")))
        val mc = msToMinecraft(j.getString("access_token"))
        return mc.copy(refreshToken = j.optString("refresh_token").ifEmpty { null })
    }

    /** Microsoft 오류를 알아듣기 쉬운 안내로 */
    fun describeError(error: String, description: String): String = when {
        error == "access_denied" -> "로그인을 취소했습니다."
        "AADSTS50011" in description || "redirect_uri" in description ->
            "Azure 앱에 로그인 후 돌아올 주소가 등록되지 않았습니다. 설정 탭의 안내대로 주소를 추가하세요."
        "AADSTS7000218" in description ->
            "Azure 앱의 주소가 '웹' 플랫폼에 등록되어 있습니다. '모바일 및 데스크톱 애플리케이션' 플랫폼에 추가하세요."
        "AADSTS700016" in description || error == "unauthorized_client" ->
            "Client ID 를 찾을 수 없거나 개인 Microsoft 계정용으로 설정되지 않았습니다. 설정 탭에서 확인하세요."
        error == "invalid_grant" -> "로그인이 만료되었습니다. 다시 시도하세요."
        else -> description.substringBefore("\r").substringBefore("\n").ifEmpty { "로그인 실패 ($error)" }
    }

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

    /* ---------- 오프라인 계정 ---------- */

    private val NAME_RE = Regex("^[A-Za-z0-9_]{3,16}$")

    fun isValidOfflineName(name: String) = NAME_RE.matches(name)

    fun offlineAccount(name: String): Account {
        if (!isValidOfflineName(name)) throw AuthException("이름은 영문·숫자·밑줄(_)로 3~16자여야 합니다.")
        return Account(uuid = offlineUuid(name, null), name = name, offline = true)
    }

    /**
     * 오프라인 계정의 고유 번호(UUID). 기본은 다른 런처와 같은 "OfflinePlayer:이름" 기반.
     * slim 을 주면 그 팔 모양이 되는 번호를 고름: 마인크래프트는 스킨이 없는 플레이어의 팔 모양을 번호로 정함
     *  - 1.19.2 이하: hashCode 가 홀수면 얇은 팔
     *  - 1.19.3 이상: floorMod(hashCode, 18) 이 0~8 이면 얇은 팔, 9~17 이면 보통 팔
     * 이름과 팔 모양이 같으면 항상 같은 번호가 나옴
     */
    fun offlineUuid(name: String, slim: Boolean?): String {
        for (k in 0 until 100_000) {
            val seed = if (k == 0) "OfflinePlayer:$name" else "OfflinePlayer:$name#$k"
            val u = UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8))
            val h = u.hashCode()
            val oldSlim = (h and 1) == 1
            val newSlim = Math.floorMod(h, 18) < 9
            if (slim == null || (oldSlim == slim && newSlim == slim)) return u.toString().replace("-", "")
        }
        return UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8)).toString().replace("-", "")
    }

    /** 실행 직전: 토큰이 만료됐으면 갱신 */
    suspend fun ensureFresh(account: Account, clientId: String): Account {
        if (account.offline) return account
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
                    offline = o.optString("type") == "offline",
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
                .put("type", if (a.offline) "offline" else "msa")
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
