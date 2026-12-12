package com.sekudev.keyverse

import android.content.Context
import android.content.Intent
import android.content.ClipboardManager
import android.os.SystemClock
import android.os.Build
import android.os.Vibrator
import android.os.VibrationEffect
import android.view.accessibility.AccessibilityManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioAttributes
import android.media.SoundPool
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

private const val PREF = "keyverse_settings"

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val prefs = getSharedPreferences(PREF, Context.MODE_PRIVATE)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "keyverse/settings").setMethodCallHandler { call, result ->
            when (call.method) {
                "read" -> result.success(mapOf("theme" to prefs.getString("theme","Midnight"), "sound" to prefs.getBoolean("sound",false), "haptics" to prefs.getBoolean("haptics",true), "profile" to prefs.getString("profile","Thock"), "volume" to prefs.getInt("volume",65), "height" to prefs.getInt("height",49), "gap" to prefs.getInt("gap",2), "radius" to prefs.getInt("radius",8), "numbers" to prefs.getBoolean("numbers",true), "depth" to prefs.getBoolean("depth",true), "strength" to prefs.getInt("strength",45)))
                "save" -> {
                    prefs.edit().putString("theme", call.argument<String>("theme") ?: "Midnight")
                        .putBoolean("sound", call.argument<Boolean>("sound") ?: false)
                        .putBoolean("haptics", call.argument<Boolean>("haptics") ?: true)
                        .putString("profile",call.argument<String>("profile") ?: "Thock")
                        .putInt("volume",(call.argument<Int>("volume") ?: 65).coerceIn(0,100))
                        .putInt("height",(call.argument<Int>("height") ?: 49).coerceIn(40,60))
                        .putInt("gap",(call.argument<Int>("gap") ?: 2).coerceIn(0,4))
                        .putInt("radius",(call.argument<Int>("radius") ?: 8).coerceIn(0,18))
                        .putBoolean("numbers",call.argument<Boolean>("numbers") ?: true)
                        .putBoolean("depth",call.argument<Boolean>("depth") ?: true)
                        .putInt("strength",(call.argument<Int>("strength") ?: 45).coerceIn(0,100)).apply()
                    result.success(null)
                }
                "enable" -> { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); result.success(null) }
                "select" -> { (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker(); result.success(null) }
                else -> result.notImplemented()
            }
        }
    }
}

class KeyverseIme : InputMethodService() {
    private lateinit var panel: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val held = mutableMapOf<Int, View>()
    private val keyButtons = linkedMapOf<String, Button>()
    private var repeatPointer: Int? = null
    private var repeatButton: View? = null
    private var repeatCount = 0
    private var soundEnabled = false
    private var hapticsEnabled = true
    private val repeatDelete = object : Runnable {
        override fun run() {
            val pointer = repeatPointer ?: return
            val button = repeatButton ?: return
            if (held[pointer] !== button || !button.isAttachedToWindow || currentInputConnection == null) { stopRepeat(); return }
            press("DEL", button)
            repeatCount++
            handler.postDelayed(this, if (repeatCount > 10) 45L else 75L)
        }
    }
    private fun stopRepeat() {
        handler.removeCallbacks(repeatDelete)
        repeatPointer = null; repeatButton = null; repeatCount = 0
    }
    private fun clearTouches() {
        stopRepeat()
        held.values.forEach { it.isPressed = false }
        held.clear()
    }
    override fun onFinishInputView(finishingInput: Boolean) { clearTouches(); super.onFinishInputView(finishingInput) }
    override fun onFinishInput() { clearTouches(); super.onFinishInput() }
    private var shift = false
    private var capsLock = false
    private var lastShift = 0L
    private var lastSpace = 0L
    private var emoji = false
    private var extraSymbols = false
    private var numbers = true
    private var heightDp = 49
    private var gapDp = 2
    private var radiusDp = 8
    private var depth = true
    private var volume = .65f
    private var profile = "Thock"
    private var strength = 45
    private var systemHaptics = true
    private val motor by lazy { getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    private val accessibility by lazy { getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
    private val samples = mutableMapOf<String, Int>()
    private val readySamples = mutableSetOf<Int>()
    private fun loadPrefs() {
        soundEnabled = prefs.getBoolean("sound",false)
        hapticsEnabled = prefs.getBoolean("haptics",true)
        profile = prefs.getString("profile","Thock") ?: "Thock"
        volume = prefs.getInt("volume",65).coerceIn(0,100)/100f
        heightDp = prefs.getInt("height",49).coerceIn(40,60)
        gapDp = prefs.getInt("gap",2).coerceIn(0,4)
        radiusDp = prefs.getInt("radius",8).coerceIn(0,18)
        numbers = prefs.getBoolean("numbers",true)
        depth = prefs.getBoolean("depth",true)
        strength = prefs.getInt("strength",45).coerceIn(0,100)
        systemHaptics = Settings.System.getInt(contentResolver,Settings.System.HAPTIC_FEEDBACK_ENABLED,1) == 1
    }
    private var symbols = false
    private var numeric = false
    private var sensitive = false
    private var pool: SoundPool? = null
    private val prefs get() = getSharedPreferences(PREF, Context.MODE_PRIVATE)
    override fun onCreate() {
        super.onCreate()
        pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) readySamples.add(id) }
        for ((name,res) in mapOf("Thock" to R.raw.thock, "Cream" to R.raw.cream, "Clack" to R.raw.clack, "Click" to R.raw.click)) {
            samples[name] = pool?.load(this,res,1) ?: 0
        }
    }
    override fun onDestroy() { clearTouches(); pool?.release(); pool = null; super.onDestroy() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    override fun onCreateInputView(): View {
        panel = object : LinearLayout(this) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (accessibility.isTouchExplorationEnabled) return super.dispatchTouchEvent(event)
                val index = event.actionIndex
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) clearTouches()
                        val pointer = event.getPointerId(index)
                        val button = hitKey(event.getX(index), event.getY(index)) ?: return true
                        val value = button.tag as String
                        held[pointer] = button
                        button.isPressed = true
                        if (value != "DEL") stopRepeat()
                        press(value, button)
                        if (value == "DEL" && held[pointer] === button) {
                            stopRepeat()
                            repeatPointer = pointer; repeatButton = button
                            handler.postDelayed(repeatDelete, 350L)
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val p = repeatPointer
                        if (p != null) {
                            val i = event.findPointerIndex(p)
                            if (i < 0 || hitKey(event.getX(i), event.getY(i)) !== repeatButton) stopRepeat()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                        val pointer = event.getPointerId(index)
                        val button = held.remove(pointer)
                        if (button != null && !held.containsValue(button)) button.isPressed = false
                        if (repeatPointer == pointer) stopRepeat()
                        if (event.actionMasked == MotionEvent.ACTION_UP) clearTouches()
                    }
                    MotionEvent.ACTION_CANCEL -> clearTouches()
                }
                return true
            }
        }.apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4),dp(5),dp(4),dp(8)) }
        loadPrefs()
        drawKeys()
        return panel
    }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val input = info?.inputType ?: 0
        val cls = input and InputType.TYPE_MASK_CLASS
        val variation = input and InputType.TYPE_MASK_VARIATION
        numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        sensitive = (cls == InputType.TYPE_CLASS_TEXT && variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) ||
            ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        clearTouches()
        loadPrefs()
        capsLock = false; lastShift = 0; lastSpace = 0; emoji = false; extraSymbols = false
        symbols = numeric
        shift = !numeric && !sensitive && (currentInputConnection?.getCursorCapsMode(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) ?: 0) != 0
        if (::panel.isInitialized) drawKeys()
    }
    // Include the visual gaps in each neighboring key's touch target.
    private fun hitKey(x: Float, y: Float): Button? {
        if (!::panel.isInitialized || y < 0 || y > panel.height || x < 0 || x > panel.width) return null
        var row: LinearLayout? = null
        var bestY = Float.MAX_VALUE
        for (i in 0 until panel.childCount) {
            val candidate = panel.getChildAt(i) as LinearLayout
            val distance = kotlin.math.abs(y - (candidate.top + candidate.bottom) / 2f)
            if (distance < bestY) { bestY = distance; row = candidate }
        }
        val line = row ?: return null
        var button: Button? = null
        var bestX = Float.MAX_VALUE
        for (i in 0 until line.childCount) {
            val candidate = line.getChildAt(i) as Button
            val left = line.left + candidate.left
            val right = line.left + candidate.right
            val distance = when {
                x < left -> left - x
                x > right -> x - right
                else -> 0f
            }
            if (distance < bestX) { bestX = distance; button = candidate }
        }
        return button
    }
    private fun refreshShiftLabels() {
        for ((value, button) in keyButtons) {
            if (value == "SHIFT") {
                button.text = if (capsLock) "⇪" else if (shift) "⇧•" else "⇧"
                button.contentDescription = if (shift) "Shift on" else "Shift"
            } else if (value.length == 1 && value[0] in 'a'..'z') {
                button.text = if (shift) value.uppercase() else value
                button.contentDescription = button.text
            }
        }
    }
    private fun shape(color: Int) = GradientDrawable().apply { cornerRadius = dp(radiusDp).toFloat(); setColor(color) }
    private fun drawKeys() {
        val theme = prefs.getString("theme","Midnight")
        val palette = when(theme) {
            "Ivory" -> listOf("#D8D2C5","#F7F2E7","#302A23","#C7B49C","#D9C7AE")
            "Spectrum" -> listOf("#10131C","#292F40","#F4F5FF","#286B82","#505E88")
            "OLED" -> listOf("#000000","#141414","#FFFFFF","#303030","#444444")
            "Sakura" -> listOf("#F6DDE8","#FFF2F8","#502B40","#E9B4CC","#F0C8DB")
            "Forest" -> listOf("#101E19","#263C32","#E1F5E8","#396A50","#4B8061")
            "Glacier" -> listOf("#142331","#2C4357","#F1FAFF","#467694","#648DAB")
            "Amber" -> listOf("#251C15","#403124","#FFF0D9","#8B5730","#AA7446")
            else -> listOf("#10131C","#292F40","#F4F5FF","#414B68","#505E88")
        }.map { Color.parseColor(it) }
        val (bg,key,text,accent,pressed) = palette
        clearTouches(); keyButtons.clear()
        panel.setBackgroundColor(bg); panel.removeAllViews()
        val rows = when {
            numeric -> listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf(".","0","DEL"),listOf("-","SPACE","ENTER"))
            emoji -> listOf(listOf("😀","😂","🥹","😍","😎","😭","😅","😊"),listOf("❤️","🔥","✨","👍","🙏","💀","🎉","🤔"),listOf("🥰","😴","🤩","😮","😡","💯","✅","DEL"),listOf("ABC","SPACE","ENTER"))
            symbols && extraSymbols -> listOf(listOf("~","§","£","€","¥","₱","^","°","=","_"),listOf("[","]","{","}","<",">","|","\\","•"),listOf("1/2","©","®","™","\"","DEL"),listOf("ABC",",","SPACE",".","ENTER"))
            symbols -> listOf("1234567890".map { it.toString() }, listOf("@","#","\$","%","&","*","-","+","(",")"),listOf("2/2","!","?","/",";",":","'","DEL"),listOf("ABC",",","SPACE",".","ENTER"))
            else -> buildList {
                if (!sensitive) add(listOf("SET","←","→","PASTE","☺","IME"))
                if (numbers || sensitive) add("1234567890".map { it.toString() })
                add("qwertyuiop".map { it.toString() })
                add("asdfghjkl".map { it.toString() })
                add(listOf("SHIFT") + "zxcvbnm".map { it.toString() } + listOf("DEL"))
                add(listOf("?123",",","SPACE",".","ENTER"))
            }
        }
        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (value in row) {
                val toolbar = row.firstOrNull() == "SET"
                val special = toolbar || value in listOf("SHIFT","DEL","SPACE","ENTER","?123","ABC","1/2","2/2")
                val label = when (value) {"SHIFT" -> if (capsLock) "⇪" else if (shift) "⇧•" else "⇧"; "SET" -> "⚙"; "PASTE" -> "Paste"; "IME" -> "⌨"; "DEL" -> "⌫"; "SPACE" -> "space"; "ENTER" -> "↵"; else -> if (shift && !symbols) value.uppercase() else value}
                val button = Button(this).apply {
                    this.text = label; contentDescription = when(value) {"DEL" -> "Backspace"; "SHIFT" -> "Shift"; "SPACE" -> "Space"; "ENTER" -> "Enter"; else -> label}
                    isAllCaps = false; textSize = if (special) 15f else 19f; setTextColor(text)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0; setPadding(0,0,0,0)
                    background = StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_pressed), shape(pressed))
                        addState(intArrayOf(), if (depth && !toolbar) android.graphics.drawable.LayerDrawable(arrayOf(shape(pressed),shape(if (special) accent else key))).apply { setLayerInset(1,0,0,0,dp(3)) } else shape(if (special) accent else key))
                    }
                    stateListAnimator = null
                    isSoundEffectsEnabled = false
                    tag = value
                    isHapticFeedbackEnabled = hapticsEnabled
                    setOnClickListener { press(value, this) }
                }
                keyButtons[value] = button
                val weight = when(value) {"SPACE" -> 4f; "SHIFT","DEL","ENTER","?123","ABC" -> 1.4f; else -> 1f}
                line.addView(button, LinearLayout.LayoutParams(0, dp(if (toolbar) 34 else heightDp),weight).apply { setMargins(dp(gapDp),dp(gapDp),dp(gapDp),dp(gapDp)) })
            }
            panel.addView(line)
        }
    }
    private fun press(value: String, view: View) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        when(value) {
            "SHIFT" -> {
                if (capsLock) { capsLock = false; shift = false; lastShift = 0 }
                else if (lastShift != 0L && now-lastShift < 350L) { capsLock = true; shift = true; lastShift = 0 }
                else {shift = !shift; lastShift = now}
                refreshShiftLabels()
            }
            "?123" -> {symbols = true; emoji = false; extraSymbols = false; shift = false; drawKeys()}
            "ABC" -> {symbols = false; emoji = false; extraSymbols = false; shift = capsLock; drawKeys()}
            "1/2","2/2" -> {extraSymbols = !extraSymbols; drawKeys()}
            "☺" -> {emoji = true; symbols = false; drawKeys()}
            "SET" -> startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "IME" -> (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            "←" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            "→" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            "PASTE" -> if (!sensitive) {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = clipboard.primaryClip
                if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.let { connection.commitText(it,1) }
            }
            "DEL" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            "SPACE" -> {
                if (!sensitive && !numeric && !symbols && !emoji && lastSpace != 0L && now-lastSpace < 450L) {
                    val before = connection.getTextBeforeCursor(2,0)?.toString().orEmpty()
                    if (before.length == 2 && before[0].isLetterOrDigit() && before[1] == ' ') {
                        connection.deleteSurroundingText(1,0)
                        connection.commitText(". ",1)
                        if (!capsLock) {shift = true; refreshShiftLabels()}
                        lastSpace = 0
                    } else {connection.commitText(" ",1); lastSpace = now}
                } else {connection.commitText(" ",1); lastSpace = now}
            }
            "ENTER" -> {
                val options = currentInputEditorInfo?.imeOptions ?: 0
                val action = options and EditorInfo.IME_MASK_ACTION
                val noEnterAction = options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
                if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    if (!connection.performEditorAction(action)) connection.commitText("\n",1)
                } else connection.commitText("\n",1)
            }
            else -> {
                connection.commitText(if (shift && !symbols && !emoji) value.uppercase() else value,1)
                if (shift && !capsLock && !emoji) {shift = false; refreshShiftLabels()}
            }
        }
        if (value != "SPACE") lastSpace = 0
        if (value != "SHIFT") lastShift = 0
        if (hapticsEnabled && systemHaptics && strength > 0) {
            if (Build.VERSION.SDK_INT >= 26 && motor?.hasAmplitudeControl() == true) {
                motor?.vibrate(VibrationEffect.createOneShot(if (value == "SPACE") 14L else 9L,(strength*255/100).coerceIn(1,255)))
            } else view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        val id = samples[profile]
        if (!sensitive && soundEnabled && volume > 0 && id != null && id in readySamples) pool?.play(id,volume,volume,1,0,when(value) {"SPACE" -> .75f; "DEL" -> .9f; "ENTER" -> .82f; else -> 1f})
    }
}
