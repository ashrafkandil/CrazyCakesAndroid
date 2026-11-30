package com.marwacrazycakes.app.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Content repository that fetches data from Turso (shared database).
 * The database is hosted on Turso (libSQL) and accessed via HTTP API.
 */
object ContentRepository {

    const val GALLERY_PAGE_SIZE = 6

    private const val TAG = "ContentRepository"

    @Volatile private var initialized = false
    @Volatile private var cache: ContentSnapshot = ContentSnapshot()
    private val updateMutex = Mutex()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun emailNotificationsEnabled(): Boolean {
        return cache.emailNotificationsEnabled
    }

    fun telegramContactNotificationsEnabled(): Boolean {
        return cache.telegramContactNotificationsEnabled
    }

    fun telegramReviewNotificationsEnabled(): Boolean = cache.telegramReviewNotificationsEnabled
    fun telegramBotToken(): String = cache.telegramBotToken
    fun telegramChatId(): String = cache.telegramChatId

    fun emailConfig(): EmailConfig {
        return cache.emailConfig
    }

    fun adminPhone(): String {
        return cache.adminPhone
    }

    /** Returns the Cloudflare URL stored directly in a Turso media table. */
    fun contentMediaUrl(src: String): String? {
        val uri = Uri.parse(src)
        return src.replace(" ", "%20").takeIf {
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.host?.endsWith(".r2.dev", ignoreCase = true) == true
        }
    }


    fun galleryImagesForDisplay(): List<GalleryImage> = cache.images

    fun imageUrlAt(index: Int): String? = cache.images.getOrNull(index)?.src

    /** Looks up the pricing photo row and returns its database URL. */
    fun pricingImageUrl(): String? = cache.images.firstOrNull {
        Uri.parse(it.src).lastPathSegment.equals("4_IMG_4937.JPEG", ignoreCase = true)
    }?.src

    /**
     * Fallback display name for a video: the stored title, or — when the title
     * is empty — the video's filename without extension (e.g. 0_cake-finish.mp4
     * becomes 0_cake-finish).
     */
    private fun videoDisplayTitle(title: String, src: String): String {
        if (title.isNotBlank()) return title
        val lastSegment = Uri.parse(src).lastPathSegment ?: src.substringAfterLast('/')
        val decoded = try {
            java.net.URLDecoder.decode(lastSegment, Charsets.UTF_8.name())
        } catch (ignored: Exception) {
            lastSegment
        }
        return decoded.substringBeforeLast('.', decoded).ifBlank { src }
    }

    suspend fun init(context: Context) = withContext(Dispatchers.IO) {
        if (initialized) return@withContext
        updateMutex.withLock {
            if (initialized) return@withLock
            loadContentFromTurso()
            initialized = true
        }
    }

    private suspend fun loadContentFromTurso() {
        try {
            // Load all content from Turso
            val categories = loadCategories()
            val images = loadImages()
            val videos = loadVideos()
            val testimonials = loadTestimonials()
            val content = loadContent()
            val eventTypes = loadEventTypes()
            val socialLinks = loadSocialLinks()
            val emailNotifications = loadEmailNotificationsEnabled()
            val telegramSettings = loadTelegramSettings()
            val emailConfig = loadEmailConfig()
            val adminPhone = loadAdminPhone()
            val geminiApiKey = loadGeminiApiKey()

            val snapshot = ContentSnapshot(
                categories = categories,
                images = images,
                videos = videos,
                testimonials = testimonials,
                content = content,
                eventTypes = eventTypes,
                socialLinks = socialLinks,
                emailNotificationsEnabled = emailNotifications,
                telegramContactNotificationsEnabled = telegramSettings.enabled && telegramSettings.contactEnabled,
                telegramReviewNotificationsEnabled = telegramSettings.enabled && telegramSettings.reviewEnabled,
                telegramBotToken = telegramSettings.botToken,
                telegramChatId = telegramSettings.chatId,
                emailConfig = emailConfig,
                adminPhone = adminPhone,
                geminiApiKey = geminiApiKey,
            )

            cache = snapshot
            _revision.value += 1
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load content from Turso", e)
            throw e
        }
    }

    private suspend fun loadCategories(): List<GalleryCategory> {
        val result = TursoClient.query("SELECT id, slug, title, sort FROM categories ORDER BY sort")
        return result.rows.map { row ->
            GalleryCategory(
                id = (row["id"] as Number).toInt(),
                slug = row["slug"] as String,
                title = row["title"] as String,
                sort = (row["sort"] as Number).toInt(),
            )
        }
    }

    private suspend fun loadImages(): List<GalleryImage> {
        val result = TursoClient.query(
            """
            SELECT i.id, i.src, i.alt, i.width, i.height, i.sort, i.featured, i.category_id,
                   c.slug, c.title AS categoryTitle
            FROM images i JOIN categories c ON c.id = i.category_id
            ORDER BY i.sort, i.id
            """.trimIndent()
        )
        return result.rows.map { row ->
            GalleryImage(
                id = (row["id"] as Number).toInt(),
                src = row["src"] as String,
                alt = row["alt"] as String,
                width = (row["width"] as? Number)?.toInt(),
                height = (row["height"] as? Number)?.toInt(),
                sort = (row["sort"] as Number).toInt(),
                featured = (row["featured"] as Number).toInt() == 1,
                categoryId = (row["category_id"] as Number).toInt(),
                slug = row["slug"] as String,
                categoryTitle = row["categoryTitle"] as String,
            )
        }
    }

    private suspend fun loadVideos(): List<GalleryVideo> {
        val result = TursoClient.query("""
            SELECT v.id, v.src, v.title, v.sort
            FROM videos v
            ORDER BY v.sort, v.id
            """.trimIndent())
        return result.rows.map { row ->
            val src = row["src"] as String
            val title = row["title"] as? String ?: ""
            GalleryVideo(
                id = (row["id"] as Number).toInt(),
                src = src,
                title = videoDisplayTitle(title, src),
                sort = (row["sort"] as Number).toInt(),
            )
        }
    }

    private suspend fun loadTestimonials(): List<Testimonial> {
        val result = TursoClient.query("""
            SELECT id, author, initials, review_date, quote, rating
            FROM testimonials WHERE published = 1 ORDER BY sort, id
            """.trimIndent())
        return result.rows.map { row ->
            Testimonial(
                id = (row["id"] as Number).toInt(),
                author = row["author"] as String,
                initials = row["initials"] as String,
                date = row["review_date"] as String,
                quote = row["quote"] as String,
                rating = (row["rating"] as Number).toInt()
            )
        }
    }

    private suspend fun loadContent(): Map<String, String> {
        val result = TursoClient.query(
            "SELECT key, value FROM content WHERE key NOT IN (?, ?, ?)",
            listOf("settings.telegram_bot_token", "settings.twilio_auth_token", "settings.email_pass"),
        )
        return result.rows.associate { (it["key"] as String) to (it["value"] as String) }
    }

    private suspend fun loadEventTypes(): List<String> {
        val result = TursoClient.query("SELECT label FROM event_types ORDER BY sort, id")
        return result.rows.map { it["label"] as String }
    }

    private suspend fun loadSocialLinks(): List<SocialLink> {
        val result = TursoClient.query("SELECT id, label, href, icon, sort, active FROM social_links WHERE active = 1 ORDER BY sort, id")
        return result.rows.map { row ->
            SocialLink(
                id = (row["id"] as Number).toInt(),
                label = row["label"] as String,
                href = row["href"] as String,
                icon = row["icon"] as String,
                sort = (row["sort"] as Number).toInt(),
                active = (row["active"] as Number).toInt() == 1
            )
        }
    }



    private suspend fun loadEmailNotificationsEnabled(): Boolean {
        return try {
            val result = TursoClient.query("SELECT value FROM content WHERE key = 'settings.email_notifications' LIMIT 1")
            result.rows.firstOrNull()?.get("value") == "1"
        } catch (e: Exception) {
            true // Default to true for safety
        }
    }

    private data class TelegramSettings(
        val enabled: Boolean = false,
        val contactEnabled: Boolean = false,
        val reviewEnabled: Boolean = false,
        val botToken: String = "",
        val chatId: String = "",
    )

    private suspend fun loadTelegramSettings(): TelegramSettings {
        return try {
            val result = TursoClient.query(
                "SELECT key, value FROM content WHERE key IN (?, ?, ?, ?, ?)",
                listOf("settings.telegram_notifications", "settings.telegram_contact_notifications", "settings.telegram_review_notifications", "settings.telegram_bot_token", "settings.telegram_chat_id"),
            )
            val values = result.rows.associate { (it["key"] as String) to (it["value"] as? String).orEmpty().trim() }
            TelegramSettings(
                enabled = values["settings.telegram_notifications"] == "1",
                contactEnabled = values["settings.telegram_contact_notifications"] == "1",
                reviewEnabled = values["settings.telegram_review_notifications"] == "1",
                botToken = values["settings.telegram_bot_token"].orEmpty(),
                chatId = values["settings.telegram_chat_id"].orEmpty(),
            )
        } catch (e: Exception) {
            TelegramSettings()
        }
    }

    private suspend fun loadEmailConfig(): EmailConfig {
        return try {
            val result = TursoClient.query("""
                SELECT key, value FROM content WHERE key LIKE 'settings.email_%'
            """.trimIndent())
            val config = result.rows.associate { (it["key"] as String) to (it["value"] as String) }
            EmailConfig(
                host = config["settings.email_host"] ?: "smtp.gmail.com",
                port = config["settings.email_port"]?.toIntOrNull() ?: 587,
                user = config["settings.email_user"] ?: "",
                password = config["settings.email_pass"] ?: "",
            )
        } catch (e: Exception) {
            EmailConfig("", 587, "", "")
        }
    }

    private suspend fun loadAdminPhone(): String {
        return try {
            val result = TursoClient.query("SELECT value FROM content WHERE key = 'settings.admin_phone' LIMIT 1")
            result.rows.firstOrNull()?.get("value") as? String ?: "+15551234567"
        } catch (e: Exception) {
            "+15551234567"
        }
    }

    private suspend fun loadGeminiApiKey(): String {
        return try {
            val result = TursoClient.query(
                "SELECT value FROM content WHERE key = ? LIMIT 1",
                listOf("GEMINI_API_KEY"),
            )
            result.rows.firstOrNull()?.get("value") as? String ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun checkForContentUpdates(): Boolean {
        // For now, always return false since we're using remote DB
        // In the future, we could implement version checking with Turso
        return false
    }

    fun content(): Map<String, String> = cache.content

    fun text(key: String): String =
        cache.content[key] ?: "Missing content slot \"$key\""

    fun testimonials(): List<Testimonial> = cache.testimonials

    fun eventTypes(): List<String> = cache.eventTypes

    fun socialLinks(): List<SocialLink> = cache.socialLinks

    fun getGallery(category: String? = null, page: Int = 1, shuffleSeed: String = "gallery-default"): GalleryPage {
        val active = if (category.isNullOrEmpty() || category == "all") null else category
        val snapshot = cache
        val filtered = if (active == null) snapshot.images else snapshot.images.filter { it.slug == active }
        val ordered = if (active == null) shuffleWithSeed(filtered, shuffleSeed) else filtered
        val videos = snapshot.videos
        val total = ordered.size
        val pageCount = maxOf(1, (total + GALLERY_PAGE_SIZE - 1) / GALLERY_PAGE_SIZE)
        val safePage = page.coerceIn(1, pageCount)
        val offset = (safePage - 1) * GALLERY_PAGE_SIZE
        return GalleryPage(
            categories = snapshot.categories,
            images = ordered.drop(offset).take(GALLERY_PAGE_SIZE),
            videos = videos,
            activeCategory = active ?: "all",
            page = safePage,
            pageSize = GALLERY_PAGE_SIZE,
            total = total,
            pageCount = pageCount,
        )
    }

    fun geminiApiKey(): String {
        return cache.geminiApiKey
    }

    fun isInitialized(): Boolean = initialized

    private fun shuffleWithSeed(items: List<GalleryImage>, seed: String): List<GalleryImage> {
        var state = 2166136261u.toInt()
        for (character in seed) {
            state = (state xor character.code) * 16777619
        }
        fun random(): Double {
            state += 0x6d2b79f5
            var value = state
            value = (value xor (value ushr 15)) * (value or 1)
            value = value xor (value + (value xor (value ushr 7)) * (value or 61))
            return ((value xor (value ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
        }
        val shuffled = items.toMutableList()
        for (index in shuffled.lastIndex downTo 1) {
            val swapIndex = (random() * (index + 1)).toInt()
            val item = shuffled[index]
            shuffled[index] = shuffled[swapIndex]
            shuffled[swapIndex] = item
        }
        return shuffled
    }
}
