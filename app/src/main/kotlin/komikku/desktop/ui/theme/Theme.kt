package komikku.desktop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import eu.kanade.presentation.theme.colorscheme.BaseColorScheme
import eu.kanade.presentation.theme.colorscheme.CatppuccinColorScheme
import eu.kanade.presentation.theme.colorscheme.CloudflareColorScheme
import eu.kanade.presentation.theme.colorscheme.CottoncandyColorScheme
import eu.kanade.presentation.theme.colorscheme.DoomColorScheme
import eu.kanade.presentation.theme.colorscheme.GreenAppleColorScheme
import eu.kanade.presentation.theme.colorscheme.LavenderColorScheme
import eu.kanade.presentation.theme.colorscheme.MatrixColorScheme
import eu.kanade.presentation.theme.colorscheme.MidnightDuskColorScheme
import eu.kanade.presentation.theme.colorscheme.MochaColorScheme
import eu.kanade.presentation.theme.colorscheme.MonochromeColorScheme
import eu.kanade.presentation.theme.colorscheme.NordColorScheme
import eu.kanade.presentation.theme.colorscheme.SapphireColorScheme
import eu.kanade.presentation.theme.colorscheme.StrawberryColorScheme
import eu.kanade.presentation.theme.colorscheme.TachiyomiColorScheme
import eu.kanade.presentation.theme.colorscheme.TakoColorScheme
import eu.kanade.presentation.theme.colorscheme.TealTurqoiseColorScheme
import eu.kanade.presentation.theme.colorscheme.TidalWaveColorScheme
import eu.kanade.presentation.theme.colorscheme.YinYangColorScheme
import eu.kanade.presentation.theme.colorscheme.YotsubaColorScheme
import komikku.desktop.prefs.AppPreferences
import komikku.desktop.prefs.AppTheme
import komikku.desktop.prefs.ThemeMode

private fun AppTheme.scheme(): BaseColorScheme =
    when (this) {
        AppTheme.Default -> TachiyomiColorScheme
        AppTheme.Catppuccin -> CatppuccinColorScheme
        AppTheme.Cloudflare -> CloudflareColorScheme
        AppTheme.Cottoncandy -> CottoncandyColorScheme
        AppTheme.Doom -> DoomColorScheme
        AppTheme.GreenApple -> GreenAppleColorScheme
        AppTheme.Lavender -> LavenderColorScheme
        AppTheme.Matrix -> MatrixColorScheme
        AppTheme.MidnightDusk -> MidnightDuskColorScheme
        AppTheme.Mocha -> MochaColorScheme
        AppTheme.Monochrome -> MonochromeColorScheme
        AppTheme.Nord -> NordColorScheme
        AppTheme.Sapphire -> SapphireColorScheme
        AppTheme.Strawberry -> StrawberryColorScheme
        AppTheme.Tako -> TakoColorScheme
        AppTheme.TealTurqoise -> TealTurqoiseColorScheme
        AppTheme.TidalWave -> TidalWaveColorScheme
        AppTheme.YinYang -> YinYangColorScheme
        AppTheme.Yotsuba -> YotsubaColorScheme
    }

@Composable
fun KomikkuTheme(
    prefs: AppPreferences,
    content: @Composable () -> Unit,
) {
    val mode by prefs.themeMode.flow.collectAsState()
    val theme by prefs.appTheme.flow.collectAsState()
    val amoled by prefs.amoled.flow.collectAsState()
    val dark =
        when (mode) {
            ThemeMode.System -> isSystemInDarkTheme()
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
    val uiScale by prefs.uiScale.flow.collectAsState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides
            androidx.compose.ui.unit.Density(density.density * uiScale.coerceIn(0.5f, 3f), density.fontScale),
    ) {
        MaterialTheme(
            colorScheme = theme.scheme().getColorScheme(dark, amoled, overrideDarkSurfaceContainers = true),
            content = content,
        )
    }
}
