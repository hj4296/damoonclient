package net.damoon.launcher.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/** 다운로드 진행 상황 */
data class Progress(val label: String, val done: Int, val total: Int)

/** 다운로드 작업 하나 */
data class DownloadTask(
    val urls: List<String>,
    val dest: File,
    val sha1: String? = null,
    val size: Long = -1,
    val optional: Boolean = false,
)

class HttpException(val code: Int, val body: String, url: String) : IOException("HTTP $code $url")

object Http {
    const val USER_AGENT = "DamoonAndroid/0.1"

    private fun open(url: String, method: String = "GET"): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", USER_AGENT)
        return c
    }

    private fun readBody(c: HttpURLConnection): String {
        val stream = if (c.responseCode >= 400) c.errorStream else c.inputStream
        return stream?.bufferedReader()?.use { it.readText() } ?: ""
    }

    /** 재시도 포함 GET (429·5xx·네트워크 오류는 지수 대기 후 재시도) */
    suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        var last: Exception? = null
        repeat(4) { attempt ->
            try {
                val c = open(url)
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                val code = c.responseCode
                val body = readBody(c)
                c.disconnect()
                if (code == 429 || code >= 500) throw HttpException(code, body, url)
                if (code >= 400) throw HttpException(code, body, url).also { last = it }
                return@withContext body
            } catch (e: HttpException) {
                if (e.code in 400..499 && e.code != 429) throw e
                last = e
            } catch (e: IOException) {
                last = e
            }
            delay(500L shl attempt)
        }
        throw last ?: IOException("요청 실패: $url")
    }

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()) = JSONObject(getText(url, headers))
    suspend fun getJsonArray(url: String) = JSONArray(getText(url))

    /** 캐시 파일을 우선 쓰는 JSON 조회 (네트워크 실패 시 오래된 캐시라도 사용) */
    suspend fun getJsonCached(url: String, cache: File, ttlMs: Long = 10 * 60_000L): JSONObject {
        if (cache.exists() && System.currentTimeMillis() - cache.lastModified() < ttlMs) {
            runCatching { return JSONObject(cache.readText()) }
        }
        return try {
            val text = getText(url)
            cache.parentFile?.mkdirs()
            cache.writeText(text)
            JSONObject(text)
        } catch (e: Exception) {
            if (cache.exists()) JSONObject(cache.readText()) else throw e
        }
    }

    data class Response(val code: Int, val body: String) {
        val ok get() = code in 200..299
        fun json(): JSONObject = runCatching { JSONObject(body) }.getOrElse { JSONObject().put("raw", body) }
    }

    suspend fun postForm(url: String, form: Map<String, String>): Response = withContext(Dispatchers.IO) {
        val body = form.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }
        post(url, body, "application/x-www-form-urlencoded", emptyMap())
    }

    suspend fun postJson(url: String, json: JSONObject, headers: Map<String, String> = emptyMap()): Response =
        withContext(Dispatchers.IO) { post(url, json.toString(), "application/json", headers) }

    private fun post(url: String, body: String, type: String, headers: Map<String, String>): Response {
        val c = open(url, "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", type)
        c.setRequestProperty("Accept", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val text = readBody(c)
        c.disconnect()
        return Response(code, text)
    }

    fun sha1(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** quick=true 면 크기만 확인 (이미 한 번 전체 검증을 통과한 설치) */
    fun isValid(file: File, sha1: String?, size: Long, quick: Boolean): Boolean {
        if (!file.isFile) return false
        if (size > 0 && file.length() != size) return false
        if (quick) return file.length() > 0
        if (sha1 != null) return sha1(file).equals(sha1, ignoreCase = true)
        return file.length() > 0
    }

    /** 파일 하나 다운로드. urls 를 순서대로 시도. 이미 올바른 파일이 있으면 건너뜀 */
    fun downloadBlocking(task: DownloadTask, quick: Boolean = false): Boolean {
        if (isValid(task.dest, task.sha1, task.size, quick)) return false
        task.dest.parentFile?.mkdirs()
        var last: Exception? = null
        for (url in task.urls) {
            for (attempt in 0 until 3) {
                try {
                    if (fetchTo(url, task)) return true
                    last = HttpException(404, "", url)
                    break   // 이 주소에는 파일이 없음 → 다음 주소
                } catch (e: Exception) {
                    last = e
                    Thread.sleep(400L shl attempt)
                }
            }
        }
        throw last ?: IOException("다운로드 실패: ${task.dest.name}")
    }

    /** 받으면 true, 404 면 false, 그 밖의 실패는 예외 */
    private fun fetchTo(url: String, task: DownloadTask): Boolean {
        val c = open(url)
        try {
            val code = c.responseCode
            if (code == 404) return false
            if (code >= 400) throw HttpException(code, "", url)
            val tmp = File(task.dest.path + ".part")
            val md = MessageDigest.getInstance("SHA-1")
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            val got = md.digest().joinToString("") { "%02x".format(it) }
            if (task.sha1 != null && !got.equals(task.sha1, ignoreCase = true)) {
                tmp.delete()
                throw IOException("SHA1 불일치: $url")
            }
            if (!tmp.renameTo(task.dest)) {
                tmp.copyTo(task.dest, overwrite = true)
                tmp.delete()
            }
            return true
        } finally {
            c.disconnect()
        }
    }

    suspend fun download(task: DownloadTask, quick: Boolean = false) = withContext(Dispatchers.IO) { downloadBlocking(task, quick) }

    /** 여러 파일을 동시에 받음. 필수 파일이 하나라도 실패하면 예외 */
    suspend fun downloadAll(
        tasks: List<DownloadTask>,
        label: String,
        concurrency: Int = 16,
        quick: Boolean = false,
        onProgress: (Progress) -> Unit = {},
    ) = coroutineScope {
        val done = AtomicInteger(0)
        val failures = java.util.Collections.synchronizedList(mutableListOf<String>())
        val sem = Semaphore(concurrency)
        onProgress(Progress(label, 0, tasks.size))
        tasks.map { t ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    ensureActive()
                    try {
                        downloadBlocking(t, quick)
                    } catch (e: Exception) {
                        if (!t.optional) failures += "${t.dest.name}: ${e.message}"
                    }
                    onProgress(Progress(label, done.incrementAndGet(), tasks.size))
                }
            }
        }.awaitAll()
        if (failures.isNotEmpty()) {
            throw IOException("${failures.size}개 파일 다운로드 실패\n" + failures.take(8).joinToString("\n"))
        }
    }
}
