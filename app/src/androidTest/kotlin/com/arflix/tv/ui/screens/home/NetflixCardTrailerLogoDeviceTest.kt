package com.arflix.tv.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class NetflixCardTrailerLogoDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun expandedCardKeepsTheClearlogoCompact() {
        val args = InstrumentationRegistry.getArguments()
        val logo = args.getString("trailerLogo")
        assumeTrue("A test logo URL is required", !logo.isNullOrBlank())
        val item = MediaItem(157336, "Interstellar", overview = "A team of explorers travel beyond this galaxy.")
        val focus = HomeFocusState(0, 0).apply { userHasNavigated = true }
        compose.setContent {
            CompositionLocalProvider(LocalDeviceType provides DeviceType.TV) {
                NetflixTvHomeRowsLayer(
                    listOf(Category("logo_test", "Movies", listOf(item, MediaItem(2, "Next title")))),
                    mapOf("MOVIE_157336" to requireNotNull(logo)), focus, 24.dp, emptyMap(), true, {}, {},
                    NetflixHomeContent(null, null, item), { false }, {}
                )
            }
        }
        val node = compose.onNodeWithTag("netflix_logo_MOVIE_157336", useUnmergedTree = true)
        node.assertIsDisplayed()
        compose.waitUntil(8_000) {
            val pixels = node.captureToImage().toPixelMap()
            var white = 0
            for (y in 2 until pixels.height - 2 step 2) for (x in 4 until pixels.width - 2 step 2) {
                val pixel = pixels[x, y]
                if (pixel.red > 0.8f && pixel.green > 0.8f && pixel.blue > 0.8f) white++
            }
            white > 20
        }
        val before = node.fetchSemanticsNode().boundsInRoot
        val density = compose.density
        assertTrue(before.width <= with(density) { 160.dp.toPx() } + 1)
        assertTrue(before.height <= with(density) { 56.dp.toPx() } + 1)
        capture("expanded-card-clearlogo.png")
    }

    private fun capture(name: String) {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .takeScreenshot(File(compose.activity.getExternalFilesDir(null), name))
    }

}
