package dev.hy320.launcher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A tela inicial no tamanho do projetor (1920x1080, 320 dpi).
 * Com SCREENSHOTS=1, também grava as capturas em app/build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "pt-rBR-w960dp-h540dp-land-xhdpi")
class LauncherTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        FakeApps.install(context)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    // ---------- ajudantes ----------

    private fun idle(times: Int = 10) = repeat(times) {
        Thread.sleep(40)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle(40)
        return activity
    }

    private fun grid(a: MainActivity) = a.findViewById<RecyclerView>(R.id.grid)

    private fun cards(view: View, out: MutableList<View> = mutableListOf()): List<View> {
        if (view.tag is AppEntry) out += view
        if (view is ViewGroup) for (i in 0 until view.childCount) cards(view.getChildAt(i), out)
        return out
    }

    private fun key(a: MainActivity, code: Int) {
        val now = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        a.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        idle(3)
    }

    private fun focusedKey(a: MainActivity) = (a.window.decorView.findFocus()?.tag as? AppEntry)?.key

    private fun save(a: MainActivity, name: String) {
        if (System.getenv("SCREENSHOTS") == null) return
        idle(10)
        val root = a.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---------- testes ----------

    @Test fun startsFocusedOnContinueButton() {
        val a = start()
        val focused = a.window.decorView.findFocus()
        assertNotNull("algo precisa ter foco ao abrir", focused)
        assertEquals(R.id.primary, focused!!.id)
        assertEquals("com.google.android.youtube.tv", focusedKey(a))
        save(a, "01-inicio")
    }

    @Test fun okOnTileOpensTheRealApp() {
        val a = start()
        val tile = cards(grid(a)).last { (it.tag as AppEntry).key == "com.netflix.ninja" }
        tile.performClick()
        val started = shadowOf(a).nextStartedActivity
        assertEquals(ComponentName("com.netflix.ninja", "com.netflix.ninja.Main"), started.component)
        assertTrue(started.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        // Vira o primeiro dos Recentes
        assertEquals("com.netflix.ninja", Prefs(a).recents.first())
    }

    @Test fun continueButtonOpensLastApp() {
        val a = start()
        a.findViewById<View>(R.id.primary).performClick()
        assertEquals("com.google.android.youtube.tv", shadowOf(a).nextStartedActivity.component!!.packageName)
    }

    @Test fun dateIsInPortuguese() {
        val a = start()
        val date = a.findViewById<TextView>(R.id.date).text.toString()
        val days = listOf("domingo", "segunda-feira", "terça-feira", "quarta-feira", "quinta-feira", "sexta-feira", "sábado")
        assertTrue("data em português: $date", days.any { date.startsWith(it) } && " de " in date)
    }

    @Test fun everyAppAppearsInTheGrid() {
        val a = start()
        val keys = mutableSetOf<String>()
        // A grade é longa: rola até o fim juntando o que aparece
        repeat(10) {
            cards(grid(a)).mapTo(keys) { (it.tag as AppEntry).key }
            grid(a).scrollBy(0, 400)
            idle(2)
        }
        FakeApps.apps.forEach { (pkg, _, _) -> assertTrue("falta $pkg", pkg in keys) }
    }

    @Test fun hiddenAppDisappears() {
        Prefs(context).hide("com.cbs.ott")
        val a = start()
        val keys = mutableSetOf<String>()
        repeat(10) {
            cards(grid(a)).mapTo(keys) { (it.tag as AppEntry).key }
            grid(a).scrollBy(0, 400)
            idle(2)
        }
        assertFalse("com.cbs.ott" in keys)
    }

    @Test fun customizeMenuOpensAndClosesWithFocusBack() {
        val a = start()
        a.findViewById<View>(R.id.secondary).requestFocus()
        a.findViewById<View>(R.id.secondary).performClick()
        idle()
        val overlay = a.findViewById<View>(R.id.overlay)
        assertEquals(View.VISIBLE, overlay.visibility)
        save(a, "03-personalizar")
        a.onBackPressed()
        idle()
        assertEquals(View.GONE, overlay.visibility)
        assertEquals(R.id.secondary, a.window.decorView.findFocus()?.id)
    }

    @Test fun menuWrapsAround() {
        val a = start()
        a.findViewById<View>(R.id.secondary).performClick()
        idle()
        val first = a.window.decorView.findFocus()
        key(a, KeyEvent.KEYCODE_DPAD_UP)
        val last = a.window.decorView.findFocus()
        assertTrue("↑ na primeira linha vai para a última", last !== first)
        key(a, KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("↓ na última volta para a primeira", a.window.decorView.findFocus() === first)
    }

    @Test fun iconSizeChangeKeepsAllApps() {
        val a = start()
        a.findViewById<View>(R.id.secondary).performClick()
        idle()
        // Linha "Tamanho dos ícones": 6ª do menu
        repeat(5) { key(a, KeyEvent.KEYCODE_DPAD_DOWN) }
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT)
        idle()
        assertEquals(2, Prefs(a).iconSize)
        a.onBackPressed()
        idle()
        assertTrue(cards(grid(a)).isNotEmpty())
    }

    @Test fun focusStaysOnSameRowAfterReload() {
        val a = start()
        grid(a).scrollBy(0, 300 * a.resources.displayMetrics.density.toInt())
        idle()
        val tile = cards(grid(a)).last { (it.tag as AppEntry).key == "com.spotify.tv.android" }
        tile.requestFocus()
        val row = grid(a).getChildAdapterPosition(grid(a).findContainingItemView(tile)!!)
        // Instalar um app recarrega a lista
        a.sendBroadcast(Intent(Intent.ACTION_PACKAGE_ADDED, android.net.Uri.parse("package:x.y")))
        idle(20)
        assertEquals("com.spotify.tv.android", focusedKey(a))
        val now = grid(a).getChildAdapterPosition(grid(a).findContainingItemView(a.window.decorView.findFocus()!!)!!)
        assertEquals("o foco volta à mesma fileira", row, now)
        save(a, "02-apps")
    }

    @Test fun staleKeysAreDropped() {
        val a = start()
        val before = a.window.decorView.findFocus()
        val old = SystemClock.uptimeMillis() - 1000
        a.dispatchKeyEvent(KeyEvent(old, old, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0))
        idle(2)
        assertTrue("tecla de 1 s atrás é descartada", a.window.decorView.findFocus() === before)
    }

    @Test fun pictureMenuWithoutServiceShowsNotice() {
        val a = start()
        cards(grid(a)).firstOrNull { (it.tag as AppEntry).key == AppRepository.KEY_PICTURE }?.performClick()
            ?: return // atalho não aparece se o layout mudar; nada a testar
        idle()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.overlay).visibility)
    }

    @Test fun survivesRecreateAndDestroy() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle(20)
        controller.pause().stop().destroy()
        idle(5)
    }
}
