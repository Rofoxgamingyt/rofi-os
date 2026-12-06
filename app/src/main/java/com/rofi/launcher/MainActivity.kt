package com.rofi.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.Toast
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(17, 17, 18)
    private val panelColor = Color.rgb(31, 31, 33)
    private val primaryText = Color.rgb(245, 245, 245)
    private val secondaryText = Color.rgb(155, 155, 160)

    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var appGrid: GridLayout
    private lateinit var favoritesBar: LinearLayout
    private val favoritePackages = linkedSetOf<String>()
    private lateinit var searchField: EditText
    private var apps: List<ResolveInfo> = emptyList()

    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            if (::clockView.isInitialized) {
                clockView.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                dateView.text = SimpleDateFormat("EEEE, d. MMMM", Locale.GERMANY).format(Date())
            }
            clockHandler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        favoritePackages.addAll(getSharedPreferences("rofi_settings", MODE_PRIVATE).getStringSet("favorites", emptySet()) ?: emptySet())
        buildScreen()
        loadApps()
        clockHandler.post(clockRunnable)
    }

    override fun onResume() {
        super.onResume()
        if (::appGrid.isInitialized) loadApps()
    }

    override fun onDestroy() {
        clockHandler.removeCallbacks(clockRunnable)
        super.onDestroy()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(16))
            setBackgroundColor(backgroundColor)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(22), 0, dp(26))
        }

        clockView = TextView(this).apply {
            text = "--:--"
            textSize = 64f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        dateView = TextView(this).apply {
            textSize = 15f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
        }
        header.addView(clockView)
        header.addView(dateView)
        root.addView(header)

        val favoritesTitle = TextView(this).apply {
            text = "FAVORITEN"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(secondaryText)
            setPadding(dp(2), 0, 0, dp(10))
        }
        root.addView(favoritesTitle)

        val favoritesScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        favoritesBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        favoritesScroll.addView(favoritesBar)
        root.addView(favoritesScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(78)
        ))

        searchField = EditText(this).apply {
            hint = "Apps durchsuchen"
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
            textSize = 15f
            isSingleLine = true
            background = roundedBackground(panelColor, 18)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        root.addView(searchField, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))

        val sectionTitle = TextView(this).apply {
            text = "ALLE APPS"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(24), 0, dp(14))
        }
        root.addView(sectionTitle)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        appGrid = GridLayout(this).apply {
            columnCount = 4
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }
        scroll.addView(appGrid)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val footer = TextView(this).apply {
            text = "ROFI OS  •  0.2.0"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(105, 105, 110))
            setPadding(0, dp(14), 0, dp(4))
        }
        root.addView(footer)

        searchField.addTextChangedListener(SimpleTextWatcher { filterApps(it) })
        setContentView(root)
    }

    private fun loadApps() {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(launcherIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.getDefault()) }
        filterApps(searchField.text?.toString().orEmpty())
    }

    private fun filterApps(query: String) {
        if (!::appGrid.isInitialized) return
        appGrid.removeAllViews()
        val filtered = apps.filter {
            it.loadLabel(packageManager).toString().contains(query.trim(), ignoreCase = true)
        }
        val width = (resources.displayMetrics.widthPixels - dp(44)) / 4

        filtered.forEach { info ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(8), dp(3), dp(12))
                isClickable = true
                isFocusable = true
                background = roundedBackground(Color.TRANSPARENT, 14)
                setOnClickListener { launchApp(info) }
                setOnLongClickListener {
                    toggleFavorite(info)
                    true
                }
            }

            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            item.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))

            val label = TextView(this).apply {
                text = info.loadLabel(packageManager).toString()
                textSize = 11f
                setTextColor(primaryText)
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(7), 0, 0)
            }
            item.addView(label, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
            ))

            val params = GridLayout.LayoutParams().apply {
                this.width = width
                height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
            appGrid.addView(item, params)
        }
        renderFavorites()
    }

    private fun toggleFavorite(info: ResolveInfo) {
        val packageName = info.activityInfo.packageName
        if (favoritePackages.contains(packageName)) {
            favoritePackages.remove(packageName)
            Toast.makeText(this, "Aus Favoriten entfernt", Toast.LENGTH_SHORT).show()
        } else {
            if (favoritePackages.size >= 6) {
                Toast.makeText(this, "Maximal 6 Favoriten", Toast.LENGTH_SHORT).show()
                return
            }
            favoritePackages.add(packageName)
            Toast.makeText(this, "Zu Favoriten hinzugefügt", Toast.LENGTH_SHORT).show()
        }
        getSharedPreferences("rofi_settings", MODE_PRIVATE).edit()
            .putStringSet("favorites", favoritePackages.toSet()).apply()
        renderFavorites()
    }

    private fun renderFavorites() {
        if (!::favoritesBar.isInitialized) return
        favoritesBar.removeAllViews()
        val favoriteApps = apps.filter { favoritePackages.contains(it.activityInfo.packageName) }
        favoriteApps.forEach { info ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener { launchApp(info) }
                setOnLongClickListener {
                    toggleFavorite(info)
                    true
                }
            }
            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            item.addView(icon, LinearLayout.LayoutParams(dp(34), dp(34)))
            val label = TextView(this).apply {
                text = info.loadLabel(packageManager).toString()
                textSize = 9f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            item.addView(label, LinearLayout.LayoutParams(dp(58), dp(18)))
            favoritesBar.addView(item)
        }
    }

    private fun launchApp(info: ResolveInfo) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(info.activityInfo.packageName, info.activityInfo.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun roundedBackground(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
