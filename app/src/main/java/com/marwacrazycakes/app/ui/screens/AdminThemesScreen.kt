package com.marwacrazycakes.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marwacrazycakes.app.data.Theme
import com.marwacrazycakes.app.data.ThemeRepository
import com.marwacrazycakes.app.ui.theme.Border
import com.marwacrazycakes.app.ui.theme.Card
import com.marwacrazycakes.app.ui.theme.CrimsonText
import com.marwacrazycakes.app.ui.theme.Inter
import com.marwacrazycakes.app.ui.theme.MutedForeground
import com.marwacrazycakes.app.ui.theme.Primary
import com.marwacrazycakes.app.ui.theme.PrimaryForeground
import kotlinx.coroutines.launch

@Composable
fun AdminThemesScreen() {
    var themes by remember { mutableStateOf<List<Theme>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try { themes = ThemeRepository.getThemes() }
        catch (cause: Exception) { error = cause.message ?: "Could not load themes" }
        finally { loading = false }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text("Choose a theme", style = TextStyle(fontFamily = CrimsonText, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Primary))
        if (loading) CircularProgressIndicator(color = Primary)
        error?.let { Text(it, color = Primary) }
        ThemeRepository.loadError?.let { message ->
            Text("Could not load all themes from the database: $message", style = TextStyle(fontFamily = Inter, fontSize = 14.sp, color = MutedForeground))
            androidx.compose.material3.Button(
                onClick = {
                    error = null
                    scope.launch {
                        try {
                            themes = ThemeRepository.getThemes()
                            error = null
                        } catch (cause: Exception) {
                            error = cause.message ?: "Could not reload themes"
                        }
                    }
                }
            ) {
                Text("Try again", color = PrimaryForeground)
            }
        }
        themes.forEach { theme ->
            ThemeOption(theme, saving == theme.id) {
                saving = theme.id
                error = null
                scope.launch {
                    try {
                        if (!ThemeRepository.setDefaultTheme(theme.id)) throw IllegalStateException("Could not save this theme")
                        themes = ThemeRepository.getThemes()
                    } catch (cause: Exception) { error = cause.message ?: "Could not save this theme" }
                    finally { saving = null }
                }
            }
        }
        if (!loading && themes.isEmpty() && error == null) Text("No themes are available.", color = MutedForeground)
      }
    }
}

@Composable
private fun ThemeOption(theme: Theme, isSaving: Boolean, onSelect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
            .border(1.dp, if (theme.isDefault) Primary else Border, RoundedCornerShape(14.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.size(42.dp).clip(CircleShape).background(color(theme.primaryColor)))
            Column(Modifier.weight(1f)) {
                Text(theme.name, style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Primary))
                Text(if (theme.isDefault) "Currently applied" else "Tap to apply", style = TextStyle(fontFamily = Inter, fontSize = 13.sp, color = MutedForeground))
            }
            if (isSaving) CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Primary)
            else if (!theme.isDefault) androidx.compose.material3.Button(onClick = onSelect) {
                Text("Apply", color = PrimaryForeground)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(theme.primaryColor, theme.secondaryColor, theme.background, theme.gold).forEachIndexed { index, hex ->
                Spacer(Modifier.weight(1f).height(24.dp).clip(RoundedCornerShape(5.dp)).background(color(hex)))
            }
        }
    }
}

private fun color(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Primary)
