package com.jm.sillydroid.ui.update

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 把更新检查失败时的异常压成单行短文本，给 UI 直接渲染。
 *
 * - 常见网络/HTTP 失败映射成简短中文提示（保留状态码），不把服务端原始
 *   JSON、英文长文直接甩给用户。
 * - 其它异常取消息中第一段非空白行，截断到 240 字符；消息为空白或疑似
 *   原始 JSON 时返回 `unknownFallback`，由调用方提供本地化字符串。
 *
 * 抽出为 internal 顶层函数，使其可在 JVM 单测中无 Android 依赖地验证。
 */
internal fun formatAppUpdateCheckError(exception: Throwable, unknownFallback: String): String {
    // 协程/网络层可能把真实原因包在 cause 里，沿链找可识别的失败类型。
    var current: Throwable? = exception
    while (current != null) {
        friendlyNetworkMessage(current)?.let { return it }
        current = current.cause?.takeIf { it !== current }
    }

    val rawMessage = exception.message.orEmpty().trim()
    if (rawMessage.isBlank()) {
        return unknownFallback
    }
    friendlyHttpMessage(rawMessage)?.let { return it }

    val firstLine = rawMessage
        .lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotBlank() }
        ?: return unknownFallback
    // 疑似服务端原始 JSON，不要直接展示。
    if (firstLine.startsWith("{") || firstLine.startsWith("[")) {
        return unknownFallback
    }
    return firstLine.take(240)
}

private fun friendlyNetworkMessage(exception: Throwable): String? {
    return when (exception) {
        is SocketTimeoutException -> "网络连接超时，请稍后再试"
        is UnknownHostException -> "无法连接网络，请检查网络后重试"
        is ConnectException -> "无法连接服务器，请稍后再试"
        is SSLException -> "安全连接失败，请稍后再试"
        else -> null
    }
}

private val httpStatusPattern = Regex("""HTTP\s+(\d{3})""")

private fun friendlyHttpMessage(rawMessage: String): String? {
    val statusCode = httpStatusPattern.find(rawMessage)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
    val rateLimited = statusCode == 429 ||
        rawMessage.contains("rate limit", ignoreCase = true)
    if (rateLimited) {
        return if (statusCode != null) {
            "GitHub 接口限流，请稍后再试（HTTP $statusCode）"
        } else {
            "GitHub 接口限流，请稍后再试"
        }
    }
    return when {
        statusCode == null -> null
        statusCode == 403 -> "访问被拒绝，请稍后再试（HTTP 403）"
        statusCode == 404 -> "未找到更新信息（HTTP 404）"
        statusCode in 500..599 -> "服务器暂时不可用，请稍后再试（HTTP $statusCode）"
        else -> "检查更新失败（HTTP $statusCode）"
    }
}
