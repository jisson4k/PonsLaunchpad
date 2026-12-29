package app.flash.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Launcher icon variants. Each variant is an <activity-alias> on MainActivity with its own
 * MAIN/LAUNCHER filter. MainActivity itself has no LAUNCHER filter, so exactly one alias owns
 * the launcher entry at any time.
 */
object AppIconManager {
    data class Variant(val id: String, val label: String, val alias: String)

    val VARIANTS: List<Variant> = listOf(
        Variant("navy", "Navy", "app.flash.IconNavy"),
        Variant("silver", "Silver", "app.flash.IconSilver"),
        Variant("midnight", "Midnight", "app.flash.IconMidnight"),
        Variant("ice", "Ice", "app.flash.IconIce")
    )

    const val DEFAULT_VARIANT = "navy"

    fun variantFor(id: String?): Variant =
        VARIANTS.firstOrNull { it.id == id } ?: VARIANTS.first()

    /** Pure ordering: the alias to enable first and the aliases to disable after it. */
    fun enableFirstOrder(targetId: String, allIds: List<String> = VARIANTS.map { it.id }): List<String> =
        listOf(targetId) + allIds.filter { it != targetId }

    /**
     * Switches the launcher icon. The new alias is enabled before any old alias is disabled,
     * so the app never has zero launcher entries.
     */
    fun apply(context: Context, targetId: String): Boolean {
        val target = variantFor(targetId)
        val pm = context.packageManager
        return runCatching {
            val order = enableFirstOrder(target.id)
            order.forEachIndexed { index, id ->
                val v = variantFor(id)
                val state = if (index == 0) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, v.alias),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
            true
        }.getOrDefault(false)
    }
}
