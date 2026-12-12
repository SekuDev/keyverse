package com.sekudev.keyverse

import android.content.Context
import android.content.Intent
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
                "read" -> result.success(mapOf("theme" to prefs.getString("theme","Midnight"), "sound" to prefs.getBoolean("sound",false), "haptics" to prefs.getBoolean("haptics",true)))
                "save" -> {
                    prefs.edit().putString("theme", call.argument<String>("theme") ?: "Midnight")
                        .putBoolean("sound", call.argument<Boolean>("sound") ?: false)
                        .putBoolean("haptics", call.argument<Boolean>("haptics") ?: true).apply()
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
    private var symbols = false
    private var numeric = false
    private var sensitive = false
    private var pool: SoundPool? = null
    private var sample = 0
    @Volatile private var ready = false
    private val prefs get() = getSharedPreferences(PREF, Context.MODE_PRIVATE)
    override fun onCreate() {
        super.onCreate()
        pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        pool?.setOnLoadCompleteListener { _, _, status -> ready = status == 0 }
        sample = pool?.load(this, R.raw.keyclick, 1) ?: 0
    }
    override fun onDestroy() { clearTouches(); pool?.release(); pool = null; super.onDestroy() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    override fun onCreateInputView(): View {
        panel = object : LinearLayout(this) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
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
        shift = false; symbols = numeric
        soundEnabled = prefs.getBoolean("sound",false)
        hapticsEnabled = prefs.getBoolean("haptics",true)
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
                button.text = if (shift) "⇧•" else "⇧"
                button.contentDescription = if (shift) "Shift on" else "Shift"
            } else if (value.length == 1 && value[0] in 'a'..'z') {
                button.text = if (shift) value.uppercase() else value
                button.contentDescription = button.text
            }
        }
    }
    private fun shape(color: Int) = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(color) }
    private fun drawKeys() {
        val theme = prefs.getString("theme","Midnight")
        val ivory = theme == "Ivory"
        val spectrum = theme == "Spectrum"
        val bg = Color.parseColor(if (ivory) "#D8D2C5" else "#10131C")
        val key = Color.parseColor(if (ivory) "#F7F2E7" else "#292F40")
        val text = Color.parseColor(if (ivory) "#302A23" else "#F4F5FF")
        val accent = Color.parseColor(if (spectrum) "#286B82" else if (ivory) "#C7B49C" else "#414B68")
        val pressed = Color.parseColor(if (ivory) "#D9C7AE" else "#505E88")
        clearTouches(); keyButtons.clear()
        panel.setBackgroundColor(bg); panel.removeAllViews()
        val rows = when {
            numeric -> listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf(".","0","DEL"),listOf("-","SPACE","ENTER"))
            symbols -> listOf("1234567890".map { it.toString() }, listOf("@","#","\$","%","&","*","-","+","(",")"),listOf("ABC","!","?","/",";",":","'","DEL"),listOf("SPACE",",",".","ENTER"))
            else -> listOf("qwertyuiop".map { it.toString() }, "asdfghjkl".map { it.toString() }, listOf("SHIFT") + "zxcvbnm".map { it.toString() } + listOf("DEL"),listOf("?123",",","SPACE",".","ENTER"))
        }
        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (value in row) {
                val special = value in listOf("SHIFT","DEL","SPACE","ENTER","?123","ABC")
                val label = when (value) {"SHIFT" -> if (shift) "⇧•" else "⇧"; "DEL" -> "⌫"; "SPACE" -> "space"; "ENTER" -> "↵"; else -> if (shift && !symbols) value.uppercase() else value}
                val button = Button(this).apply {
                    this.text = label; contentDescription = when(value) {"DEL" -> "Backspace"; "SHIFT" -> "Shift"; "SPACE" -> "Space"; "ENTER" -> "Enter"; else -> label}
                    isAllCaps = false; textSize = if (special) 15f else 19f; setTextColor(text)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0; setPadding(0,0,0,0)
                    background = StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_pressed), shape(pressed))
                        addState(intArrayOf(), shape(if (special) accent else key))
                    }
                    stateListAnimator = null
                    isSoundEffectsEnabled = false
                    tag = value
                    isHapticFeedbackEnabled = hapticsEnabled
                    setOnClickListener { press(value, this) }
                }
                keyButtons[value] = button
                val weight = when(value) {"SPACE" -> 4f; "SHIFT","DEL","ENTER","?123","ABC" -> 1.4f; else -> 1f}
                line.addView(button, LinearLayout.LayoutParams(0, dp(49),weight).apply { setMargins(dp(2),dp(3),dp(2),dp(3)) })
            }
            panel.addView(line)
        }
    }
    private fun press(value: String, view: View) {
        val connection = currentInputConnection ?: return
        when(value) {
            "SHIFT" -> {shift = !shift; refreshShiftLabels()}
            "?123","ABC" -> {symbols = !symbols; shift = false; drawKeys()}
            "DEL" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            "SPACE" -> connection.commitText(" ",1)
            "ENTER" -> {
                val options = currentInputEditorInfo?.imeOptions ?: 0
                val action = options and EditorInfo.IME_MASK_ACTION
                val noEnterAction = options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
                if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    if (!connection.performEditorAction(action)) connection.commitText("\n",1)
                } else connection.commitText("\n",1)
            }
            else -> {
                connection.commitText(if (shift && !symbols) value.uppercase() else value,1)
                if (shift) {shift = false; refreshShiftLabels()}
            }
        }
        if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (!sensitive && soundEnabled && ready) pool?.play(sample,.65f,.65f,1,0,if (value == "SPACE") .75f else 1f)
    }
}
