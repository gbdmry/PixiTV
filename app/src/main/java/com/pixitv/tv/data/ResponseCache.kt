package com.pixitv.tv.data

import java.io.File

/**
 * 很小的 JSON 响应缓存：用文件修改时间保存抓取时间，不引入数据库依赖。
 */
class ResponseCache(private val directory: File) {
    @Synchronized
    fun get(key: String, maxAgeMillis: Long): String? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val age = System.currentTimeMillis() - file.lastModified()
        if (age < 0L || age > maxAgeMillis) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun getAny(key: String): String? {
        val file = fileFor(key)
        if (!file.isFile) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun put(key: String, raw: String) {
        if (raw.isBlank()) return
        runCatching {
            directory.mkdirs()
            val target = fileFor(key)
            val temp = File(directory, target.name + ".tmp")
            temp.writeText(raw, Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.writeText(raw, Charsets.UTF_8)
                temp.delete()
            }
            target.setLastModified(System.currentTimeMillis())
            prune()
        }
    }

    @Synchronized
    fun clear() {
        runCatching {
            directory.listFiles()?.forEach { it.delete() }
        }
    }

    @Synchronized
    fun totalBytes(): Long = directory.listFiles()?.sumOf { it.length() } ?: 0L

    private fun fileFor(key: String): File = File(directory, Hashing.sha256(key) + ".json")

    private fun prune() {
        val files = directory.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_FILES + 20)
            .forEach { it.delete() }
    }

    private companion object {
        const val MAX_FILES = 220
    }
}
