package dev.hy320.launcher

import dev.hy320.launcher.ui.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30])
class BackdropAndPrefsTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun everyThemeRendersWithAndWithoutPhoto() {
        for (theme in Backdrop.themes()) {
            for (photo in listOf("", Backdrop.COUPLE_PHOTO)) {
                for (intensity in 0..2) {
                    val bmp = Backdrop.render(context, theme.id, photo, intensity, 480, 270)
                    assertNotNull("${theme.id} $photo $intensity", bmp)
                    assertEquals(480, bmp!!.width)
                    assertEquals(270, bmp.height)
                }
            }
        }
    }

    @Test fun photoIsVisibleOnTheRight() {
        val plain = Backdrop.render(context, "vinho", "", 1, 480, 270)!!
        val photo = Backdrop.render(context, "vinho", Backdrop.COUPLE_PHOTO, 1, 480, 270)!!
        // Lado direito, à altura dos rostos: a foto muda bastante os pixels
        var diff = 0
        for (x in 300 until 470 step 10) for (y in 40 until 200 step 10) {
            val a = plain.getPixel(x, y); val b = photo.getPixel(x, y)
            diff += Math.abs((a shr 16 and 255) - (b shr 16 and 255)) +
                Math.abs((a shr 8 and 255) - (b shr 8 and 255)) + Math.abs((a and 255) - (b and 255))
        }
        assertTrue("foto visível (diferença $diff)", diff > 17 * 16 * 60)
    }

    @Test fun unreadableUserImageReturnsNull() {
        assertNull(Backdrop.render(context, "vinho", "file:/nao/existe.jpg", 1, 100, 100))
    }

    @Test fun unknownThemeFallsBackToDefault() {
        assertNotNull(Backdrop.render(context, "tema-que-nao-existe", "", 0, 100, 100))
    }

    @Test fun recentsKeepOrderWithoutDuplicatesAndCap() {
        val prefs = Prefs(context)
        repeat(12) { prefs.recordLaunch("app$it") }
        prefs.recordLaunch("app5")
        val r = prefs.recents
        assertEquals("app5", r.first())
        assertEquals(r.size, r.toSet().size)
        assertTrue(r.size <= 8)
    }

    @Test fun favoritesMoveAndHide() {
        val prefs = Prefs(context)
        listOf("a", "b", "c").forEach(prefs::toggleFavorite)
        prefs.moveFavorite("c", -1)
        assertEquals(listOf("a", "c", "b"), prefs.favorites)
        prefs.moveFavorite("a", -1) // já é o primeiro: nada muda
        assertEquals(listOf("a", "c", "b"), prefs.favorites)
        prefs.recordLaunch("c")
        prefs.hide("c")
        assertEquals(listOf("a", "b"), prefs.favorites)
        assertTrue("c" !in prefs.recents)
        assertTrue("c" in prefs.hidden)
    }

    @Test fun defaultsAreWineWithCouplePhoto() {
        val prefs = Prefs(context)
        assertEquals("vinho", prefs.theme)
        assertEquals(Backdrop.COUPLE_PHOTO, prefs.wallpaper)
        assertEquals(1, prefs.photoIntensity)
    }

    @Test fun ownImageChosenBefore20IsKept() {
        context.getSharedPreferences("launcher", 0).edit().putString("wallpaper", "file:/sdcard/x.jpg").commit()
        assertEquals("file:/sdcard/x.jpg", Prefs(context).wallpaper)
    }
}
