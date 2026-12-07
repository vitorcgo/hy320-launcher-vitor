package dev.hy320.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * Apps de TV de mentira para os testes. Com a variável BANNERS apontando para
 * uma pasta de PNGs 320x180 (nome = 3º campo), usa esses banners; senão, cores lisas.
 */
object FakeApps {
    val apps = listOf(
        Triple("com.google.android.youtube.tv", "YouTube", "youtube"),
        Triple("com.netflix.ninja", "Netflix", "netflix"),
        Triple("com.spotify.tv.android", "Spotify", "spotify"),
        Triple("com.crunchyroll.crunchyroid", "Crunchyroll", "crunchyroll"),
        Triple("com.cbs.ott", "Paramount+", "paramount"),
        Triple("com.android.vending", "Google Play Store", "playstore"),
        Triple("com.android.chrome", "Chrome", "chrome"),
        Triple("com.google.android.youtube.tvmusic", "YouTube Music", "ytmusic"),
        Triple("tv.twitch.android.app", "Twitch", "twitch"),
        Triple("com.plexapp.android", "Plex", "plex"),
        Triple("org.xbmc.kodi", "Kodi", "kodi"),
        Triple("org.videolan.vlc", "VLC", "vlc"),
        Triple("deezer.android.tv", "Deezer", "deezer"),
        Triple("com.google.android.apps.photos", "Google Fotos", "fotos"),
        Triple("com.google.android.youtube.tvkids", "YouTube Kids", "ytkids"),
    )

    fun install(context: Context, recents: List<String> = apps.take(5).map { it.first }) {
        val pm = shadowOf(context.packageManager)
        val dir = System.getenv("BANNERS")?.let(::File)
        apps.forEachIndexed { i, (pkg, label, file) ->
            val component = ComponentName(pkg, "$pkg.Main")
            val bannerId = 0x7f0a0000 + i
            val bitmap = dir?.let { BitmapFactory.decodeFile(File(it, "$file.png").path) }
                ?: Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.HSVToColor(floatArrayOf(i * 24f, 0.7f, 0.8f)))
                }
            pm.addDrawableResolution(pkg, bannerId, BitmapDrawable(context.resources, bitmap))
            pm.addOrUpdateActivity(ActivityInfo().apply {
                packageName = pkg
                name = component.className
                nonLocalizedLabel = label
                exported = true
                banner = bannerId
                applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
            })
            pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            })
        }
        context.getSharedPreferences("launcher", 0).edit()
            .putString("recents", recents.joinToString("\n"))
            .commit()
    }
}
