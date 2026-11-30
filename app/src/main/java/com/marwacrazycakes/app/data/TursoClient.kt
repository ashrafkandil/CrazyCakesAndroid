package com.marwacrazycakes.app.data

import android.util.Log
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.marwacrazycakes.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/** Minimal libSQL Hrana HTTP pipeline client. */
object TursoClient {
    private const val TAG = "TursoClient"
    private val baseUrl = httpDatabaseUrl(BuildConfig.TURSO_DATABASE_URL)
    private val authToken = BuildConfig.TURSO_AUTH_TOKEN
    private val gson = Gson()

    data class ExecuteResult(
        val rows: List<Map<String, Any?>>,
        val rowsAffected: Int,
        val lastInsertRowid: Long
    )

    data class QueryResult(val rows: List<Map<String, Any?>>)

    /** Turso connection strings commonly use libsql://, while the Hrana client uses HTTPS. */
    private fun httpDatabaseUrl(configuredUrl: String): String {
        val value = configuredUrl.trim().trimEnd('/')
        return when {
            value.startsWith("libsql://", ignoreCase = true) -> "https://${value.substringAfter("://")}" 
            value.startsWith("https://", ignoreCase = true) || value.startsWith("http://", ignoreCase = true) -> value
            value.isEmpty() -> ""
            else -> value
        }
    }

    private fun executeRequest(body: JsonObject): JsonObject {
        if (baseUrl.isBlank() || authToken.isBlank()) {
            throw IOException("Turso database URL or auth token is not configured")
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true) && !baseUrl.startsWith("http://", ignoreCase = true)) {
            throw IOException("Unsupported Turso database URL scheme. Use libsql:// or https://")
        }
        val connection = URL("$baseUrl/v2/pipeline").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.setRequestProperty("Authorization", "Bearer $authToken")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.doOutput = true
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = connection.responseCode
            val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code: $raw")
            return gson.fromJson(raw, JsonObject::class.java)
                ?: throw IOException("Turso returned an empty response")
        } catch (error: Exception) {
            Log.e(TAG, "Turso request failed", error)
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun value(value: Any): JsonObject = JsonObject().apply {
        when (value) {
            is String -> { addProperty("type", "text"); addProperty("value", value) }
            is ByteArray -> { addProperty("type", "blob"); addProperty("base64", Base64.encodeToString(value, Base64.NO_WRAP)) }
            is Byte, is Short, is Int, is Long -> { addProperty("type", "integer"); addProperty("value", value.toString()) }
            is Float, is Double -> { addProperty("type", "float"); addProperty("value", (value as Number).toDouble()) }
            is Boolean -> { addProperty("type", "integer"); addProperty("value", if (value) "1" else "0") }
            else -> throw IllegalArgumentException("Unsupported Turso parameter type: ${value.javaClass.name}")
        }
    }

    private fun executeRequest(sql: String, params: List<Any>): JsonObject = JsonObject().apply {
        addProperty("type", "execute")
        add("stmt", JsonObject().apply {
            addProperty("sql", sql)
            if (params.isNotEmpty()) add("args", JsonArray().apply { params.forEach { add(value(it)) } })
        })
    }

    private fun pipeline(statements: List<Pair<String, List<Any>>>): List<JsonObject> {
        require(statements.isNotEmpty()) { "A Turso pipeline requires at least one statement" }
        val requests = JsonArray().apply {
            statements.forEach { (sql, params) -> add(executeRequest(sql, params)) }
            add(JsonObject().apply { addProperty("type", "close") })
        }
        val body = JsonObject().apply {
            add("baton", com.google.gson.JsonNull.INSTANCE)
            add("requests", requests)
        }
        val results = executeRequest(body).getAsJsonArray("results")
            ?: throw IOException("Turso response did not contain pipeline results")
        if (results.size() < statements.size) throw IOException("Turso returned fewer results than requested")
        return statements.indices.map { index ->
            val item = results[index].asJsonObject
            if (item.get("type")?.asString != "ok") {
                val detail = item.getAsJsonObject("error")?.get("message")?.asString ?: "Unknown SQL error"
                throw IOException("Turso query failed: $detail")
            }
            val response = item.getAsJsonObject("response")
                ?: throw IOException("Turso returned an invalid execute result")
            if (response.get("type")?.asString != "execute") throw IOException("Turso returned an unexpected response type")
            response.getAsJsonObject("result") ?: throw IOException("Turso returned no statement result")
        }
    }

    private fun decode(element: JsonElement): Any? {
        if (element.isJsonNull) return null
        val obj = element.asJsonObject
        return when (obj.get("type")?.asString) {
            "null" -> null
            "text" -> obj.get("value")?.asString
            "integer" -> obj.get("value")?.asString?.toLongOrNull()
                ?: throw IOException("Invalid integer value in Turso response")
            "float" -> obj.get("value")?.asDouble
                ?: throw IOException("Invalid float value in Turso response")
            "blob" -> Base64.decode(obj.get("base64").asString, Base64.DEFAULT)
            else -> throw IOException("Unsupported value type in Turso response")
        }
    }

    private fun rows(result: JsonObject): List<Map<String, Any?>> {
        val cols = result.getAsJsonArray("cols") ?: JsonArray()
        val data = result.getAsJsonArray("rows") ?: JsonArray()
        return data.map { rowElement ->
            val cells = rowElement.asJsonArray
            if (cells.size() != cols.size()) throw IOException("Turso row did not match its column list")
            buildMap {
                cols.forEachIndexed { index, col ->
                    put(col.asJsonObject.get("name").asString, decode(cells[index]))
                }
            }
        }
    }

    suspend fun query(sql: String, params: List<Any> = emptyList()): QueryResult = withContext(Dispatchers.IO) {
        QueryResult(rows(pipeline(listOf(sql to params)).single()))
    }

    suspend fun execute(sql: String, params: List<Any> = emptyList()): Long = withContext(Dispatchers.IO) {
        pipeline(listOf(sql to params)).single().get("affected_row_count")?.asLong ?: 0L
    }

    suspend fun batch(statements: List<Pair<String, List<Any>>>): List<Long> = withContext(Dispatchers.IO) {
        pipeline(statements).map { it.get("affected_row_count")?.asLong ?: 0L }
    }
}
