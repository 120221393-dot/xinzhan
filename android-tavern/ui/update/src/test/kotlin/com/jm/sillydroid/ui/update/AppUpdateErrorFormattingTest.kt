package com.jm.sillydroid.ui.update

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdateErrorFormattingTest {

    private val fallback = "未知失败原因"

    @Test
    fun `null message returns fallback`() {
        val result = formatAppUpdateCheckError(RuntimeException(), fallback)
        assertEquals(fallback, result)
    }

    @Test
    fun `blank message returns fallback`() {
        val result = formatAppUpdateCheckError(RuntimeException("   \n  \t  "), fallback)
        assertEquals(fallback, result)
    }

    @Test
    fun `single-line message returned as is`() {
        val result = formatAppUpdateCheckError(RuntimeException("network unreachable"), fallback)
        assertEquals("network unreachable", result)
    }

    @Test
    fun `leading and trailing whitespace stripped`() {
        val result = formatAppUpdateCheckError(RuntimeException("  hello  "), fallback)
        assertEquals("hello", result)
    }

    @Test
    fun `multi-line message picks first non-blank trimmed line`() {
        val raw = """
            
              first line
            second line
        """.trimIndent()
        val result = formatAppUpdateCheckError(RuntimeException(raw), fallback)
        assertEquals("first line", result)
    }

    @Test
    fun `long line truncated to 240 chars`() {
        val long = "x".repeat(500)
        val result = formatAppUpdateCheckError(RuntimeException(long), fallback)
        assertEquals(240, result.length)
    }

    @Test
    fun `exactly 240 char line preserved`() {
        val exact = "y".repeat(240)
        val result = formatAppUpdateCheckError(RuntimeException(exact), fallback)
        assertEquals(exact, result)
    }

    @Test
    fun `github rate limit 403 mapped to friendly message`() {
        val raw = """HTTP 403: {"message":"API rate limit exceeded for 139.162.106.223."}"""
        val result = formatAppUpdateCheckError(IOException(raw), fallback)
        assertEquals("GitHub 接口限流，请稍后再试（HTTP 403）", result)
    }

    @Test
    fun `http 429 mapped to rate limit message`() {
        val result = formatAppUpdateCheckError(IOException("HTTP 429"), fallback)
        assertEquals("GitHub 接口限流，请稍后再试（HTTP 429）", result)
    }

    @Test
    fun `plain http 403 mapped without raw body`() {
        val result = formatAppUpdateCheckError(IOException("HTTP 403"), fallback)
        assertEquals("访问被拒绝，请稍后再试（HTTP 403）", result)
    }

    @Test
    fun `http 404 and 5xx mapped to friendly messages`() {
        assertEquals(
            "未找到更新信息（HTTP 404）",
            formatAppUpdateCheckError(IOException("HTTP 404"), fallback)
        )
        assertEquals(
            "服务器暂时不可用，请稍后再试（HTTP 502）",
            formatAppUpdateCheckError(IOException("HTTP 502"), fallback)
        )
    }

    @Test
    fun `timeout and unknown host mapped to friendly messages`() {
        assertEquals(
            "网络连接超时，请稍后再试",
            formatAppUpdateCheckError(SocketTimeoutException("Read timed out"), fallback)
        )
        assertEquals(
            "无法连接网络，请检查网络后重试",
            formatAppUpdateCheckError(UnknownHostException("github.com"), fallback)
        )
    }

    @Test
    fun `raw json message returns fallback`() {
        val result = formatAppUpdateCheckError(
            IOException("""{"message":"something went wrong"}"""),
            fallback
        )
        assertEquals(fallback, result)
    }
}
