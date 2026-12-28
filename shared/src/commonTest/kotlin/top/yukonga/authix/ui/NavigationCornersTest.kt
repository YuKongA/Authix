package top.yukonga.authix.ui

import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigationCornersTest {
    @Test fun screenCornersFollowTheHostRatherThanTheWidthClass() {
        val phone = IntSize(1080, 2340)
        val tablet = IntSize(2560, 1600)
        assertTrue(usesScreenCorners(false, phone, phone))
        assertTrue(usesScreenCorners(false, tablet, tablet))
        // A floating or split-screen activity can fill its window without filling the display.
        assertFalse(usesScreenCorners(true, phone, phone))
        assertFalse(usesScreenCorners(true, tablet, tablet))
        assertFalse(usesScreenCorners(false, tablet, IntSize(1280, 1600)))
        assertFalse(usesScreenCorners(false, tablet, IntSize(800, 1600)))
        assertFalse(usesScreenCorners(false, tablet, IntSize(2560, 800)))
    }
}
