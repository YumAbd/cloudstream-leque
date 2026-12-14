#!/usr/bin/env python3
"""CloudXtream 5.0.28: Settings in the app's look.

- Every Settings icon sits on a small rounded tile in its own colour (the same palette as the menu
  and the Movie screens); before, all icons were plain white.
- Section headers in the sky → violet gradient, a little bolder.
- The dark themes use the app's navy background and surfaces (Settings, Extensions and the other
  Compose screens no longer look grey next to the Movie / Live TV screens).
"""
from pathlib import Path
import sys

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path("upstream").resolve()
files = {}


def read(path):
    return files[path] if path in files else (ROOT / path).read_text(encoding="utf8")


def patch(path, before, after):
    current = read(path)
    count = current.count(before)
    if count != 1:
        sys.exit("FAIL: 5.0.28 settings anchor count=" + str(count) + " in " + path + ": " + before[:70])
    files[path] = current.replace(before, after, 1)


W = "shared/src/commonMain/kotlin/com/mihon/presentation/settings/widget/"

# ---------------------------------------------------------------- coloured icon tiles
p = W + "BasePreferenceWidget.kt"
patch(p, """import androidx.compose.foundation.layout.sizeIn
""", """import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
""")
patch(p, """        if (icon != null) {
            Box(
                modifier = Modifier.padding(start = PrefsHorizontalPadding, end = 8.dp),
                content = { icon() },
            )
        }""", """        if (icon != null) {
            // CloudXtream: the icon on a rounded tile in its own colour.
            val tint = cxIconColor(title)
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .padding(start = PrefsHorizontalPadding, end = 4.dp)
                    .size(40.dp)
                    .background(tint.copy(alpha = 0.16f), shape)
                    .border(1.dp, tint.copy(alpha = 0.45f), shape),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tint) { icon() }
            }
        }""")
patch(p, """internal val TrailingWidgetBuffer = 16.dp""", """/** CloudXtream palette: every setting keeps the same colour (chosen from its title). */
private val CxPalette = listOf(
    Color(0xFF38BDF8), Color(0xFFFB7185), Color(0xFFA78BFA), Color(0xFFFBBF24), Color(0xFF34D399),
    Color(0xFFF472B6), Color(0xFF2DD4BF), Color(0xFF60A5FA), Color(0xFFFB923C), Color(0xFFC084FC),
)

fun cxIconColor(title: String?): Color =
    CxPalette[((title ?: "").hashCode() and Int.MAX_VALUE) % CxPalette.size]

internal val TrailingWidgetBuffer = 16.dp""")

# The icon takes the tile's colour unless a screen asks for a colour of its own.
p = W + "TextPreferenceWidget.kt"
patch(p, """    iconTint: Color = MaterialTheme.colorScheme.onBackground,""", """    iconTint: Color = Color.Unspecified,""")
patch(p, """                    tint = iconTint,""", """                    tint = if (iconTint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else iconTint,""")

# ---------------------------------------------------------------- gradient section headers
p = W + "PreferenceGroupHeader.kt"
patch(p, """        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = PrefsHorizontalPadding),
            style = MaterialTheme.typography.bodyMedium,
        )""", """        Text(
            text = title,
            modifier = Modifier.padding(horizontal = PrefsHorizontalPadding),
            style = MaterialTheme.typography.titleSmall.copy(
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(androidx.compose.ui.graphics.Color(0xFF38BDF8), androidx.compose.ui.graphics.Color(0xFF818CF8), androidx.compose.ui.graphics.Color(0xFFC084FC))
                ),
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            ),
        )""")

# ---------------------------------------------------------------- navy dark themes
p = "shared/src/commonMain/kotlin/com/lagradost/cloudstream4/theme/Theme.kt"
patch(p, """    val csColors = modeToTheme(mode, primaryColor)""", """    val csColors = modeToTheme(mode, primaryColor).let { c ->
        // CloudXtream: the dark themes (not pure black / Material You) use the app's navy.
        if (c.isLight || mode == CloudStreamThemeMode.Amoled || mode == CloudStreamThemeMode.AmoledLight || mode == CloudStreamThemeMode.Dynamic) c
        else c.copy(
            background = Color(0xFF050C15),
            surface = Color(0xFF0B1726),
            surfaceVariant = Color(0xFF132538),
            surfaceContainer = Color(0xFF0F1E30),
        )
    }""")

for path, source in files.items():
    (ROOT / path).write_text(source, encoding="utf8")
print("PASS: 5.0.28 settings look", len(files), "files")
