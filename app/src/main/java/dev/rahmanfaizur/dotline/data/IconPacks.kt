package dev.rahmanfaizur.dotline.data

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An installed icon pack. */
data class IconPack(val packageName: String, val label: String)

/**
 * Icon packs in the common format most packs ship (the one Nova, ADW and others read): an
 * appfilter.xml mapping each app's component to a drawable in the pack. Only the pack the user
 * picks is opened, and only to read its icons.
 */
class IconPacks(private val context: Context) {

    /** Every installed pack, by name. */
    fun installed(): List<IconPack> {
        val pm = context.packageManager
        return ACTIONS.flatMap { action ->
            runCatching { pm.queryIntentActivities(Intent(action), 0) }.getOrDefault(emptyList())
        }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != context.packageName }
            .map { IconPack(it.first, it.second) }
            .sortedBy { it.label.lowercase() }
    }

    /** A pack, read and ready to hand out icons. */
    class Loaded internal constructor(
        val packageName: String,
        private val res: Resources,
        private val byComponent: Map<String, String>,
        private val byPackage: Map<String, String>,
    ) {
        private val ids = HashMap<String, Int>()

        /** The pack's icon for this app, or null if the pack doesn't draw it. */
        @SuppressLint("DiscouragedApi") // Packs name their icons; looking them up by name is the format.
        fun icon(component: ComponentName, densityDpi: Int): Drawable? {
            val name = byComponent[component.flattenToString()] ?: byPackage[component.packageName] ?: return null
            val id = synchronized(ids) { ids.getOrPut(name) { res.getIdentifier(name, "drawable", packageName) } }
            if (id == 0) return null
            return runCatching { res.getDrawableForDensity(id, densityDpi, null) }.getOrNull()
        }
    }

    /** Reads [packageName]'s appfilter; null if it isn't installed or has none. */
    @SuppressLint("DiscouragedApi")
    fun load(packageName: String): Loaded? = runCatching {
        val res = context.packageManager.getResourcesForApplication(packageName)
        val parser: XmlPullParser = res.getIdentifier("appfilter", "xml", packageName).takeIf { it != 0 }
            ?.let { res.getXml(it) }
            ?: XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(context.createPackageContext(packageName, 0).assets.open("appfilter.xml"), null)
            }
        val byComponent = HashMap<String, String>()
        val byPackage = HashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
            val component = parser.getAttributeValue(null, "component") ?: continue
            val drawable = parser.getAttributeValue(null, "drawable") ?: continue
            // "ComponentInfo{com.app/com.app.MainActivity}"
            val flat = component.substringAfter('{', "").substringBefore('}', "")
            val cn = ComponentName.unflattenFromString(flat) ?: continue
            byComponent[cn.flattenToString()] = drawable
            byPackage.putIfAbsent(cn.packageName, drawable)
        }
        Loaded(packageName, res, byComponent, byPackage)
    }.getOrNull()

    private companion object {
        /** How packs announce themselves (different launchers' names for the same format). */
        val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.gau.go.launcherex.theme",
            "app.lawnchair.icons.THEMED_ICON",
        )
    }
}
