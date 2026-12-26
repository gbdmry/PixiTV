package com.pixitv.tv.data

import kotlinx.coroutines.CancellationException

/**
 * 类似 runCatching，但不会吞掉协程取消。
 */
suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancel: CancellationException) {
    throw cancel
} catch (error: Exception) {
    Result.failure(error)
}
