package com.devicespoof.module

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * One picker for the whole app: a full-height dark sheet with a drag handle, a title, a sticky
 * search box with a clear button, optional filter chips, and a single list. Rows have a badge
 * (flag emoji or brand letter), a title, a subtitle, a tick for the current pick, and optional
 * children that open inline under the row (a country's carriers). Tapping a row with no children
 * picks it and closes.
 */
class PickerSheet(private val act: Activity) {

    class Item(
        val badge: String,
        val title: String,
        val subtitle: String = "",
        /** Extra words matched by search (codes, other-language names). */
        val keywords: String = "",
        /** Chip this row belongs to (null = shown under every chip). */
        val chip: String? = null,
        val selected: Boolean = false,
        val children: List<Item> = emptyList(),
        val onPick: (() -> Unit)? = null,
        /** Brand logo (white vector) shown instead of the letter badge. */
        val iconRes: Int = 0,
        /** Letter badge colour when there is no logo. */
        val badgeColor: Int? = null,
        /** App icon, loaded lazily (target-app lists). */
        val iconLoader: (() -> android.graphics.drawable.Drawable?)? = null,
        /** Identity in multi-select mode (package name). */
        val key: String = ""
    )

    private val BG = Color.parseColor("#14171D")
    private val CARD = Color.parseColor("#1A1D24")
    private val BORDER = Color.parseColor("#2C3240")
    private val INPUT = Color.parseColor("#0F1115")
    private val ACCENT = Color.parseColor("#4F8CFF")
    private val ACCENT_LIGHT = Color.parseColor("#8FB4FF")
    private val WHITE = Color.parseColor("#F2F5FA")
    private val MUTED = Color.parseColor("#8A93A6")
    private val SEL = Color.parseColor("#1F2A40")

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density + 0.5f).toInt()
    private fun round(color: Int, r: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(r).toFloat(); setColor(color); if (stroke != null) setStroke(dp(1), stroke)
    }

    /**
     * [allChip], when given, is the chip that shows every row (e.g. "All").
     * Multi-select: pass [picked] (keys ticked at start) and [onDone]; rows toggle instead of closing,
     * a bottom bar offers Clear, Select shown and Done. [pickedChip] names the chip that shows only ticked rows.
     */
    fun show(title: String, hint: String, items: List<Item>, chips: List<String> = emptyList(), startChip: String? = null, allChip: String? = null,
             picked: Set<String>? = null, onDone: ((Set<String>) -> Unit)? = null, pickedChip: String? = null) {
        val multi = picked != null && onDone != null
        val ticks = LinkedHashSet<String>(picked ?: emptySet())
        val iconCache = HashMap<String, android.graphics.drawable.Drawable?>()
        val dlg = Dialog(act, android.R.style.Theme_DeviceDefault_NoActionBar)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        // Full screen, edge to edge: the status bar and the navigation bar / keyboard pad the page, nothing sits under them
        root.setOnApplyWindowInsetsListener { v, insets ->
            var top: Int; var bottom: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime() or android.view.WindowInsets.Type.displayCutout())
                top = i.top; bottom = i.bottom
            } else {
                top = insets.systemWindowInsetTop
                bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(dp(14), dp(10) + top, dp(14), dp(8) + bottom)
            insets
        }
        // title row
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(act).apply {
            text = title; textSize = 18f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(act).apply {
            text = "✕"; textSize = 18f; setTextColor(MUTED); setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener { dlg.dismiss() }
        })
        root.addView(head)

        // search
        val searchRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(INPUT, 12, BORDER)
            setPadding(dp(12), 0, dp(6), 0)
        }
        searchRow.addView(TextView(act).apply { text = "⌕"; textSize = 16f; setTextColor(MUTED) })
        val search = EditText(act).apply {
            this.hint = hint; textSize = 14f; setTextColor(WHITE); setHintTextColor(MUTED)
            isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT; background = null
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        searchRow.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clear = TextView(act).apply {
            text = "✕"; textSize = 14f; setTextColor(MUTED); setPadding(dp(8), dp(8), dp(8), dp(8)); visibility = View.GONE
            setOnClickListener { search.setText("") }
        }
        searchRow.addView(clear)
        root.addView(searchRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        // chips
        var chip: String? = startChip ?: chips.firstOrNull()
        val chipViews = ArrayList<TextView>()
        lateinit var rebuild: () -> Unit
        if (chips.isNotEmpty()) {
            val hs = HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false }
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in chips) {
                val tv = TextView(act).apply {
                    text = c; textSize = 13f; setPadding(dp(14), dp(7), dp(14), dp(7))
                    setOnClickListener { chip = c; rebuild() }
                }
                chipViews.add(tv)
                row.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
            }
            hs.addView(row)
            root.addView(hs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        }

        // list
        val countTv = TextView(act).apply { textSize = 11f; setTextColor(MUTED); setPadding(dp(4), dp(10), 0, dp(4)) }
        root.addView(countTv)
        val list = ListView(act).apply { divider = null; selector = ColorDrawable(Color.TRANSPARENT); isVerticalScrollBarEnabled = false }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val empty = TextView(act).apply {
            text = T("没有匹配结果", "Nothing matches"); textSize = 13f; setTextColor(MUTED); gravity = Gravity.CENTER
            setPadding(0, dp(30), 0, dp(30)); visibility = View.GONE
        }
        root.addView(empty)

        // rows: parent items, plus children of the open parent
        data class Row(val item: Item, val child: Boolean)
        val rows = ArrayList<Row>()
        var openItem: Item? = null
        var query = ""

        fun matches(it: Item, parts: List<String>): Boolean {
            if (parts.isEmpty()) return true
            val hay = (it.title + " " + it.subtitle + " " + it.keywords).lowercase()
            return parts.all { p -> hay.contains(p) }
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int): Any = rows[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val r = rows[position]
                val it = r.item
                val line = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(if (r.child) 44 else 10), dp(9), dp(10), dp(9))
                    val on = if (multi) it.key in ticks else it.selected
                    background = if (on) round(SEL, 12) else null
                }
                if (!r.child) {
                    val icon = if (it.iconLoader != null) iconCache.getOrPut(it.key) { try { it.iconLoader?.invoke() } catch (_: Throwable) { null } } else null
                    val badge: View = when {
                        icon != null -> android.widget.ImageView(act).apply {
                            setImageDrawable(icon); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        }
                        it.iconRes != 0 -> android.widget.ImageView(act).apply {
                            setImageResource(it.iconRes); setColorFilter(WHITE)
                            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                            setPadding(dp(8), dp(8), dp(8), dp(8)); background = round(CARD, 10, BORDER)
                        }
                        else -> TextView(act).apply {
                            text = it.badge; gravity = Gravity.CENTER
                            val emoji = it.badge.isNotEmpty() && it.badge.codePointAt(0) > 0x2000
                            textSize = if (emoji) 22f else 15f
                            setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
                            background = when {
                                emoji -> null
                                it.badgeColor != null -> round(it.badgeColor ?: CARD, 10)
                                else -> round(CARD, 10, BORDER)
                            }
                        }
                    }
                    line.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
                }
                val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(act).apply {
                    text = it.title; textSize = if (r.child) 14f else 15f
                    val on = if (multi) it.key in ticks else it.selected
                    setTextColor(if (on) ACCENT_LIGHT else WHITE)
                    if (on) setTypeface(typeface, Typeface.BOLD)
                })
                if (it.subtitle.isNotEmpty()) col.addView(TextView(act).apply {
                    text = it.subtitle; textSize = 12f; setTextColor(MUTED)
                })
                line.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val tail = when {
                    multi -> if (it.key in ticks) "●" else "○"
                    it.selected && it.children.isEmpty() -> "✓"
                    it.children.isNotEmpty() -> if (openItem === it) "⌃" else "⌄"
                    else -> ""
                }
                if (tail.isNotEmpty()) line.addView(TextView(act).apply {
                    text = tail; textSize = if (multi) 20f else 16f
                    setTextColor(if ((multi && it.key in ticks) || (!multi && it.selected)) ACCENT else MUTED)
                })
                return line
            }
        }
        list.adapter = adapter

        // multi-select bottom bar: Clear · Select shown · Done
        var doneBtn: TextView? = null
        if (multi) {
            val bar = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(4)) }
            fun barBtn(label: String, primary: Boolean, click: () -> Unit) = TextView(act).apply {
                text = label; textSize = 14f; gravity = Gravity.CENTER
                setTextColor(if (primary) Color.WHITE else WHITE); setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = if (primary) round(ACCENT, 12) else round(CARD, 12, BORDER)
                setOnClickListener { click() }
            }
            bar.addView(barBtn(T("清空", "Clear"), false) { ticks.clear(); rebuild() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
            bar.addView(barBtn(T("全选显示的", "Select shown"), false) {
                rows.filter { !it.child }.forEach { ticks.add(it.item.key) }; rebuild()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
            val d = barBtn(T("完成", "Done"), true) { onDone?.invoke(LinkedHashSet(ticks)); dlg.dismiss() }
            doneBtn = d
            bar.addView(d, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
            root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        rebuild = {
            val parts = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            for ((i, tv) in chipViews.withIndex()) {
                val on = chips[i] == chip
                tv.setTextColor(if (on) Color.WHITE else MUTED)
                tv.background = if (on) round(ACCENT, 16) else round(CARD, 16, BORDER)
            }
            rows.clear()
            // While searching, chips don't filter: a search covers everything
            val pool = items.filter {
                when {
                    parts.isNotEmpty() || chip == null || chip == allChip -> true
                    multi && chip == pickedChip -> it.key in ticks
                    else -> it.chip == null || it.chip == chip || it.chip.split("|").contains(chip)
                }
            }
            for (it in pool) {
                val childHits = it.children.filter { c -> matches(c, parts) }
                if (!matches(it, parts) && childHits.isEmpty()) continue
                rows.add(Row(it, false))
                val open = openItem === it || (parts.isNotEmpty() && childHits.isNotEmpty() && !matches(it, parts))
                if (open) for (c in (if (matches(it, parts)) it.children else childHits)) rows.add(Row(c, true))
            }
            val parents = rows.count { !it.child }
            countTv.text = if (multi) T("$parents 项 · 已选 ${ticks.size}", "$parents shown · ${ticks.size} ticked") else T("$parents 项", "$parents shown")
            doneBtn?.text = T("完成 · ${ticks.size}", "Done · ${ticks.size}")
            empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            adapter.notifyDataSetChanged()
        }

        list.setOnItemClickListener { _, _, position, _ ->
            val r = rows[position]
            if (multi) {
                val k = r.item.key
                if (!ticks.add(k)) ticks.remove(k)
                rebuild(); return@setOnItemClickListener
            }
            if (!r.child && r.item.children.isNotEmpty()) {
                // one carrier only: pick it straight away
                if (r.item.children.size == 1) {
                    r.item.children[0].onPick?.invoke(); dlg.dismiss(); return@setOnItemClickListener
                }
                openItem = if (openItem === r.item) null else r.item
                rebuild()
            } else {
                r.item.onPick?.invoke()
                dlg.dismiss()
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                clear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                rebuild()
            }
        })

        rebuild()
        // scroll to the current pick
        val selIdx = rows.indexOfFirst { it.item.selected }
        if (selIdx > 2) list.setSelection(selIdx - 2)

        dlg.setContentView(root)
        dlg.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(BG))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            try {
                w.statusBarColor = Color.TRANSPARENT
                w.navigationBarColor = Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    w.setDecorFitsSystemWindows(false)
                } else {
                    @Suppress("DEPRECATION")
                    w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
                }
            } catch (_: Throwable) {}
            try { w.attributes = w.attributes.apply { windowAnimations = android.R.style.Animation_Activity } } catch (_: Throwable) {}
        }
        dlg.show()
        root.requestApplyInsets()
    }
}
