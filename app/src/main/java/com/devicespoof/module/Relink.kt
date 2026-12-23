package com.devicespoof.module

import android.content.Context
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Re-link and repair (Mirage 6.0.0, item D).
 *
 * One action - pull-to-refresh on Home - calls [relink]. It:
 *  1. reads the scope from the LSPosed service (`getScope`),
 *  2. asks for every missing package through `requestScope` (never raw DB writes first),
 *  3. re-publishes the config to the remote prefs,
 *  4. re-binds the pinned slots at boot level (the service.d script) and re-stamps the live data,
 *  5. reads `getRunningTargets`, then hot-reloads every stale target with `hotReloadModule`.
 *
 * If the service is not connected, the old root helper (ScopeTool + busy_timeout) does step 2 as a
 * fallback. Every call is blocking: run it on a background thread.
 */
object Relink {
    data class Out(val ok: Boolean, val message: String, val fixed: Int = 0)

    /** How long we wait for LSPosed to answer one scope request. */
    private const val WAIT_MS = 4000L

    /** The packages Mirage always needs in scope (scope.list). */
    private val FIXED = AutoScope.FIXED

    /**
     * Blocking. [targets] = apps Mirage must reach (the fixed four are always added). Returns a short
     * reason on failure, safe to show in the hero card.
     */
    fun relink(ctx: Context, targets: Collection<String>): Out {
        val svc = RemotePrefs.service
        var fixed = 0
        val wanted = LinkedHashSet<String>()
        wanted.addAll(FIXED)
        for (t in targets) if (Profiles.safe(t)) wanted.add(t)

        // 1+2: scope through the service, DB only as a fallback
        val scopeErr: String?
        if (svc != null) {
            val have = try { svc.scope.toSet() } catch (t: Throwable) { null }
            if (have == null) {
                scopeErr = "scope read failed"
            } else {
                val missing = wanted.filter { it !in have }
                if (missing.isEmpty()) {
                    scopeErr = null
                } else {
                    val latch = CountDownLatch(1)
                    var approved = 0
                    var failure: String? = null
                    try {
                        svc.requestScope(missing, object : XposedService.OnScopeEventListener {
                            override fun onScopeRequestApproved(approvedPackages: MutableList<String>) {
                                approved = approvedPackages.size
                                latch.countDown()
                            }

                            override fun onScopeRequestFailed(message: String) {
                                failure = message
                                latch.countDown()
                            }
                        })
                    } catch (t: Throwable) {
                        failure = t.message ?: t.toString()
                        latch.countDown()
                    }
                    latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
                    fixed += approved
                    scopeErr = failure
                }
            }
        } else {
            scopeErr = scopeThroughRoot(ctx, wanted)
        }
        if (scopeErr != null) return Out(false, scopeErr)

        // 3: config back into the remote prefs (retry: the service binds late after a cold start)
        if (!RemotePrefs.publishFromLocalRetry(ctx, 10)) return Out(false, "config not published")

        // 4: slots + boot script
        val pins = pins(ctx)
        try { Slots.writeBootScript(pins) } catch (_: Throwable) {}

        // 5: hot reload every loaded target that is behind
        val hot = try { hotReloadStale(svc) } catch (_: Throwable) { 0 }
        fixed += hot

        val n = try { svc?.scope?.size } catch (_: Throwable) { null }
        return Out(true, if (n != null) "scope $n" else "scope ok", fixed)
    }

    /** Root fallback: the old ScopeTool path, with the LSPosed database busy_timeout. */
    private fun scopeThroughRoot(ctx: Context, wanted: Set<String>): String? {
        val f = File(ctx.cacheDir, "relink.txt")
        f.writeText(wanted.joinToString("\n") { "+$it" } + "\n")
        f.setReadable(true, false)
        val apk = ctx.applicationInfo.sourceDir
        val out = RootProps.runSu(
            "app_process -Djava.class.path='$apk' /system/bin com.devicespoof.module.ScopeTool '${f.absolutePath}' 2>&1\necho\n"
        )
        f.delete()
        if (out == null) return "root"
        return if (out.contains("MIRAGE_OK")) null
        else Regex("MIRAGE_ERR (.*)").find(out)?.groupValues?.get(1)?.trim() ?: "scope failed"
    }

    /** Pinned slots as `pkg id uid`, for the boot script. */
    fun pins(ctx: Context): List<Triple<String, String, Int>> {
        val out = ArrayList<Triple<String, String, Int>>()
        for (pkg in Profiles.apps(ctx)) {
            val ap = Profiles.get(ctx, pkg) ?: continue
            if (!Profiles.safe(pkg, ap.active)) continue
            out.add(Triple(pkg, ap.active, uidOf(ctx, pkg)))
        }
        return out
    }

    private fun uidOf(ctx: Context, pkg: String): Int = try {
        ctx.packageManager.getApplicationInfo(pkg, 0).uid
    } catch (_: Throwable) {
        0
    }

    /**
     * Hot reloads every running target whose loaded version is older than the module, so a Save applies
     * without a reboot. Blocking, but each target gets at most [WAIT_MS]. Returns how many succeeded.
     */
    fun hotReloadStale(svc: XposedService?): Int {
        if (svc == null) return 0
        val targets: List<HookedTarget> = try { svc.runningTargets } catch (_: Throwable) { return 0 }
        val stale = targets.filter { it.state == HookedTarget.State.STALE }
        if (stale.isEmpty()) return 0
        var ok = 0
        val latch = CountDownLatch(stale.size)
        for (t in stale) {
            try {
                svc.hotReloadModule(t, null, object : XposedService.HotReloadCallback {
                    override fun onHotReloadResult(target: HookedTarget, result: HotReloadResult) {
                        if (result.status == HotReloadResult.Status.SUCCEEDED) ok++
                        latch.countDown()
                    }
                })
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        return ok
    }

    /** Short text for the settings board: how many loaded processes the framework reports. */
    fun runningSummary(svc: XposedService?): String {
        if (svc == null) return ""
        return try {
            val list = svc.runningTargets
            val stale = list.count { it.state == HookedTarget.State.STALE }
            if (list.isEmpty()) T("未挂钩进程", "no hooked process")
            else if (stale == 0) T("已挂钩 ${list.size} 个进程", "${list.size} processes hooked")
            else T("已挂钩 ${list.size}，${stale} 个待刷新", "${list.size} hooked, $stale stale")
        } catch (_: Throwable) {
            ""
        }
    }
}
