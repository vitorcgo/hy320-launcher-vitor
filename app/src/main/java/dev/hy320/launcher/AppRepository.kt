package dev.hy320.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.provider.Settings
import java.text.Collator
import java.util.Locale

data class AppEntry(
    val key: String,
    val label: String,
    val image: Drawable?,
    /** null = ação interna do launcher (ex.: Personalizar). */
    val intent: Intent?,
    val isShortcut: Boolean = false,
)

/** Lê os apps instalados que podem ser abertos e monta os atalhos do sistema. */
object AppRepository {

    const val KEY_SETTINGS = "__settings__"
    const val KEY_WIFI = "__wifi__"
    const val KEY_BLUETOOTH = "__bluetooth__"
    const val KEY_INPUTS = "__inputs__"
    // Ações internas do launcher (sem intent)
    const val KEY_PICTURE = "__picture__"
    const val KEY_CUSTOMIZE = "__customize__"
    const val KEY_ALL_APPS = "__apps__"

    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val byPackage = LinkedHashMap<String, AppEntry>()

        // Apps de TV (leanback) têm prioridade: usam banner horizontal
        for (ri in query(pm, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == context.packageName || pkg in byPackage) continue
            byPackage[pkg] = toEntry(pm, ri, Intent.CATEGORY_LEANBACK_LAUNCHER)
        }
        // Apps de celular que não têm versão TV
        for (ri in query(pm, Intent.CATEGORY_LAUNCHER)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == context.packageName || pkg in byPackage) continue
            byPackage[pkg] = toEntry(pm, ri, Intent.CATEGORY_LAUNCHER)
        }

        val collator = Collator.getInstance(Locale("pt", "BR"))
        return byPackage.values.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /** Atalhos fixos da fileira do topo. Só inclui os que existem neste aparelho. */
    fun shortcuts(context: Context): List<AppEntry> {
        val pm = context.packageManager
        fun shortcut(key: String, labelRes: Int, iconRes: Int, intent: Intent?): AppEntry? {
            if (intent != null) {
                val ri = pm.resolveActivity(intent, 0) ?: return null
                if (!ri.activityInfo.exported) return null
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return AppEntry(key, context.getString(labelRes), context.getDrawable(iconRes), intent, isShortcut = true)
        }
        return listOfNotNull(
            shortcut(KEY_SETTINGS, R.string.settings, R.drawable.ic_settings, Intent(Settings.ACTION_SETTINGS)),
            shortcut(KEY_WIFI, R.string.wifi, R.drawable.ic_wifi, Intent(Settings.ACTION_WIFI_SETTINGS)),
            shortcut(KEY_BLUETOOTH, R.string.bluetooth, R.drawable.ic_bluetooth, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
            shortcut(KEY_INPUTS, R.string.inputs, R.drawable.ic_input, hdmiIntent(pm)),
            shortcut(KEY_PICTURE, R.string.picture, R.drawable.ic_picture, null),
            shortcut(KEY_CUSTOMIZE, R.string.customize, R.drawable.ic_customize, null),
        )
    }

    /**
     * Seletor de entradas (HDMI) do fabricante. Cada placa Allwinner usa um
     * nome; o primeiro que existir neste aparelho vence.
     */
    fun hdmiIntent(pm: PackageManager): Intent? {
        for ((pkg, activity) in HDMI_CANDIDATES) {
            val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(pkg, activity))
            val ri = pm.resolveActivity(intent, 0)
            if (ri != null && ri.activityInfo.exported) return intent
        }
        for ((pkg, _) in HDMI_CANDIDATES) {
            pm.getLaunchIntentForPackage(pkg)?.let { return it }
        }
        return null
    }

    private val HDMI_CANDIDATES = listOf(
        "com.softwinner.awsource" to "com.softwinner.awsource.MainActivity",
        "com.softwinner.awlivetv" to "com.softwinner.awlivetv.MainActivity",
        "com.softwinner.vis" to "com.softwinner.vis.VideoInputActivity",
    )

    private fun query(pm: PackageManager, category: String): List<ResolveInfo> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

    private fun toEntry(pm: PackageManager, ri: ResolveInfo, category: String): AppEntry {
        val info = ri.activityInfo
        val image = info.loadBanner(pm)
            ?: info.applicationInfo.loadBanner(pm)
            ?: ri.loadIcon(pm)
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(category)
            .setComponent(ComponentName(info.packageName, info.name))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return AppEntry(info.packageName, ri.loadLabel(pm).toString(), image, intent)
    }
}
