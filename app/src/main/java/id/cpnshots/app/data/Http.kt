package id.cpnshots.app.data

import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HttpResult(val code: Int, val body: String, val retryAfterSec: Long?)

/**
 * HTTP sederhana yang bisa DIBATALKAN seketika (dipakai tombol Jeda):
 * saat coroutine dibatalkan, koneksi langsung di-disconnect sehingga tidak menunggu respons server.
 */
object Http {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        readTimeoutMs: Int = 120_000
    ): HttpResult = suspendCancellableCoroutine { cont ->
        val connRef = AtomicReference<HttpURLConnection?>(null)
        cont.invokeOnCancellation {
            try {
                connRef.get()?.disconnect()
            } catch (_: Exception) {
            }
        }
        thread(isDaemon = true, name = "http-call") {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 30_000
                    readTimeout = readTimeoutMs
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    }
                }
                connRef.set(conn)
                if (body != null) {
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                conn.disconnect()
                if (cont.isActive) cont.resume(HttpResult(code, text, retryAfter))
            } catch (e: Throwable) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        }
    }
}
