package com.rofi.launcher

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Chronometer
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(17, 17, 18)
    private val panelColor = Color.rgb(31, 31, 33)
    private val tileColor = Color.rgb(43, 43, 46)
    private val primaryText = Color.rgb(245, 245, 245)
    private val secondaryText = Color.rgb(155, 155, 160)

    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var favoritesBar: LinearLayout
    private val favoritePackages = linkedSetOf<String>()
    private var apps: List<ResolveInfo> = emptyList()
    private var quickDialog: Dialog? = null
    private var downY = 0f
    private var flashlightOn = false
    private var brightnessPermissionRequested = false
    private var appGridColumns = 4

    private val clockHandler = android.os.Handler(android.os.Looper.getMainLooper())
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
        favoritePackages.addAll(
            getSharedPreferences("rofi_settings", MODE_PRIVATE)
                .getStringSet("favorites", emptySet()) ?: emptySet()
        )
        appGridColumns = getSharedPreferences("rofi_settings", MODE_PRIVATE)
            .getInt("app_grid_columns", 4).coerceIn(3, 5)
        buildHome()
        loadApps()
        clockHandler.post(clockRunnable)
    }

    override fun onResume() {
        super.onResume()
        brightnessPermissionRequested = false
        if (::favoritesBar.isInitialized) {
            loadApps()
            refreshQuickPanelIfOpen()
        }
    }

    override fun onDestroy() {
        clockHandler.removeCallbacks(clockRunnable)
        super.onDestroy()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) downY = event.rawY
        val result = super.dispatchTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) {
            val upward = downY - event.rawY
            val startsNearBottom = downY > resources.displayMetrics.heightPixels - dp(180)
            if (startsNearBottom && upward > dp(95) && quickDialog?.isShowing != true) {
                showQuickSettings()
            }
        }
        return result
    }

    private fun buildHome() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(30), dp(24), dp(24))
            setBackgroundColor(backgroundColor)
        }

        val topLabel = TextView(this).apply {
            text = "ROFI"
            setOnClickListener { showRofiMenu() }
            setOnLongClickListener { showRofiMenu(); true }
            textSize = 12f
            letterSpacing = 0.28f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
        }
        root.addView(topLabel)

        val spacerTop = View(this)
        root.addView(spacerTop, LinearLayout.LayoutParams(1, 0, 1f))

        clockView = TextView(this).apply {
            text = "--:--"
            textSize = 72f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        dateView = TextView(this).apply {
            textSize = 15f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
        }
        clockView.setOnClickListener { openSystemIntent(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), "Uhr") }
        clockView.setOnLongClickListener { showStopwatch(); true }
        dateView.setOnClickListener { openCategoryApp(Intent.CATEGORY_APP_CALENDAR, "Kalender") }
        root.addView(clockView)
        root.addView(dateView)

        val favoritesTitle = TextView(this).apply {
            text = "FAVORITEN"
            textSize = 10f
            letterSpacing = 0.18f
            setTextColor(secondaryText)
            setPadding(dp(2), 0, 0, dp(12))
        }
        val favoritesSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(42), 0, dp(10))
        }
        favoritesSection.addView(favoritesTitle)
        val favoritesScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        favoritesBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        favoritesScroll.addView(favoritesBar)
        favoritesSection.addView(favoritesScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(82)
        ))
        root.addView(favoritesSection)

        val appsButton = actionButton("▦", "ALLE APPS")
        appsButton.setOnClickListener { showAppDrawer() }
        root.addView(appsButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(58)
        ).apply { topMargin = dp(12) })

        val toolsButton = actionButton("◈", "ROFI MENÜ")
        toolsButton.setOnClickListener { showRofiMenu() }
        root.addView(toolsButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(8) })

        val gestureHint = TextView(this).apply {
            text = "NACH OBEN WISCHEN · KONTROLLZENTRUM"
            textSize = 9f
            letterSpacing = 0.08f
            setTextColor(Color.rgb(105, 105, 110))
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(4))
        }
        root.addView(gestureHint)
        val bottomSpacer = View(this)
        root.addView(bottomSpacer, LinearLayout.LayoutParams(1, 0, 0.7f))

        setContentView(root)
    }

    private fun loadApps() {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(launcherIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.getDefault()) }
        renderFavorites()
    }

    private fun renderFavorites() {
        if (!::favoritesBar.isInitialized) return
        favoritesBar.removeAllViews()
        apps.filter { favoritePackages.contains(it.activityInfo.packageName) }.forEach { info ->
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
            item.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
            val label = TextView(this).apply {
                text = info.loadLabel(packageManager).toString()
                textSize = 9f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            item.addView(label, LinearLayout.LayoutParams(dp(62), dp(20)))
            favoritesBar.addView(item)
        }
        if (favoritesBar.childCount == 0) {
            val empty = TextView(this).apply {
                text = "Halte eine App in der App-Übersicht gedrückt, um sie hier abzulegen."
                textSize = 12f
                setTextColor(secondaryText)
            }
            favoritesBar.addView(empty)
        }
    }

    private fun showAppDrawer() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(18))
            setBackgroundColor(backgroundColor)
        }
        val header = TextView(this).apply {
            text = "ALLE APPS"
            textSize = 22f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(18))
        }
        root.addView(header)
        val search = EditText(this).apply {
            hint = "Apps durchsuchen"
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
            textSize = 15f
            isSingleLine = true
            background = roundedBackground(panelColor, 16)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        root.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val grid = GridLayout(this).apply { columnCount = appGridColumns }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        fun render(query: String) {
            grid.removeAllViews()
            val width = (resources.displayMetrics.widthPixels - dp(44)) / appGridColumns
            apps.filter {
                it.loadLabel(packageManager).toString().contains(query.trim(), true)
            }.forEach { info ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(3), dp(12), dp(3), dp(12))
                    setOnClickListener {
                        dialog.dismiss()
                        launchApp(info)
                    }
                    setOnLongClickListener {
                        toggleFavorite(info)
                        true
                    }
                }
                val icon = ImageView(this).apply {
                    setImageDrawable(info.loadIcon(packageManager))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                item.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)))
                val label = TextView(this).apply {
                    text = info.loadLabel(packageManager).toString()
                    textSize = 10f
                    setTextColor(primaryText)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(6), 0, 0)
                }
                item.addView(label, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
                ))
                grid.addView(item, GridLayout.LayoutParams().apply {
                    this.width = width
                })
            }
        }
        render("")
        search.addTextChangedListener(SimpleTextWatcher { render(it) })
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setStatusBarColor(backgroundColor)
            setNavigationBarColor(backgroundColor)
        }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun launchApp(info: ResolveInfo) {
        try {
            val intent = packageManager.getLaunchIntentForPackage(info.activityInfo.packageName)
            if (intent != null) startActivity(intent)
            else Toast.makeText(this, "App konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "App konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
        }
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

    private fun showQuickSettings() {
        if (quickDialog?.isShowing == true) return
        val dialog = Dialog(this)
        quickDialog = dialog
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(24))
            background = roundedTopBackground(panelColor, 28)
        }

        val handle = View(this).apply {
            background = roundedBackground(Color.rgb(95, 95, 100), 8)
        }
        content.addView(handle, LinearLayout.LayoutParams(dp(38), dp(4)).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(18)
        })

        val title = TextView(this).apply {
            text = "Kontrollzentrum"
            textSize = 23f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        content.addView(title)
        val subtitle = TextView(this).apply {
            text = SimpleDateFormat("EEEE, d. MMMM", Locale.GERMANY).format(Date())
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(3), 0, dp(18))
        }
        content.addView(subtitle)

        val grid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        addQuickTile(grid, "◉", "WLAN", "Internet") { openInternetPanel() }
        addQuickTile(grid, "▴", "Mobile Daten", "Internet") { openInternetPanel() }
        addQuickTile(grid, "ᛒ", "Bluetooth", "Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        addQuickTile(grid, "✈", "Flugmodus", "System") { openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        addQuickTile(grid, "☼", "Taschenlampe", if (flashlightOn) "Ein" else "Aus") { toggleFlashlight() }
        addQuickTile(grid, "◐", "Nicht stören", "System") { toggleDoNotDisturb() }
        addQuickTile(grid, "▤", "Akku", "Energiesparen") { openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) }
        addQuickTile(grid, "⟳", "Display", "Anzeige") { openSettings(Settings.ACTION_DISPLAY_SETTINGS) }
        content.addView(grid)

        addSliderSection(content, "Helligkeit", 255, getBrightness()) { value ->
            if (Settings.System.canWrite(this)) {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(10, 255))
            } else if (!brightnessPermissionRequested) {
                brightnessPermissionRequested = true
                Toast.makeText(this, "Bitte ROFI die Berechtigung für Helligkeit geben", Toast.LENGTH_LONG).show()
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    openSettings(Settings.ACTION_DISPLAY_SETTINGS)
                }
            }
        }
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        addSliderSection(content, "Lautstärke", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            audio.getStreamVolume(AudioManager.STREAM_MUSIC)) { value ->
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
        }

        val close = actionButton("×", "SCHLIESSEN").apply {
            setOnClickListener { dialog.dismiss() }
        }
        content.addView(close, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        ).apply { topMargin = dp(16) })

        dialog.setContentView(content)
        dialog.setOnDismissListener { quickDialog = null }
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.45f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(610))
            setGravity(Gravity.BOTTOM)
            navigationBarColor = panelColor
        }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(610))
        dialog.window?.setGravity(Gravity.BOTTOM)
    }

    private fun addQuickTile(grid: GridLayout, symbol: String, label: String, detail: String, action: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBackground(tileColor, 18)
            setPadding(dp(14), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val glyph = TextView(this).apply {
            text = symbol
            textSize = 22f
            setTextColor(primaryText)
            gravity = Gravity.CENTER
        }
        tile.addView(glyph, LinearLayout.LayoutParams(dp(38), dp(42)))
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        labels.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        labels.addView(TextView(this).apply {
            text = detail
            textSize = 10f
            setTextColor(secondaryText)
        })
        tile.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        grid.addView(tile, GridLayout.LayoutParams().apply {
            width = 0
            height = dp(66)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        })
    }

    private fun addSliderSection(parent: LinearLayout, label: String, max: Int, initial: Int, changed: (Int) -> Unit) {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(12), dp(4), 0)
        }
        section.addView(TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(secondaryText)
        })
        val slider = SeekBar(this).apply {
            this.max = max.coerceAtLeast(1)
            progress = initial.coerceIn(0, this.max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) changed(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        section.addView(slider)
        parent.addView(section)
    }

    private fun getBrightness(): Int = try {
        Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    } catch (_: Exception) { 128 }

    private fun openInternetPanel() {
        openPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIFI_SETTINGS)
    }

    private fun openPanel(panelAction: String, fallback: String) {
        try {
            startActivity(Intent(panelAction))
        } catch (_: Exception) {
            openSettings(fallback)
        }
    }

    private fun openSettings(action: String) {
        try { startActivity(Intent(action)) }
        catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun toggleFlashlight() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 41)
            return
        }
        try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            if (cameraId == null) {
                Toast.makeText(this, "Keine Taschenlampe gefunden", Toast.LENGTH_SHORT).show()
                return
            }
            flashlightOn = !flashlightOn
            manager.setTorchMode(cameraId, flashlightOn)
            Toast.makeText(this, if (flashlightOn) "Taschenlampe eingeschaltet" else "Taschenlampe ausgeschaltet", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Taschenlampe konnte nicht geschaltet werden", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            toggleFlashlight()
        }
    }

    private fun toggleDoNotDisturb() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.isNotificationPolicyAccessGranted) {
            Toast.makeText(this, "Bitte ROFI den Nicht-stören-Zugriff erlauben", Toast.LENGTH_LONG).show()
            openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return
        }
        try {
            val current = manager.currentInterruptionFilter
            manager.setInterruptionFilter(
                if (current == NotificationManager.INTERRUPTION_FILTER_NONE)
                    NotificationManager.INTERRUPTION_FILTER_ALL
                else NotificationManager.INTERRUPTION_FILTER_NONE
            )
        } catch (_: Exception) {
            openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }
    }

    private fun refreshQuickPanelIfOpen() {
        // System panels update themselves when reopened; the custom panel remains ready for the next gesture.
    }

    private fun actionButton(symbol: String, label: String): LinearLayout {
        val button = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBackground(panelColor, 18)
            isClickable = true
            isFocusable = true
        }
        button.addView(TextView(this).apply {
            text = symbol
            textSize = 19f
            setTextColor(primaryText)
        })
        button.addView(TextView(this).apply {
            text = label
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(primaryText)
            setPadding(dp(10), 0, 0, 0)
        })
        return button
    }

    private fun roundedBackground(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun roundedTopBackground(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadii = floatArrayOf(
                dp(radiusDp).toFloat(), dp(radiusDp).toFloat(),
                dp(radiusDp).toFloat(), dp(radiusDp).toFloat(),
                0f, 0f, 0f, 0f
            )
        }


    private fun showRofiMenu() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = roundedBackground(panelColor, 24)
        }
        root.addView(TextView(this).apply {
            text = "ROFI"
            textSize = 25f
            letterSpacing = 0.12f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "Dein Smartphone. Deine Oberfläche."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, 0, 0, dp(18))
        })
        fun menuItem(title: String, detail: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBackground(tileColor, 16)
                setPadding(dp(15), dp(12), dp(15), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss(); action() }
            }
            item.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(primaryText)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            item.addView(TextView(this).apply {
                text = detail
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            root.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
        menuItem("Hintergrundbild", "Hintergrund des Android-Startbildschirms ändern") { openSystemIntent(Intent(Intent.ACTION_SET_WALLPAPER), "Hintergrundbild") }
        menuItem("Ton & Vibration", "Klingeltöne, Medienlautstärke und Vibration verwalten") { openSettings("android.settings.SOUND_SETTINGS") }
        menuItem("Standort", "Standortdienste und Standortzugriff verwalten") { openSettings("android.settings.LOCATION_SOURCE_SETTINGS") }
        menuItem("Speicher", "Speicherplatz und Speicherverwaltung öffnen") { openSettings("android.settings.INTERNAL_STORAGE_SETTINGS") }
        menuItem("Datum & Uhrzeit", "Zeitzone, Uhrzeit und Datumsformat einstellen") { openSettings("android.settings.DATE_SETTINGS") }
        menuItem("Bedienungshilfen", "Systemweite Bedienungshilfen konfigurieren") { openSettings("android.settings.ACCESSIBILITY_SETTINGS") }
        menuItem("Sprache & Eingabe", "Sprache, Tastatur und Eingabemethoden verwalten") { openSettings("android.settings.INPUT_METHOD_SETTINGS") }
        menuItem("Sicherheit", "Sperrbildschirm und Sicherheitsoptionen öffnen") { openSettings(Settings.ACTION_SECURITY_SETTINGS) }
        menuItem("App-Berechtigungen", "Zugriffsrechte installierter Apps verwalten") { openSettings("android.settings.MANAGE_APPLICATIONS_SETTINGS") }
        menuItem("Standard-Apps", "Standardbrowser, Telefon- und andere Apps festlegen") { openSettings("android.settings.MANAGE_DEFAULT_APPS_SETTINGS") }
        menuItem("Bildschirm übertragen", "Verfügbare Cast- und Bildschirmfreigabeoptionen öffnen") { openSettings("android.settings.CAST_SETTINGS") }
        menuItem("Drucken", "Druckdienste und Druckaufträge verwalten") { openSettings("android.settings.ACTION_PRINT_SETTINGS") }
        menuItem("NFC", "NFC-Einstellungen öffnen, sofern vorhanden") { openSettings("android.settings.NFC_SETTINGS") }
        menuItem("Datennutzung", "Mobilen Datenverbrauch anzeigen") { openSettings("android.settings.DATA_USAGE_SETTINGS") }
        menuItem("VPN", "VPN-Verbindungen verwalten") { openSettings("android.settings.VPN_SETTINGS") }
        menuItem("Hotspot", "Mobiler Hotspot und Tethering") { openSettings("android.settings.TETHER_SETTINGS") }
        menuItem("Bildschirm-Timeout", "Automatische Displaysperre konfigurieren") { openSettings("android.settings.DISPLAY_SETTINGS") }
        menuItem("ROFI App-Info", "Berechtigungen, Speicher und Benachrichtigungen für ROFI") { openSystemIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")), "ROFI App-Info") }
        menuItem("Text-Werkzeug", "Zeichen, Wörter und Absätze zählen") { showTextTools() }
        menuItem("Prozent-Rechner", "Prozentwert und prozentuale Änderung berechnen") { showPercentageCalculator() }
        menuItem("ROFI Notes", "Notizen lokal auf diesem Gerät speichern") { showNotes() }
        menuItem("Einheiten umrechnen", "Länge, Gewicht und Temperatur umrechnen") { showUnitConverter() }
        menuItem("Zufallszahl", "Eine Zufallszahl mit eigenem Zahlenbereich erzeugen") { showRandomNumber() }
        menuItem("Termin erstellen", "Einen Termin im Kalender anlegen") { createCalendarEvent() }
        menuItem("Teilen", "Text oder einen Link über Android teilen") { shareContent() }
        menuItem("Sprachsuche", "Eine Suche per Sprache starten") { startVoiceSearch() }
        menuItem("Websuche", "Das Internet direkt aus ROFI durchsuchen") { showWebSearch() }
        menuItem("Kalender", "Deinen Android-Kalender öffnen") { openCategoryApp(Intent.CATEGORY_APP_CALENDAR, "Kalender") }
        menuItem("Uhr & Wecker", "Uhr, Wecker und Timer-App öffnen") { openCategoryApp("android.intent.category.APP_CLOCK", "Uhr") }
        menuItem("Kamera", "Kamera-App starten") { openSystemIntent(Intent(MediaStore.ACTION_IMAGE_CAPTURE), "Kamera") }
        menuItem("Telefon", "Telefon-App mit Wähltastatur öffnen") { openSystemIntent(Intent(Intent.ACTION_DIAL), "Telefon") }
        menuItem("Kontakte", "Gespeicherte Kontakte öffnen") { openCategoryApp(Intent.CATEGORY_APP_CONTACTS, "Kontakte") }
        menuItem("Dateien", "Dateimanager öffnen") { openCategoryApp(Intent.CATEGORY_APP_FILES, "Dateien") }
        menuItem("Musik", "Musik-App öffnen") { openCategoryApp(Intent.CATEGORY_APP_MUSIC, "Musik") }
        menuItem("E-Mail", "E-Mail-App öffnen") { openCategoryApp(Intent.CATEGORY_APP_EMAIL, "E-Mail") }
        menuItem("Browser", "Standardbrowser starten") { openCategoryApp(Intent.CATEGORY_APP_BROWSER, "Browser") }
        menuItem("Karten", "Karten- oder Navigations-App öffnen") { openCategoryApp(Intent.CATEGORY_APP_MAPS, "Karten") }
        menuItem("Galerie", "Fotos und Videos ansehen") { openCategoryApp(Intent.CATEGORY_APP_GALLERY, "Galerie") }
        menuItem("Akku & Gerät", "Akkustand, Temperatur und Speicherübersicht") { showDeviceDashboard() }
        menuItem("Einstellungen", "ROFI-Oberfläche und Gesten konfigurieren") { showLauncherSettings() }
        menuItem("Taschenrechner", "Grundrechenarten direkt in ROFI") { showCalculator() }
        menuItem("Timer", "Countdown direkt in ROFI starten") { showTimer() }
        menuItem("Stoppuhr", "Zeit messen und pausieren") { showStopwatch() }
        menuItem("App-Übersicht", "Rastergröße und App-Suche einstellen") { showLauncherSettings() }
        menuItem("Benachrichtigungen", "Android-Benachrichtigungseinstellungen öffnen") {
            openSettings("android.settings.APP_NOTIFICATION_SETTINGS")
        }
        menuItem("Systemeinstellungen", "Alle Android-Systemeinstellungen öffnen") {
            openSettings(Settings.ACTION_SETTINGS)
        }
        menuItem("Über ROFI", "ROFI OS 0.6.1 · Gesture Edition") { showAbout() }
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            .apply { topMargin = dp(8) })
        val menuScroll = ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER; addView(root) }
        dialog.setContentView(menuScroll)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
        }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun openCategoryApp(category: String, label: String) {
        openSystemIntent(Intent(Intent.ACTION_MAIN).addCategory(category), label)
    }

    private fun openSystemIntent(intent: Intent, label: String) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "$label konnte nicht geöffnet werden.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showWebSearch() {
        val field = EditText(this).apply { hint = "Suchbegriff eingeben"; setSingleLine(true); setTextColor(primaryText); setHintTextColor(secondaryText) }
        android.app.AlertDialog.Builder(this).setTitle("ROFI WEB-SUCHE")
            .setMessage("Suche über deine verfügbare Such-App oder den Browser.")
            .setView(field).setNegativeButton("Abbrechen", null)
            .setPositiveButton("Suchen") { _, _ ->
                val query = field.text.toString().trim()
                if (query.isNotEmpty()) openSystemIntent(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query), "Websuche")
            }.show()
    }
    private fun showUnitConverter() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val value = EditText(this).apply { hint = "Wert eingeben"; inputType = 8194; setTextColor(primaryText) }
        val kind = android.widget.Spinner(this)
        kind.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Kilometer → Meilen","Meilen → Kilometer","Kilogramm → Pfund","Pfund → Kilogramm","Celsius → Fahrenheit","Fahrenheit → Celsius"))
        val result = TextView(this).apply { setTextColor(primaryText); textSize = 16f; setPadding(0, dp(12), 0, dp(4)) }
        box.addView(value); box.addView(kind); box.addView(result)
        android.app.AlertDialog.Builder(this).setTitle("ROFI EINHEITEN").setView(box)
            .setNegativeButton("Schließen", null).setPositiveButton("Umrechnen", null).create().also { dialog ->
                dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
                    val n = value.text.toString().replace(",", ".").toDoubleOrNull()
                    if (n == null) result.text = "Bitte eine gültige Zahl eingeben." else {
                        val out = when (kind.selectedItemPosition) { 0 -> n * 0.621371; 1 -> n / 0.621371; 2 -> n * 2.20462; 3 -> n / 2.20462; 4 -> n * 9 / 5 + 32; else -> (n - 32) * 5 / 9 }
                        result.text = String.format(Locale.getDefault(), "Ergebnis: %.3f", out)
                    }
                } }
                dialog.show()
            }
    }

    private fun showRandomNumber() {
        val minField = EditText(this).apply { hint = "Minimum"; setText("1"); inputType = 2; setTextColor(primaryText) }
        val maxField = EditText(this).apply { hint = "Maximum"; setText("100"); inputType = 2; setTextColor(primaryText) }
        val result = TextView(this).apply { setTextColor(primaryText); textSize = 22f; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(12)) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), 0, dp(18), 0); addView(minField); addView(maxField); addView(result) }
        android.app.AlertDialog.Builder(this).setTitle("ROFI ZUFALLSZAHL").setView(box)
            .setNegativeButton("Schließen", null).setPositiveButton("Generieren", null).create().also { d ->
                d.setOnShowListener { d.getButton(-1).setOnClickListener {
                    val a = minField.text.toString().toLongOrNull(); val b = maxField.text.toString().toLongOrNull()
                    if (a == null || b == null || a > b) result.text = "Zahlenbereich ungültig."
                    else result.text = java.util.concurrent.ThreadLocalRandom.current().nextLong(a, if (b == Long.MAX_VALUE) b else b + 1).toString()
                } }; d.show()
            }
    }

    private fun createCalendarEvent() {
        val intent = Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
        openSystemIntent(intent, "Kalender")
    }

    private fun shareContent() {
        val field = EditText(this).apply { hint = "Text oder Link eingeben"; setTextColor(primaryText); minLines = 2 }
        android.app.AlertDialog.Builder(this).setTitle("ROFI TEILEN").setView(field)
            .setNegativeButton("Abbrechen", null).setPositiveButton("Teilen") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, field.text.toString())
                startActivity(Intent.createChooser(send, "Mit App teilen"))
            }.show()
    }

    private fun startVoiceSearch() {
        val intent = Intent("android.speech.action.RECOGNIZE_SPEECH").putExtra("android.speech.extra.LANGUAGE_MODEL", "free_form")
        openSystemIntent(intent, "Sprachsuche")
    }
    private fun showNotes() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
            background = roundedBackground(panelColor, 22)
        }
        root.addView(TextView(this).apply {
            text = "ROFI NOTES"
            textSize = 20f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        root.addView(TextView(this).apply {
            text = "Deine Notizen werden lokal auf diesem Gerät gespeichert."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(12))
        })
        val editor = EditText(this).apply {
            hint = "Notiz eingeben ..."
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
            textSize = 14f
            gravity = Gravity.TOP or Gravity.START
            minLines = 8
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = roundedBackground(tileColor, 14)
            setText(getSharedPreferences("rofi_notes", MODE_PRIVATE).getString("content", "") ?: "")
        }
        root.addView(editor, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(210)
        ))
        val save = actionButton("✓", "NOTIZ SPEICHERN").apply {
            setOnClickListener {
                getSharedPreferences("rofi_notes", MODE_PRIVATE).edit()
                    .putString("content", editor.text.toString()).apply()
                Toast.makeText(this@MainActivity, "Notiz gespeichert", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        root.addView(save, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
            .apply { topMargin = dp(12) })
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showDeviceDashboard() {
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = battery?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        val temp = battery?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val voltage = battery?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        val totalGb = stat.totalBytes / (1024.0 * 1024 * 1024)
        val freeGb = stat.availableBytes / (1024.0 * 1024 * 1024)
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            background = roundedBackground(panelColor, 22)
        }
        root.addView(TextView(this).apply {
            text = "AKKU & GERÄT"
            textSize = 20f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        val details = buildString {
            append("\nAkku: ").append(if (percent >= 0) "$percent %" else "Nicht verfügbar")
            append("\nStatus: ").append(if (charging) "Wird geladen" else "Nicht am Laden")
            append("\nTemperatur: ").append(if (temp >= 0) String.format(Locale.getDefault(), "%.1f °C", temp / 10f) else "Nicht verfügbar")
            append("\nSpannung: ").append(if (voltage > 0) "$voltage mV" else "Nicht verfügbar")
            append("\n\nSpeicher belegt: ").append(String.format(Locale.getDefault(), "%.1f GB", totalGb - freeGb))
            append("\nSpeicher frei: ").append(String.format(Locale.getDefault(), "%.1f GB", freeGb))
            append("\nGesamtspeicher: ").append(String.format(Locale.getDefault(), "%.1f GB", totalGb))
        }
        root.addView(TextView(this).apply {
            text = details
            textSize = 14f
            setTextColor(primaryText)
            setLineSpacing(dp(5).toFloat(), 1f)
            setPadding(0, dp(12), 0, dp(18))
        })
        val batterySettings = actionButton("↗", "AKKU-EINSTELLUNGEN").apply {
            setOnClickListener { dialog.dismiss(); openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) }
        }
        root.addView(batterySettings, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            .apply { topMargin = dp(8) })
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showLauncherSettings() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = roundedBackground(backgroundColor, 24)
        }
        root.addView(TextView(this).apply {
            text = "EINSTELLUNGEN"
            textSize = 25f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        root.addView(TextView(this).apply {
            text = "ROFI OS PERSONALISIEREN"
            textSize = 10f
            letterSpacing = 0.16f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(20))
        })
        fun section(title: String, description: String, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBackground(panelColor, 18)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            card.addView(TextView(this).apply {
                text = title
                textSize = 15f
                setTextColor(primaryText)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            card.addView(TextView(this).apply {
                text = description
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, 0)
            })
            root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(9) })
        }
        section("Startbildschirm", "Rastergröße und App-Anordnung ändern") { showGridOptions() }
        section("Gestensteuerung", "ROFI-Wischgeste und Android-Systemgesten") {
            android.app.AlertDialog.Builder(this).setTitle("ROFI-Gesten")
                .setMessage("Vom unteren Bildschirmrand nach oben wischen: ROFI-Kontrollzentrum öffnen. Android verwaltet weiterhin die systemweiten Navigationsgesten.")
                .setPositiveButton("OK", null).show()
        }
        section("Benachrichtigungen", "Benachrichtigungen und App-Berechtigungen verwalten") { openSettings("android.settings.APP_NOTIFICATION_SETTINGS") }
        section("Anzeige", "Helligkeit und Bildschirmoptionen") { openSettings(Settings.ACTION_DISPLAY_SETTINGS) }
        section("Datenschutz & Sicherheit", "Android-Berechtigungen und Sicherheitsoptionen") { openSettings(Settings.ACTION_SECURITY_SETTINGS) }
        section("System", "Weitere Android-Einstellungen") { openSettings(Settings.ACTION_SETTINGS) }
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun showGridOptions() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            background = roundedBackground(panelColor, 22)
        }
        root.addView(TextView(this).apply { text = "APP-RASTER"; textSize = 19f; setTextColor(primaryText) })
        root.addView(TextView(this).apply { text = "Spalten in der App-Übersicht"; textSize = 12f; setTextColor(secondaryText); setPadding(0, dp(14), 0, dp(8)) })
        val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(3, 4, 5).forEach { count ->
            val choice = actionButton(if (appGridColumns == count) "✓" else " ", "$count SPALTEN")
            choice.setOnClickListener {
                appGridColumns = count
                getSharedPreferences("rofi_settings", MODE_PRIVATE).edit().putInt("app_grid_columns", count).apply()
                Toast.makeText(this, "App-Raster auf $count Spalten gesetzt", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            choices.addView(choice, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        root.addView(choices)
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(14) })
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showCalculator() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(18)); background = roundedBackground(panelColor, 22) }
        root.addView(TextView(this).apply { text = "ROFI RECHNER"; textSize = 21f; setTextColor(primaryText) })
        fun field(h: String) = EditText(this).apply {
            hint = h
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            setHintTextColor(secondaryText); setTextColor(primaryText); background = roundedBackground(tileColor, 14); setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val aField = field("Erste Zahl"); val bField = field("Zweite Zahl")
        root.addView(aField, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(14) })
        root.addView(bField, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val result = TextView(this).apply { text = "Ergebnis erscheint hier"; textSize = 18f; setTextColor(primaryText); setPadding(0, dp(18), 0, dp(18)) }
        root.addView(result)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("+", "−", "×", "÷").forEach { op ->
            val b = actionButton("", op)
            b.setOnClickListener {
                val a = aField.text.toString().replace(',', '.').toDoubleOrNull()
                val c = bField.text.toString().replace(',', '.').toDoubleOrNull()
                result.text = if (a == null || c == null) "Bitte zwei gültige Zahlen eingeben."
                else if (op == "÷" && c == 0.0) "Division durch null ist nicht möglich."
                else {
                    val v = when (op) { "+" -> a + c; "−" -> a - c; "×" -> a * c; else -> a / c }
                    "Ergebnis: " + String.format(Locale.getDefault(), "%.8f", v).trimEnd('0').trimEnd(',')
                }
            }
            row.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        root.addView(row)
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        dialog.setContentView(root); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent); dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showTimer() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(18)); background = roundedBackground(panelColor, 22) }
        root.addView(TextView(this).apply { text = "ROFI TIMER"; textSize = 21f; setTextColor(primaryText) })
        val minutes = EditText(this).apply { hint = "Minuten"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setHintTextColor(secondaryText); setTextColor(primaryText); background = roundedBackground(tileColor, 14); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        root.addView(minutes, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(14) })
        val status = TextView(this).apply { text = "Countdown nicht gestartet"; textSize = 17f; setTextColor(primaryText); setPadding(0, dp(16), 0, dp(16)) }
        root.addView(status)
        var timer: android.os.CountDownTimer? = null
        val start = actionButton("▶", "TIMER STARTEN")
        start.setOnClickListener {
            val mins = minutes.text.toString().toLongOrNull()
            if (mins == null || mins !in 1..1440) status.text = "Bitte 1 bis 1440 Minuten eingeben."
            else {
                timer?.cancel(); start.isEnabled = false
                timer = object : android.os.CountDownTimer(mins * 60_000L, 1000L) {
                    override fun onTick(left: Long) {
                        val total = left / 1000
                        status.text = String.format(Locale.getDefault(), "Verbleibend: %02d:%02d", total / 60, total % 60)
                    }
                    override fun onFinish() { status.text = "Timer beendet."; start.isEnabled = true; Toast.makeText(this@MainActivity, "ROFI-Timer beendet", Toast.LENGTH_LONG).show() }
                }.start()
            }
        }
        root.addView(start, LinearLayout.LayoutParams(-1, dp(48)))
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { timer?.cancel(); dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        dialog.setOnDismissListener { timer?.cancel() }
        dialog.setContentView(root); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent); dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)), ViewGroup.LayoutParams.WRAP_CONTENT)
    }


    private fun showStopwatch() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            background = roundedBackground(panelColor, 22)
        }
        root.addView(TextView(this).apply {
            text = "ROFI STOPPUHR"
            textSize = 20f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        val chronometer = Chronometer(this).apply {
            textSize = 34f
            setTextColor(primaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24))
            base = android.os.SystemClock.elapsedRealtime()
        }
        root.addView(chronometer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(92)))
        var running = false
        var elapsed = 0L
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val startStop = actionButton("▶", "START")
        startStop.setOnClickListener {
            if (running) {
                elapsed = android.os.SystemClock.elapsedRealtime() - chronometer.base
                chronometer.stop()
                (startStop.getChildAt(1) as TextView).text = "WEITER"
            } else {
                chronometer.base = android.os.SystemClock.elapsedRealtime() - elapsed
                chronometer.start()
                (startStop.getChildAt(1) as TextView).text = "PAUSE"
            }
            running = !running
        }
        val reset = actionButton("↺", "RESET")
        reset.setOnClickListener {
            chronometer.stop()
            elapsed = 0L
            chronometer.base = android.os.SystemClock.elapsedRealtime()
            chronometer.text = "00:00"
            running = false
            (startStop.getChildAt(1) as TextView).text = "START"
        }
        controls.addView(startStop, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(0, 0, dp(5), 0) })
        controls.addView(reset, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(5), 0, 0, 0) })
        root.addView(controls)
        val close = actionButton("×", "SCHLIESSEN").apply { setOnClickListener { chronometer.stop(); dialog.dismiss() } }
        root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(10) })
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(260)), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.setOnDismissListener { chronometer.stop() }
    }

    private fun showTextTools() {
        val input = EditText(this).apply {
            hint = "Text hier eingeben oder einfügen"
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
            gravity = Gravity.TOP or Gravity.START
            minLines = 6
        }
        val stats = TextView(this).apply {
            setTextColor(primaryText)
            textSize = 14f
            text = "Noch kein Text eingegeben"
            setPadding(0, dp(12), 0, 0)
        }
        fun updateStats() {
            val value = input.text.toString()
            val words = value.trim().split(Regex("\\s+")).count { it.isNotBlank() }
            stats.text = "Zeichen: ${value.length}\nZeichen ohne Leerzeichen: ${value.count { !it.isWhitespace() }}\nWörter: ${if (value.isBlank()) 0 else words}\nAbsätze: ${if (value.isBlank()) 0 else value.split(Regex("\\n\\s*\\n")).size}"
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateStats() }
            override fun afterTextChanged(s: Editable?) {}
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(input)
            addView(stats)
        }
        android.app.AlertDialog.Builder(this).setTitle("ROFI TEXT-WERKZEUG")
            .setView(box).setPositiveButton("Fertig", null).show()
    }

    private fun showPercentageCalculator() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        fun numberField(hintText: String) = EditText(this).apply {
            hint = hintText
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
        }
        val percent = numberField("Prozent (z. B. 15)")
        val base = numberField("Ausgangswert (z. B. 200)")
        val result = TextView(this).apply {
            text = "Ergebnis erscheint hier"
            textSize = 16f
            setTextColor(primaryText)
            setPadding(0, dp(12), 0, dp(4))
        }
        box.addView(percent)
        box.addView(base)
        box.addView(result)
        android.app.AlertDialog.Builder(this).setTitle("ROFI PROZENT-RECHNER")
            .setView(box)
            .setNegativeButton("Schließen", null)
            .setPositiveButton("Berechnen", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(-1).setOnClickListener {
                        val p = percent.text.toString().replace(',', '.').toDoubleOrNull()
                        val b = base.text.toString().replace(',', '.').toDoubleOrNull()
                        result.text = if (p == null || b == null) "Bitte gültige Zahlen eingeben."
                        else String.format(Locale.getDefault(), "%.4f %% von %.4f = %.4f", p, b, p * b / 100.0)
                    }
                }
                dialog.show()
            }
    }

    private fun showAbout() {
        android.app.AlertDialog.Builder(this)
            .setTitle("ROFI OS 0.7.0")
            .setMessage("Gesture Edition\n\nMit App-Suche, Favoriten, Kontrollzentrum, Notizen, Geräteübersicht, Rechner, Timer, Stoppuhr, Einheiten-Umrechner, Text-Werkzeug, Prozent-Rechner und erweiterten Systemverknüpfungen. Android bleibt das zugrunde liegende Betriebssystem.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
