package com.devicespoof.module

import android.content.Context
import org.json.JSONObject

/**
 * Short codes (Mirage 6.0.0, item G).
 *
 *  - every phone profile: 3 characters, letters or letter-digit-letter (ABC, A1B)
 *  - every app added to Mirage: 3 digits (123)
 *  - every app profile: 3 digits (456)
 *
 * Codes are never reused: the used set is kept in prefs and only grows. The full name of an app
 * profile is `<appname>-<phoneprofile>-<app>-<appprofile>`, e.g. tiktok-ABC-123-456. It is shown on
 * the profile card, used as the shortcut label and as the backup file name.
 *
 * Pure functions only at the top: every generator takes the used set, so unit tests need no Android.
 */
object Codes {
    /** One JSON object holding the three maps: {"phone":{},"app":{},"prof":{}}. */
    const val KEY = "short_codes"

    private const val PHONE = "phone"
    private const val APP = "app"
    private const val PROF = "prof"

    /** The biggest code we ever hand out (keeps the name compact). */
    const val MAX_NUMBER = 999

    // ---------------------------------------------------------------- pure generators

    /**
     * Pure (unit-tested): the first free phone code. Letters only first (AAA, AAB ...), then
     * letter-digit-letter (A1A ...). Never returns a code in [used]. Throws when the space is full.
     */
    fun newPhoneCode(used: Set<String>): String {
        for (a in 'A'..'Z') for (b in 'A'..'Z') for (c in 'A'..'Z') {
            val s = "$a$b$c"
            if (s !in used) return s
        }
        for (a in 'A'..'Z') for (d in '0'..'9') for (c in 'A'..'Z') {
            val s = "$a$d$c"
            if (s !in used) return s
        }
        throw IllegalStateException("no phone code left")
    }

    /** Pure (unit-tested): the first free 3-digit code from [from] to [MAX_NUMBER]. */
    fun newNumber(used: Set<String>, from: Int = 100): String {
        for (n in from.coerceAtLeast(100)..MAX_NUMBER) {
            val s = n.toString()
            if (s !in used) return s
        }
        throw IllegalStateException("no number code left")
    }

    /** Pure (unit-tested): `tiktok-ABC-123-456`; the app name is lower case, letters and digits only. */
    fun slug(label: String): String {
        val s = label.lowercase().replace(Regex("[^a-z0-9]+"), "")
        return s.ifEmpty { "app" }.take(20)
    }

    /** Pure (unit-tested): the full name of one app profile, e.g. `tiktok-ABC-123-456`. */
    fun fullName(appLabel: String, phoneCode: String, appCode: String, profileCode: String): String =
        "${slug(appLabel)}-${phoneCode.uppercase()}-$appCode-$profileCode"

    /** Pure (unit-tested): a shortcut / UI label for a full name, shortened from the middle. */
    fun shortLabel(fullName: String, max: Int = 24): String {
        if (fullName.length <= max) return fullName
        if (max < 9) return fullName.take(max)
        val app = fullName.substringBefore('-')
        val rest = fullName.substringAfter('-', "")
        val keepApp = (max - rest.length - 2).coerceAtLeast(3)
        return app.take(keepApp) + "…-" + rest
    }

    // ---------------------------------------------------------------- storage

    private fun root(ctx: Context): JSONObject = try {
        JSONObject(SpoofSchema.prefs(ctx).getString(KEY, "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    private fun section(ctx: Context, name: String): JSONObject =
        root(ctx).optJSONObject(name) ?: JSONObject()

    private fun save(ctx: Context, r: JSONObject) {
        SpoofSchema.prefs(ctx).edit().putString(KEY, r.toString()).commit()
    }

    /** All codes handed out so far, in every section: a new code must not be in here. */
    fun used(ctx: Context): Set<String> {
        val r = root(ctx)
        val out = HashSet<String>()
        for (name in listOf(PHONE, APP, PROF)) {
            val o = r.optJSONObject(name) ?: continue
            val it = o.keys()
            while (it.hasNext()) {
                val v = o.optString(it.next(), "")
                if (v.isNotEmpty()) out.add(v)
            }
        }
        return out
    }

    // ---------------------------------------------------------------- phone profiles

    /** The phone profile's code, made and stored the first time it is asked for. */
    fun phone(ctx: Context, profileName: String): String {
        val r = root(ctx)
        val o = r.optJSONObject(PHONE) ?: JSONObject()
        val have = o.optString(profileName, "")
        if (have.isNotEmpty()) return have
        val code = newPhoneCode(used(ctx))
        o.put(profileName, code)
        r.put(PHONE, o)
        save(ctx, r)
        return code
    }

    /** Moves a phone profile's code to its new name (rename keeps the code). */
    fun renamePhone(ctx: Context, oldName: String, newName: String) {
        val r = root(ctx)
        val o = r.optJSONObject(PHONE) ?: JSONObject()
        val code = o.optString(oldName, "")
        if (code.isEmpty()) return
        o.remove(oldName)
        o.put(newName, code)
        r.put(PHONE, o)
        save(ctx, r)
    }

    // ---------------------------------------------------------------- apps and app profiles

    /** The app's 3-digit code, made and stored when the app is added to Mirage. */
    fun app(ctx: Context, pkg: String): String {
        val r = root(ctx)
        val o = r.optJSONObject(APP) ?: JSONObject()
        val have = o.optString(pkg, "")
        if (have.isNotEmpty()) return have
        val code = newNumber(used(ctx))
        o.put(pkg, code)
        r.put(APP, o)
        save(ctx, r)
        return code
    }

    /** An app profile's 3-digit code, made and stored the first time it is asked for. */
    fun profile(ctx: Context, pkg: String, id: String): String {
        val r = root(ctx)
        val o = r.optJSONObject(PROF) ?: JSONObject()
        val k = "$pkg/$id"
        val have = o.optString(k, "")
        if (have.isNotEmpty()) return have
        val code = newNumber(used(ctx))
        o.put(k, code)
        r.put(PROF, o)
        save(ctx, r)
        return code
    }

    /** Drops the code of a deleted app profile. The code itself stays in the used set: never reused. */
    fun forgetProfile(ctx: Context, pkg: String, id: String) {
        val r = root(ctx)
        val o = r.optJSONObject(PROF) ?: return
        if (!o.has("$pkg/$id")) return
        o.remove("$pkg/$id")
        r.put(PROF, o)
        save(ctx, r)
    }

    /**
     * The full name of one app profile (`tiktok-ABC-123-456`). Safe on the main thread: it only reads
     * prefs, and makes a missing code once (a few JSON writes on first use, as the migration).
     */
    fun name(ctx: Context, pkg: String, id: String, appLabel: String, phoneName: String): String {
        val phoneCode = phone(ctx, phoneName)
        val appCode = app(ctx, pkg)
        val profCode = profile(ctx, pkg, id)
        return fullName(appLabel, phoneCode, appCode, profCode)
    }

    /**
     * Migration (first launch of 6.0.0): gives a code to every existing phone profile, app and app
     * profile, so nothing is left without a short name.
     */
    fun migrate(ctx: Context, phoneNames: Collection<String>, apps: Collection<String>,
                profiles: Collection<Triple<String, String, String>>): Int {
        var n = 0
        val before = used(ctx)
        for (p in phoneNames) { if (root(ctx).optJSONObject(PHONE)?.optString(p, "").isNullOrEmpty()) { phone(ctx, p); n++ } }
        for (a in apps) { if (root(ctx).optJSONObject(APP)?.optString(a, "").isNullOrEmpty()) { app(ctx, a); n++ } }
        for ((pkg, id, _) in profiles) {
            if (root(ctx).optJSONObject(PROF)?.optString("$pkg/$id", "").isNullOrEmpty()) { profile(ctx, pkg, id); n++ }
        }
        return if (n == 0 && used(ctx) == before) 0 else n
    }
}
