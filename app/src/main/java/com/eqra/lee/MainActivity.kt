package com.eqra.lee

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("eqra_settings", MODE_PRIVATE) }
    private var previewTts: TextToSpeech? = null
    private var previewReady = false
    private lateinit var localeSpinner: Spinner
    private lateinit var speedLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 30, 28, 24)
        }
        val title = TextView(this).apply {
            text = "اقرأ لي"
            textSize = 30f
            gravity = Gravity.CENTER
        }
        val intro = TextView(this).apply {
            text = "مساعد قراءة عائم. اضغط على الفقاعة ثم اسحب حول الكلام الذي تريد سماعه، حتى لو كان داخل صورة."
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 22)
        }
        root.addView(title, match())
        root.addView(intro, match())

        val accessButton = Button(this).apply {
            text = "1 ـ تفعيل فقاعة اقرأ لي"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        root.addView(accessButton, match())

        val localeTitle = TextView(this).apply {
            text = "لغة النطق"
            textSize = 17f
            setPadding(0, 22, 0, 6)
        }
        root.addView(localeTitle, match())
        localeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("العربية المصرية (إن توفرت)", "العربية الفصحى / الافتراضية"))
            setSelection(if (prefs.getString("tts_locale", "ar-EG") == "ar") 1 else 0)
        }
        root.addView(localeSpinner, match())
        localeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                prefs.edit().putString("tts_locale", if (position == 0) "ar-EG" else "ar").apply()
            }
        }

        speedLabel = TextView(this).apply { textSize = 17f; setPadding(0, 18, 0, 4) }
        root.addView(speedLabel, match())
        val speed = SeekBar(this).apply {
            max = 15
            progress = ((prefs.getFloat("tts_speed", 0.82f) - 0.55f) / 0.05f).toInt().coerceIn(0, 15)
        }
        updateSpeedLabel(speed.progress)
        speed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateSpeedLabel(progress)
                prefs.edit().putFloat("tts_speed", 0.55f + progress * 0.05f).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        root.addView(speed, match())

        val testButton = Button(this).apply {
            text = "تجربة الصوت العربي"
            setOnClickListener {
                if (previewReady) {
                    val language = if (prefs.getString("tts_locale", "ar-EG") == "ar-EG") Locale("ar", "EG") else Locale("ar")
                    val result = previewTts?.setLanguage(language) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    if (result >= TextToSpeech.LANG_AVAILABLE) {
                        previewTts?.setSpeechRate(prefs.getFloat("tts_speed", 0.82f))
                        previewTts?.speak("مرحباً، هذا اختبار لصوت تطبيق اقرأ لي. يمكنك تعديل سرعة القراءة من الإعدادات.", TextToSpeech.QUEUE_FLUSH, null, "eqra_preview")
                    } else {
                        Toast.makeText(this@MainActivity, "لا يوجد صوت عربي مثبت. افتح إعدادات تحويل النص إلى كلام وثبّت صوتاً عربياً.", Toast.LENGTH_LONG).show()
                    }
                } else Toast.makeText(this@MainActivity, "محرك تحويل النص إلى كلام ما زال يجهز", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(testButton, match())

        val ttsSettings = Button(this).apply {
            text = "إعدادات أصوات الهاتف"
            setOnClickListener { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
        }
        root.addView(ttsSettings, match())

        val note = TextView(this).apply {
            text = "ملاحظة: التطبيق يستخدم الأصوات العربية المثبتة على هاتفك. اختيار اللهجة المصرية لا يضمن توفرها؛ ذلك يعتمد على محرك الصوت والأصوات الموجودة بالجهاز."
            textSize = 13f
            setPadding(0, 18, 0, 0)
        }
        root.addView(note, match())
        setContentView(ScrollView(this).apply { addView(root) })
        previewTts = TextToSpeech(this) { status -> previewReady = status == TextToSpeech.SUCCESS }
    }

    private fun updateSpeedLabel(progress: Int) {
        val rate = 0.55f + progress * 0.05f
        speedLabel.text = "سرعة القراءة: ${String.format(Locale.US, "%.2f", rate)}"
    }

    private fun match() = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    override fun onDestroy() {
        previewTts?.stop()
        previewTts?.shutdown()
        previewTts = null
        super.onDestroy()
    }
}