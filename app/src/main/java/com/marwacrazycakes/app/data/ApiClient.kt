package com.marwacrazycakes.app.data

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object ApiClient {

    private const val TAG = "ApiClient"

    data class SubmitReviewResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
    )

    data class ApproveReviewResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
    )

    data class DeleteReviewResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
    )

    data class NotificationResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
    )

    suspend fun submitReview(author: String, quote: String, rating: Int): SubmitReviewResult = withContext(Dispatchers.IO) {
        try {
            val initials = author.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                .let { parts -> if (parts.size > 1) "${parts.first().first()}${parts.last().first()}" else parts.firstOrNull()?.first()?.toString() ?: "?" }
                .uppercase()
            TursoClient.execute(
                "INSERT INTO testimonials (author, initials, review_date, quote, rating, published, sort) VALUES (?, ?, ?, ?, ?, 0, 0)",
                listOf(author.trim(), initials, java.time.LocalDate.now().toString(), quote.trim(), rating),
            )
            if (ContentRepository.telegramReviewNotificationsEnabled()) {
                sendTelegramMessage("review", listOf("New review awaiting approval", "Author: $author", "Rating: $rating/5", "Open /admin/reviews to moderate.").joinToString("\n"))
            }
            SubmitReviewResult(isSuccess = true)
        } catch (error: Exception) {
            Log.e(TAG, "Failed to submit review", error)
            SubmitReviewResult(isSuccess = false, errorMessage = error.message ?: "Failed to save review")
        }
    }

    suspend fun approveReview(id: Int): ApproveReviewResult = withContext(Dispatchers.IO) {
        try {
            val affected = TursoClient.execute("UPDATE testimonials SET published = 1 WHERE id = ?", listOf(id))
            if (affected > 0) ApproveReviewResult(isSuccess = true)
            else ApproveReviewResult(isSuccess = false, errorMessage = "Review was not found")
        } catch (error: Exception) {
            Log.e(TAG, "Failed to approve review", error)
            ApproveReviewResult(isSuccess = false, errorMessage = error.message ?: "Failed to approve review")
        }
    }

    suspend fun deleteReview(id: Int): DeleteReviewResult = withContext(Dispatchers.IO) {
        try {
            val affected = TursoClient.execute("DELETE FROM testimonials WHERE id = ?", listOf(id))
            if (affected > 0) DeleteReviewResult(isSuccess = true)
            else DeleteReviewResult(isSuccess = false, errorMessage = "Review was not found")
        } catch (error: Exception) {
            Log.e(TAG, "Failed to delete review", error)
            DeleteReviewResult(isSuccess = false, errorMessage = error.message ?: "Failed to delete review")
        }
    }

    suspend fun sendTelegramNotification(name: String, eventType: String, eventDate: String): NotificationResult = withContext(Dispatchers.IO) {
        val enabled = ContentRepository.telegramContactNotificationsEnabled()
        if (!enabled) return@withContext NotificationResult(isSuccess = false, errorMessage = "Telegram notifications disabled")
        val sent = sendTelegramMessage(
            "contact",
            listOf("New custom quote inquiry", "Name: $name", "Event: $eventType", "Date: $eventDate", "Check the contact email for the full inquiry.").joinToString("\n"),
        )
        if (sent) NotificationResult(isSuccess = true)
        else NotificationResult(isSuccess = false, errorMessage = "Failed to send notification")
    }

    private fun sendTelegramMessage(event: String, message: String): Boolean {
        val enabled = when (event) {
            "contact" -> ContentRepository.telegramContactNotificationsEnabled()
            "review" -> ContentRepository.telegramReviewNotificationsEnabled()
            else -> false
        }
        val token = ContentRepository.telegramBotToken()
        val chatId = ContentRepository.telegramChatId()
        if (!enabled || token.isBlank() || chatId.isBlank()) return false

        val connection = try {
            URL("https://api.telegram.org/bot$token/sendMessage").openConnection() as HttpURLConnection
        } catch (_: Exception) {
            return false
        }
        connection.requestMethod = "POST"
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.doOutput = true
        connection.connectTimeout = 15000
        connection.readTimeout = 15000

        val requestBody = JsonObject().apply {
            addProperty("chat_id", chatId)
            addProperty("text", message.take(4096))
        }.toString()
        return try {
            connection.outputStream.use { it.write(requestBody.toByteArray(StandardCharsets.UTF_8)) }
            val responseCode = connection.responseCode
            val body = (if (responseCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            responseCode in 200..299 && Gson().fromJson(body, JsonObject::class.java)?.get("ok")?.asBoolean == true
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }
}

// Top-level functions for easier import in composables
suspend fun submitReview(author: String, quote: String, rating: Int): ApiClient.SubmitReviewResult {
    return ApiClient.submitReview(author, quote, rating)
}

suspend fun approveReview(id: Int): ApiClient.ApproveReviewResult {
    return ApiClient.approveReview(id)
}

suspend fun deleteReview(id: Int): ApiClient.DeleteReviewResult {
    return ApiClient.deleteReview(id)
}

suspend fun sendTelegramNotification(name: String, eventType: String, eventDate: String): ApiClient.NotificationResult {
    return ApiClient.sendTelegramNotification(name, eventType, eventDate)
}
