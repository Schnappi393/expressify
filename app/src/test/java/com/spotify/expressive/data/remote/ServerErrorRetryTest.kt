package com.spotify.expressive.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class ServerErrorRetryTest {

    private val delays = longArrayOf(1L, 1L)
    private var sent = 0

    /** Antwortet der Reihe nach mit [codes], danach immer mit dem letzten. */
    private fun answering(vararg codes: Int): suspend () -> Response<Unit> = {
        val code = codes[sent.coerceAtMost(codes.lastIndex)]
        sent++
        if (code < 400) Response.success(code, Unit) else Response.error(code, "".toResponseBody(null))
    }

    @Test
    fun repeatsUntilTheDeviceAccepts() = runBlocking {
        assertEquals(204, ServerErrorRetry.send(delays, block = answering(502, 503, 204)).code())
        assertEquals(3, sent)
    }

    @Test
    fun givesUpAfterAllAttempts() = runBlocking {
        assertEquals(502, ServerErrorRetry.send(delays, block = answering(502)).code())
        assertEquals(3, sent)
    }

    @Test
    fun otherErrorsAreNotRepeated() = runBlocking {
        assertEquals(403, ServerErrorRetry.send(delays, block = answering(403)).code())
        assertEquals(1, sent)
    }

    @Test
    fun newerCommandStopsTheRepeats() = runBlocking {
        assertEquals(502, ServerErrorRetry.send(delays, isObsolete = { true }, block = answering(502, 204)).code())
        assertEquals(1, sent)
    }

    @Test
    fun executedOrUnknownCommandsAreNotSentTwice() = runBlocking {
        assertEquals(200, ServerErrorRetry.send(delays, wasExecuted = { true }, block = answering(502)).code())
        assertEquals(1, sent)
        assertEquals(502, ServerErrorRetry.send(delays, wasExecuted = { null }, block = answering(502)).code())
        assertEquals(2, sent)
    }
}
