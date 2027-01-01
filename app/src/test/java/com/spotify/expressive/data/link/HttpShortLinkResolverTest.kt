package com.spotify.expressive.data.link

import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.SpotifyLinkType
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class HttpShortLinkResolverTest {

    private class Answer(val code: Int = 307, val location: String? = null, val body: String = "")

    private val id = "56y1jOTK0XSvJzVv9vHQBK"
    private val track = SpotifyLink(SpotifyLinkType.TRACK, id)
    private val requests = mutableListOf<Request>()
    private val urls get() = requests.map { it.url.toString() }

    /** Beantwortet nur die Adressen aus [answers], jede andere Anfrage scheitert wie ohne Netz. */
    private fun resolve(url: String, vararg answers: Pair<String, Answer>): Result<SpotifyLink?> {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request().also { requests += it }
            val answer = answers.toMap()[request.url.toString()] ?: throw IOException("keine Verbindung")
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(answer.code)
                .message("")
                .header("Set-Cookie", "_s=geheim; Path=/")
                .apply { answer.location?.let { header("Location", it) } }
                .body(answer.body.toResponseBody())
                .build()
        }.build()
        return runBlocking { HttpShortLinkResolver(client).resolve(url) }
    }

    @Test
    fun redirectsAreFollowedWithoutLoadingTheTarget() {
        val result = resolve(
            "https://spotify.link/abc",
            "https://spotify.link/abc" to Answer(location = "https://spotify.app.link/abc?_p=1"),
            "https://spotify.app.link/abc?_p=1" to Answer(location = "https://open.spotify.com/track/$id?si=x&nd=1"),
        )
        assertEquals(track, result.getOrThrow())
        assertEquals(listOf("https://spotify.link/abc", "https://spotify.app.link/abc?_p=1"), urls)
        assertTrue(requests.all { it.header("Cookie") == null && it.header("Authorization") == null })
    }

    @Test
    fun targetCanBeInThePageInstead() {
        val page = """<script>window.top.location = validateProtocol("https://open.spotify.com/track/$id?si=x");</script>"""
        assertEquals(track, resolve("https://spotify.link/abc", "https://spotify.link/abc" to Answer(200, body = page)).getOrThrow())
    }

    @Test
    fun foreignAndUnencryptedServersAreNeverAsked() {
        listOf("https://evil.tld/track/$id", "http://spotify.app.link/abc", "https://spotify.app.link.evil.tld/abc", "intent://track/$id").forEach {
            requests.clear()
            assertNull(it, resolve("https://spotify.link/abc", "https://spotify.link/abc" to Answer(location = it)).getOrThrow())
            assertEquals(it, listOf("https://spotify.link/abc"), urls)
        }
        requests.clear()
        assertNull(resolve("https://evil.tld/abc").getOrThrow())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun expiredLinkLeadsNowhere() {
        val result = resolve("https://spotify.link/alt", "https://spotify.link/alt" to Answer(location = "https://open.spotify.com/"))
        assertNull(result.getOrThrow())
    }

    @Test
    fun endlessRedirectsStop() {
        assertNull(resolve("https://spotify.link/abc", "https://spotify.link/abc" to Answer(location = "/abc")).getOrThrow())
        assertEquals(5, requests.size)
    }

    @Test
    fun failuresAreReported() {
        assertTrue(resolve("https://spotify.link/abc").exceptionOrNull() is IOException)
        assertTrue(resolve("https://spotify.link/abc", "https://spotify.link/abc" to Answer(503)).isFailure)
    }
}
