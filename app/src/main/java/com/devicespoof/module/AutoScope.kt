package com.devicespoof.module

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

/**
 * "All apps in scope": Mirage adds every installed app to its own LSPosed scope (root), and each new
 * app when it is installed, so hardware, web and Build hooks reach apps nobody ticked.
 * Apps on the leave-real list are kept out. LSPosed's own auto-include is switched on as well.
 * A new scope takes hold when each app next starts; a reboot covers everything at once.
 */
object AutoScope {
    const val ON_KEY = "auto_scope"
    const val EXCLUDE_KEY = "scope_exclude"
    const val ADDED_KEY = "scope_added"
    /** The four processes Mirage always needs (scope.list). */
    val FIXED = listOf("android", "com.android.phone", "com.android.settings", "com.android.systemui")
    /** Left real unless the user changes it: Google Play services / Store, root and hook managers. */
    val DEFAULT_EXCLUDE = setOf(
        "com.google.android.gms", "com.android.vending",
        "me.bmax.apatch", "com.topjohnwu.magisk", "me.weishu.kernelsu", "org.lsposed.manager"
    )

    data class Plan(val add: List<String>, val remove: List<String>)

    /** Pure (unit-tested): what to add and remove for the switch state. */
    // The four fixed processes come from scope.list and are never touched. Turning it off removes only
    // what Mirage itself added ([addedBefore]), so apps ticked by hand in LSPosed stay ticked.
    fun plan(installed: Collection<String>, exclude: Set<String>, targets: Set<String>, on: Boolean,
             addedBefore: Set<String> = emptySet(), self: String = SpoofSchema.MODULE_PKG): Plan {
        val apps = installed.filter { it != self && it !in FIXED }.distinct().sorted()
        return if (on) Plan(apps.filter { it !in exclude }, apps.filter { it in exclude && it in addedBefore })
        else Plan(emptyList(), addedBefore.filter { it !in targets && it !in FIXED }.sorted())
    }

    fun excludes(ctx: Context): Set<String> =
        ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE).getStringSet(EXCLUDE_KEY, null) ?: DEFAULT_EXCLUDE

    fun isOn(ctx: Context) = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE).getBoolean(ON_KEY, false)

    fun installed(ctx: Context): List<String> = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getInstalledPackages(0).map { it.packageName }
    } catch (_: Throwable) { emptyList() }

    class Result(val ok: Boolean, val added: Int, val removed: Int, val error: String, val newly: List<String> = emptyList())

    /** Applies the plan through root. Blocking: call off the main thread. */
    fun sync(ctx: Context, targets: Set<String>): Result {
        val on = isOn(ctx)
        val sp = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE)
        val before = sp.getStringSet(ADDED_KEY, emptySet()) ?: emptySet()
        val p = plan(installed(ctx), excludes(ctx), targets, on, before)
        val lines = ArrayList<String>()
        lines.add("auto=" + if (on) "1" else "0")
        p.add.forEach { lines.add("+$it") }
        p.remove.forEach { lines.add("-$it") }
        val r = run(ctx, lines, refresh = true)
        // Remember only rows Mirage itself inserted, so turning it off never drops a hand-ticked app
        if (r.ok) sp.edit().putStringSet(ADDED_KEY, if (on) HashSet(before - p.remove.toSet() + r.newly) else HashSet()).apply()
        return r
    }

    /** Puts one app in Mirage's scope (a sandbox profile was launched), whatever the switch says. */
    fun ensure(ctx: Context, pkg: String): Result = run(ctx, listOf("+$pkg"), true).also { r ->
        if (r.ok && r.newly.isNotEmpty()) { val sp = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE)
            sp.edit().putStringSet(ADDED_KEY, HashSet((sp.getStringSet(ADDED_KEY, emptySet()) ?: emptySet()) + r.newly)).apply() }
    }

    /** Takes an app back out of the scope, only if Mirage put it there. */
    fun release(ctx: Context, pkg: String): Result {
        val sp = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE)
        val added = sp.getStringSet(ADDED_KEY, emptySet()) ?: emptySet()
        if (pkg !in added || pkg in FIXED) return Result(true, 0, 0, "")
        return run(ctx, listOf("-$pkg"), true).also { r -> if (r.ok) sp.edit().putStringSet(ADDED_KEY, HashSet(added - pkg)).apply() }
    }

    /** A newly installed app joins the scope. */
    fun addOne(ctx: Context, pkg: String): Result =
        if (!isOn(ctx) || pkg in excludes(ctx) || pkg == SpoofSchema.MODULE_PKG) Result(true, 0, 0, "")
        else run(ctx, listOf("+$pkg"), true).also { r ->
            if (r.ok) { val sp = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE)
                sp.edit().putStringSet(ADDED_KEY, HashSet((sp.getStringSet(ADDED_KEY, emptySet()) ?: emptySet()) + r.newly)).apply() }
        }

    private fun run(ctx: Context, lines: List<String>, refresh: Boolean): Result {
        val f = File(ctx.cacheDir, "scope_plan.txt")
        val all = ArrayList(lines)
        // Probe: put Mirage itself in, then take it out through LSPosed's own API, which makes LSPosed
        // reload its scope cache right away instead of at the next reboot.
        val probe = refresh && RemotePrefs.service != null
        if (probe) all.add("+" + SpoofSchema.MODULE_PKG)
        f.writeText(all.joinToString("\n") + "\n")
        f.setReadable(true, false)
        val apk = ctx.applicationInfo.sourceDir
        val out = RootProps.runSu(
            "app_process -Djava.class.path='$apk' /system/bin com.devicespoof.module.ScopeTool '${f.absolutePath}' 2>&1\necho\n"
        ) ?: return Result(false, 0, 0, "root")
        f.delete()
        val ok = out.contains("MIRAGE_OK")
        if (ok && probe) try { RemotePrefs.service?.removeScope(listOf(SpoofSchema.MODULE_PKG)) } catch (_: Throwable) {}
        val newly = out.lineSequence().filter { it.startsWith("ADDED ") }.map { it.removePrefix("ADDED ").trim() }
            .filter { it != SpoofSchema.MODULE_PKG }.toList()
        val removed = Regex("removed=(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val err = if (ok) "" else (Regex("MIRAGE_ERR (.*)").find(out)?.groupValues?.get(1) ?: out.takeLast(120)).trim()
        return Result(ok, newly.size, removed, err, newly)
    }
}

/** Adds each newly installed app to Mirage's scope while "All apps in scope" is on. */
class PackageAddedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        val ctx = context.applicationContext
        val replaced = intent.action == Intent.ACTION_PACKAGE_REPLACED
        if (!replaced && (intent.action != Intent.ACTION_PACKAGE_ADDED || intent.getBooleanExtra(Intent.EXTRA_REPLACING, false))) return
        // An updated app keeps its place in the scope (Mirage targets it or it has sandbox profiles)
        val keep = replaced && (pkg in Profiles.apps(ctx) || pkg in (SpoofSchema.prefs(ctx).getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet()))
        if (replaced && !keep) return
        val pending = goAsync()
        Thread {
            try {
                if (keep) AutoScope.ensure(ctx, pkg) else AutoScope.addOne(ctx, pkg)
                // 6.0.0 (E.10): a newly scoped app also gets its Main profile, so it works at once
                if (Profiles.safe(pkg) && Profiles.get(ctx, pkg) == null) {
                    Profiles.put(
                        ctx, pkg,
                        Profiles.AppProfiles("p0", 1, listOf(Profiles.Profile("p0", T("主账号", "Main"))))
                    )
                    Codes.app(ctx, pkg)
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }.start()
    }
}
