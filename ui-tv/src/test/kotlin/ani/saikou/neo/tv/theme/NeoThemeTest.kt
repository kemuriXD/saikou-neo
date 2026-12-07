package ani.saikou.neo.tv.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import ani.saikou.neo.shared.settings.TextSize
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NeoThemeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun handsItsTokensToTheContent() {
        lateinit var seen: Seen
        compose.setContent {
            NeoTheme {
                seen =
                    Seen(
                        ink = NeoTheme.colors.ink,
                        background = MaterialTheme.colorScheme.background,
                        labelSize = NeoTheme.typography.label.fontSize,
                        labelWeight = NeoTheme.typography.label.fontWeight,
                        safeX = NeoTheme.dimensions.safeX,
                    )
            }
        }

        assertEquals(NeoColors().ink, seen.ink)
        assertEquals(seen.ink, seen.background)
        assertEquals(15.sp, seen.labelSize)
        assertEquals(FontWeight.Medium, seen.labelWeight)
        assertEquals(48.dp, seen.safeX)
    }

    @Test
    fun panelsSlideInQuickly() {
        assertEquals(250, NeoDimensions().durationPanelMillis)
    }

    @Test
    fun theFullLookIsTheDefault() {
        lateinit var full: NeoDimensions
        compose.setContent { NeoTheme { full = NeoTheme.dimensions } }

        assertEquals(NeoDimensions(), full)
    }

    @Test
    fun theTextSizeGoesOnTopOfTheTvsFontSize() {
        var size by mutableStateOf(TextSize.DEFAULT)
        var seen = 0f
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.1f)) {
                NeoTheme(textSize = size) { seen = LocalDensity.current.fontScale }
            }
        }
        compose.runOnIdle { assertEquals(1.1f, seen) }

        size = TextSize.LARGE

        compose.runOnIdle { assertEquals(1.1f * 1.15f, seen) }
    }

    @Test
    fun aTvSetPastTheLargestSizeIsHeldToIt() {
        var seen = 0f
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2f)) {
                NeoTheme { seen = LocalDensity.current.fontScale }
            }
        }

        compose.runOnIdle { assertEquals(1.3f, seen) }
    }

    private data class Seen(
        val ink: androidx.compose.ui.graphics.Color,
        val background: androidx.compose.ui.graphics.Color,
        val labelSize: androidx.compose.ui.unit.TextUnit,
        val labelWeight: FontWeight?,
        val safeX: androidx.compose.ui.unit.Dp,
    )
}
