package com.marwacrazycakes.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Theme(
    val id: Int,
    val name: String,
    val primaryColor: String,
    val primaryForeground: String,
    val secondaryColor: String,
    val secondaryForeground: String,
    val background: String,
    val surface: String,
    val muted: String,
    val mutedForeground: String,
    val border: String,
    val gold: String,
    val overlay: String,
    val blush: String,
    val isDefault: Boolean,
    val sort: Int,
) {
    fun toColorScheme() = androidx.compose.material3.lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.primaryColor)),
        onPrimary = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.primaryForeground)),
        secondary = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.secondaryColor)),
        onSecondary = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.secondaryForeground)),
        background = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.background)),
        onBackground = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.secondaryForeground)),
        surface = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.surface)),
        onSurface = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.secondaryForeground)),
        surfaceVariant = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.muted)),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.mutedForeground)),
        outline = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.border)),
        outlineVariant = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(this.border)),
    )
}

object ThemeRepository {

    private const val TAG = "ThemeRepository"

    @Volatile private var cachedThemes: List<Theme>? = null
    @Volatile private var defaultTheme: Theme? = null
    @Volatile private var cachedFromFallback = false
    @Volatile var loadError: String? = null
        private set
    private val _activeTheme = MutableStateFlow<Theme?>(null)
    val activeTheme: StateFlow<Theme?> = _activeTheme.asStateFlow()
    private val cacheMutex = Mutex()

    suspend fun init(context: Context) = withContext(Dispatchers.IO) {
        loadThemesFromTurso()
    }

    private suspend fun loadThemesFromTurso() {
        cacheMutex.withLock {
            try {
                val result = TursoClient.query("""
                    SELECT id, name, primary_color, primary_foreground, secondary_color, secondary_foreground,
                           background, surface, muted, muted_foreground, border, gold, overlay, blush, is_default, sort
                    FROM themes ORDER BY sort, id
                """.trimIndent())

                val themes = mutableListOf<Theme>()
                var default: Theme? = null

                result.rows.forEach { row ->
                    val theme = Theme(
                        id = (row["id"] as Number).toInt(),
                        name = row["name"] as String,
                        primaryColor = row["primary_color"] as String,
                        primaryForeground = row["primary_foreground"] as String,
                        secondaryColor = row["secondary_color"] as String,
                        secondaryForeground = row["secondary_foreground"] as String,
                        background = row["background"] as String,
                        surface = row["surface"] as String,
                        muted = row["muted"] as String,
                        mutedForeground = row["muted_foreground"] as String,
                        border = row["border"] as String,
                        gold = row["gold"] as String,
                        overlay = row["overlay"] as String,
                        blush = row["blush"] as String,
                        isDefault = (row["is_default"] as Number).toInt() == 1,
                        sort = (row["sort"] as Number).toInt()
                    )
                    themes.add(theme)
                    if (theme.isDefault) default = theme
                }

                val selectedResult = TursoClient.query("""
                    SELECT t.id FROM themes t
                    JOIN app_themes a ON a.default_theme_id = t.id
                    WHERE a.app_id = ? LIMIT 1
                """.trimIndent(), listOf("android"))
                val selectedId = (selectedResult.rows.firstOrNull()?.get("id") as? Number)?.toInt()
                val selected = themes.firstOrNull { it.id == selectedId } ?: default ?: themes.firstOrNull()
                cachedThemes = themes.map { it.copy(isDefault = it.id == selected?.id) }
                defaultTheme = selected
                cachedFromFallback = false
                loadError = null
                _activeTheme.value = defaultTheme
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to load themes from Turso", e)
                loadError = e.message ?: "Could not load themes"
                // Fallback to defaults if Turso fails; cachedFromFallback lets
                // callers retry the network load instead of trusting this list.
                cachedFromFallback = true
                cachedThemes = listOf(
                    Theme(
                        id = 1,
                        name = "Pink",
                        primaryColor = "#e8b4b8",
                        primaryForeground = "#ffffff",
                        secondaryColor = "#fce4ec",
                        secondaryForeground = "#4a2c2e",
                        background = "#fdf8f8",
                        surface = "#ffffff",
                        muted = "#f5e6e6",
                        mutedForeground = "#8b6b6b",
                        border = "#e8b4b8",
                        gold = "#d4a574",
                        overlay = "#00000040",
                        blush = "#ffe4e6",
                        isDefault = true,
                        sort = 1
                    )
                )
                defaultTheme = cachedThemes?.first()
                _activeTheme.value = defaultTheme
            }
        }
    }

    suspend fun getThemes(): List<Theme> = withContext(Dispatchers.IO) {
        if (cachedThemes == null || cachedFromFallback) loadThemesFromTurso()
        cachedThemes ?: emptyList()
    }

    suspend fun getDefaultTheme(): Theme? = withContext(Dispatchers.IO) {
        if (defaultTheme == null) {
            loadThemesFromTurso()
        }
        defaultTheme
    }

    suspend fun setDefaultTheme(themeId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val result = TursoClient.execute(
                "UPDATE app_themes SET default_theme_id = ? WHERE app_id = ?",
                listOf(themeId, "android")
            )
            if (result > 0) {
                // Refresh cache
                loadThemesFromTurso()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }
}
