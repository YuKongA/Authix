package top.yukonga.authix.ui

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigationCornersTest {
    @Test fun railRequiresEnoughSafeWidthAndALandscapeOrTabletWindow() {
        assertFalse(useNavigationRail(412.dp, 915.dp, 412.dp))
        assertFalse(useNavigationRail(600.dp, 720.dp, 600.dp))
        assertTrue(useNavigationRail(600.dp, 719.dp, 600.dp))
        assertFalse(useNavigationRail(640.dp, 360.dp, 599.dp))
        assertTrue(useNavigationRail(840.dp, 1200.dp, 840.dp))
        assertFalse(adaptiveLayout(1199.dp, 800.dp, 1199.dp).expandRail)
        assertTrue(adaptiveLayout(1200.dp, 800.dp, 1200.dp).expandRail)
    }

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
