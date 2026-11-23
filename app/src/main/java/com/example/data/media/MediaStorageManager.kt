package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class SavedMediaResult(
    val localPath: String,
    val localUriToken: String,
    val resolvedRemoteUrl: String,
    val bytesSize: Long
)

data class CoverDownloadRequest(
    val key: String,
    val sourceUrl: String,
    val preferredImageUrl: String?
)

class MediaStorageManager(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultImageClient()
) {
    companion object {
        private const val MAX_WIDTH_PX = 1080
        private const val MIN_INLINE_WIDTH_PX = 180
        private const val MIN_INLINE_HEIGHT_PX = 100
        private const val WEBP_QUALITY = 80
        private const val MAX_DOWNLOAD_BYTES = 8L * 1024L * 1024L
        private const val OG_FETCH_TIMEOUT_MS = 4_000
        private const val PARALLEL_COVER_TIMEOUT_MS = 6_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) TechRadarAI/1.0"

        private val NOISE_IMAGE_PATTERN = Regex(
            "(avatar|favicon|emoji|smiley|icon|logo|badge|pixel|tracker|tracking|gravatar|1x1|sprite|spinner|loader|ad_|banner_ad)",
            RegexOption.IGNORE_CASE
        )

        private fun defaultImageClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Downloads article covers concurrently with bounded parallelism and strict per-image timeouts,
     * silently skipping blocked or slow foreign hosts so syncing stays instantaneous without VPN.
     */
    suspend fun downloadCoversInParallel(
        batchId: Long,
        requests: List<CoverDownloadRequest>,
        allowOgFallback: Boolean = true,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, SavedMediaResult?> = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext emptyMap()
        val semaphore = Semaphore(5)
        val completed = AtomicInteger(0)
        val total = requests.size

        coroutineScope {
            requests.map { req ->
                async {
                    val media = semaphore.withPermit {
                        withTimeoutOrNull(PARALLEL_COVER_TIMEOUT_MS) {
                            runCatching {
                                downloadAndSaveArticleCover(
                                    batchId = batchId,
                                    sourceUrl = req.sourceUrl,
                                    preferredImageUrl = req.preferredImageUrl,
                                    allowOgFallback = allowOgFallback
                                )
                            }.getOrNull()
                        }
                    }
                    onProgress(completed.incrementAndGet(), total)
                    req.key to media
                }
            }.awaitAll().toMap()
        }
    }

    suspend fun downloadAndSaveArticleCover(
        batchId: Long,
        sourceUrl: String,
        preferredImageUrl: String?,
        allowOgFallback: Boolean = true
    ): SavedMediaResult? = withContext(Dispatchers.IO) {
        val candidateUrl = normalizeHttpUrl(preferredImageUrl)
            ?: (if (allowOgFallback) extractOgImageFromPage(sourceUrl) else null)
            ?: return@withContext null

        val batchDir = File(context.filesDir, "media/batch_$batchId")
        val fileName = "img_${sha256Short(candidateUrl)}.webp"
        val relativePath = "media/batch_$batchId/$fileName"

        downloadResizeAndSaveWebp(
            imageUrl = candidateUrl,
            targetDir = batchDir,
            fileName = fileName,
            relativePath = relativePath,
            enforceInlineMinSize = false
        )
    }

    /**
     * Downloads an inline illustration inside a full article, filtering out small icons/avatars,
     * compressing to WebP inside `filesDir/media/article_<articleId>/img_<index>.webp`.
     */
    suspend fun downloadAndSaveInlineImage(
        articleId: Long,
        index: Int,
        imageUrl: String
    ): SavedMediaResult? = withContext(Dispatchers.IO) {
        val validUrl = normalizeHttpUrl(imageUrl) ?: return@withContext null
        if (isLikelyNoiseImageUrl(validUrl)) return@withContext null

        val articleDir = File(context.filesDir, "media/article_$articleId")
        val fileName = "img_$index.webp"
        val relativePath = "media/article_$articleId/$fileName"

        downloadResizeAndSaveWebp(
            imageUrl = validUrl,
            targetDir = articleDir,
            fileName = fileName,
            relativePath = relativePath,
            enforceInlineMinSize = true
        )
    }

    fun resolveLocalTokenFile(localTokenOrPath: String): File? {
        val cleaned = localTokenOrPath
            .trim()
            .removePrefix("[")
            .removeSuffix("]")
            .removePrefix("local://")
            .trimStart('/')
        if (cleaned.isEmpty()) return null

        val candidate = if (localTokenOrPath.startsWith("/")) {
            File(localTokenOrPath)
        } else {
            File(context.filesDir, cleaned)
        }
        return runCatching {
            val baseCanonical = context.filesDir.canonicalPath
            val targetCanonical = candidate.canonicalPath
            if (targetCanonical.startsWith(baseCanonical) && candidate.exists()) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    fun isLikelyNoiseImageUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        if (lower.endsWith(".svg") || lower.endsWith(".ico") || lower.startsWith("data:")) return true
        return NOISE_IMAGE_PATTERN.containsMatchIn(lower)
    }

    fun calculateTotalMediaBytes(): Long {
        val mediaRoot = File(context.filesDir, "media")
        return computeDirectorySize(mediaRoot)
    }

    fun calculateDatabaseBytes(databaseName: String): Long {
        val dbFile = context.getDatabasePath(databaseName)
        val walFile = File(dbFile.path + "-wal")
        val shmFile = File(dbFile.path + "-shm")
        return listOf(dbFile, walFile, shmFile)
            .filter { it.exists() && it.isFile }
            .sumOf { it.length() }
    }

    fun calculateArticlesMediaBytes(
        articleIds: List<Long>,
        localImagePaths: List<String?>
    ): Long {
        var total = 0L
        val countedFiles = HashSet<String>()

        localImagePaths.forEach { path ->
            if (!path.isNullOrBlank()) {
                val file = resolveSafeInternalFile(path)
                if (file != null && file.isFile && countedFiles.add(file.canonicalPath)) {
                    total += file.length()
                }
            }
        }

        articleIds.distinct().forEach { articleId ->
            val articleDir = File(context.filesDir, "media/article_$articleId")
            total += computeDirectorySize(articleDir, countedFiles)
        }

        return total
    }

    fun deleteFilesForArticles(
        articleIds: List<Long>,
        localImagePaths: List<String?>,
        stillReferencedPaths: Set<String> = emptySet()
    ): Long {
        var freedBytes = 0L
        val protectedCanonical = stillReferencedPaths
            .mapNotNull { resolveSafeInternalFile(it)?.canonicalPath }
            .toSet()

        localImagePaths.forEach { path ->
            if (!path.isNullOrBlank()) {
                val file = resolveSafeInternalFile(path)
                if (file != null && file.exists() && file.isFile) {
                    val canonical = runCatching { file.canonicalPath }.getOrNull()
                    if (canonical != null && canonical !in protectedCanonical) {
                        val size = file.length()
                        if (file.delete()) {
                            freedBytes += size
                        }
                    }
                }
            }
        }

        articleIds.distinct().forEach { articleId ->
            val articleDir = File(context.filesDir, "media/article_$articleId")
            if (articleDir.exists()) {
                val dirSize = computeDirectorySize(articleDir)
                if (articleDir.deleteRecursively()) {
                    freedBytes += dirSize
                }
            }
        }

        pruneEmptyBatchDirectories()
        return freedBytes
    }

    fun deleteBatchMedia(batchId: Long): Long {
        val batchDir = File(context.filesDir, "media/batch_$batchId")
        if (!batchDir.exists()) return 0L
        val size = computeDirectorySize(batchDir)
        batchDir.deleteRecursively()
        return size
    }

    fun deleteArticleMedia(articleId: Long): Long {
        val articleDir = File(context.filesDir, "media/article_$articleId")
        if (!articleDir.exists()) return 0L
        val size = computeDirectorySize(articleDir)
        articleDir.deleteRecursively()
        return size
    }

    fun pruneEmptyBatchDirectories() {
        val mediaRoot = File(context.filesDir, "media")
        if (!mediaRoot.exists() || !mediaRoot.isDirectory) return
        mediaRoot.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name.startsWith("batch_")) {
                val remaining = child.listFiles()
                if (remaining == null || remaining.isEmpty()) {
                    child.delete()
                }
            }
        }
    }

    private fun resolveSafeInternalFile(rawPath: String): File? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("/")) {
            File(trimmed)
        } else {
            File(context.filesDir, trimmed)
        }
        return runCatching {
            val baseCanonical = context.filesDir.canonicalPath
            val targetCanonical = candidate.canonicalPath
            if (targetCanonical.startsWith(baseCanonical) && candidate.exists()) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    private fun computeDirectorySize(
        dir: File,
        countedFiles: MutableSet<String>? = null
    ): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) {
            val path = runCatching { dir.canonicalPath }.getOrNull() ?: return 0L
            return if (countedFiles == null || countedFiles.add(path)) dir.length() else 0L
        }
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += computeDirectorySize(child, countedFiles)
        }
        return sum
    }

    fun extractOgImageFromPage(pageUrl: String): String? {
        val validPageUrl = normalizeHttpUrl(pageUrl) ?: return null
        return runCatching {
            val doc = Jsoup.connect(validPageUrl)
                .userAgent(USER_AGENT)
                .timeout(OG_FETCH_TIMEOUT_MS)
                .followRedirects(true)
                .maxBodySize(1_000_000)
                .ignoreHttpErrors(true)
                .get()

            val candidates = listOf(
                doc.selectFirst("meta[property=og:image]")?.absUrl("content"),
                doc.selectFirst("meta[property=og:image:secure_url]")?.absUrl("content"),
                doc.selectFirst("meta[name=twitter:image]")?.absUrl("content"),
                doc.selectFirst("meta[name=twitter:image:src]")?.absUrl("content"),
                doc.selectFirst("link[rel=image_src]")?.absUrl("href")
            )
            candidates.firstNotNullOfOrNull { normalizeHttpUrl(it) }
        }.getOrNull()
    }

    private fun downloadResizeAndSaveWebp(
        imageUrl: String,
        targetDir: File,
        fileName: String,
        relativePath: String,
        enforceInlineMinSize: Boolean
    ): SavedMediaResult? {
        val rawBytes = downloadImageBytes(imageUrl) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (enforceInlineMinSize &&
            (bounds.outWidth < MIN_INLINE_WIDTH_PX || bounds.outHeight < MIN_INLINE_HEIGHT_PX)
        ) {
            return null
        }

        val decoded = decodeSampledBitmap(rawBytes, bounds.outWidth, MAX_WIDTH_PX) ?: return null
        val resized = if (decoded.width > MAX_WIDTH_PX) {
            val targetHeight = ((decoded.height.toFloat() / decoded.width.toFloat()) * MAX_WIDTH_PX)
                .toInt()
                .coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, MAX_WIDTH_PX, targetHeight, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        return try {
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            val outputFile = File(targetDir, fileName)

            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }

            FileOutputStream(outputFile).use { fos ->
                if (!resized.compress(format, WEBP_QUALITY, fos)) {
                    outputFile.delete()
                    return null
                }
            }

            SavedMediaResult(
                localPath = outputFile.absolutePath,
                localUriToken = "[local://$relativePath]",
                resolvedRemoteUrl = imageUrl,
                bytesSize = outputFile.length()
            )
        } catch (_: Exception) {
            null
        } finally {
            if (!resized.isRecycled) {
                resized.recycle()
            }
        }
    }

    private fun downloadImageBytes(imageUrl: String): ByteArray? {
        return runCatching {
            val request = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val contentLength = body.contentLength()
                if (contentLength > MAX_DOWNLOAD_BYTES) return@use null

                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) null else bytes
            }
        }.getOrNull()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, rawWidth: Int, maxWidth: Int): Bitmap? {
        var sampleSize = 1
        while (rawWidth / (sampleSize * 2) >= maxWidth) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
    }

    private fun normalizeHttpUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            trimmed
        } else {
            null
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
