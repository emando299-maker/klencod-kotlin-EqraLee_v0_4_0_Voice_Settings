package com.eqra.lee

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class ReaderAccessibilityService : AccessibilityService(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var bubble: TextView? = null
    private var selectionView: SelectionView? = null
    private var windowManager: WindowManager? = null
    private var ready = false
    private var targetWindowId: Int = -1
    private var targetWindowBounds: Rect? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
        showBubble()
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            applySpeechPreferences()
        }
    }

    private fun showBubble() {
        if (bubble != null) return
        val view = TextView(this).apply {
            text = "اقرأ"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF5B46D6.toInt())
            gravity = Gravity.CENTER
            setPadding(22, 16, 22, 16)
            contentDescription = "اضغط لتحديد النص، واضغط مطولاً لإيقاف القراءة"
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 260
        }
        var downRawX = 0f
        var downRawY = 0f
        var initialX = 0
        var initialY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    if (moved) {
                        params.x = (initialX - dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(0)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) { }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (event.eventTime - event.downTime >= 600L) {
                            tts?.stop()
                            setBubbleLabel("اقرأ")
                        } else {
                            startSelection()
                        }
                    }
                    true
                }
                else -> true
            }
        }
        try {
            windowManager?.addView(view, params)
            bubble = view
        } catch (_: Exception) { }
    }

    private fun startSelection() {
        if (selectionView != null) return
        val activeRoot = rootInActiveWindow
        targetWindowId = activeRoot?.windowId ?: -1
        targetWindowBounds = Rect().also { bounds ->
            if (activeRoot != null) activeRoot.getBoundsInScreen(bounds) else bounds.setEmpty()
        }
        val selector = SelectionView()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            selectionView = selector
            windowManager?.addView(selector, params)
            bubble?.visibility = View.GONE
        } catch (_: Exception) {
            selectionView = null
            bubble?.visibility = View.VISIBLE
            speak("تعذر فتح أداة تحديد النص")
        }
    }

    private inner class SelectionView : View(this@ReaderAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var startX = 0f
        private var startY = 0f
        private var endX = 0f
        private var endY = 0f
        private var hasSelection = false

        init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(0x55000000)
            if (hasSelection) {
                val rect = selectionRect()
                paint.color = 0x335B46D6
                paint.style = Paint.Style.FILL
                canvas.drawRect(rect, paint)
                paint.color = 0xFF5B46D6.toInt()
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                canvas.drawRect(rect, paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paint.textSize = 42f
            canvas.drawText("اسحب حول الكلام ثم ارفع إصبعك", 28f, 72f, paint)
            paint.textSize = 30f
            canvas.drawText("للإلغاء اضغط زر الرجوع", 28f, 116f, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x; startY = event.y
                    endX = startX; endY = startY
                    hasSelection = true
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    endX = event.x; endY = event.y
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    endX = event.x; endY = event.y
                    val rect = selectionRect()
                    removeSelection()
                    if (rect.width() < 24f || rect.height() < 18f) {
                        speak("حدد مساحة أكبر حول النص")
                    } else {
                        captureAndReadScreen(rect)
                    }
                    return true
                }
            }
            return true
        }

        private fun selectionRect() = RectF(
            min(startX, endX), min(startY, endY), max(startX, endX), max(startY, endY)
        )
    }

    private fun removeSelection() {
        try { selectionView?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
        selectionView = null
        bubble?.visibility = View.VISIBLE
    }

    private fun readCurrentScreenText() {
        val root = rootInActiveWindow
        val builder = StringBuilder()
        if (root != null) collectText(root, builder, 0)
        val text = builder.toString().trim()
        if (text.length >= 3) speak(text) else captureAndReadScreen(null)
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int) {
        if (node == null || depth > 35 || out.length > 10000) return
        val value = node.text?.toString()?.trim()
        if (!value.isNullOrBlank() && !isDuplicateLine(out, value)) {
            if (out.isNotEmpty()) out.append(". ")
            out.append(value)
        }
        for (i in 0 until node.childCount) collectText(node.getChild(i), out, depth + 1)
    }

    private fun isDuplicateLine(builder: StringBuilder, value: String): Boolean {
        return builder.toString().contains(value)
    }

    private fun captureAndReadScreen(selection: RectF?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            speak("قراءة الصور تتطلب أندرويد 11 أو أحدث")
            return
        }
        setBubbleLabel("لحظة")
        try {
            val callback = object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer: HardwareBuffer = screenshot.hardwareBuffer
                        try {
                            val hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            val full = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            hardwareBitmap?.recycle()
                            if (full == null) throw IllegalStateException("Screenshot bitmap unavailable")
                            val cropped = if (selection == null) full else cropSelection(full, selection, targetWindowBounds)
                            if (cropped !== full) full.recycle()
                            runOcr(cropped)
                        } catch (_: Exception) {
                            mainHandler.post {
                                setBubbleLabel("اقرأ")
                                speak("تعذر تجهيز صورة الشاشة للقراءة")
                            }
                        } finally { buffer.close() }
                    }
                    override fun onFailure(errorCode: Int) {
                        mainHandler.post {
                            setBubbleLabel("اقرأ")
                            speak("لم أستطع التقاط الشاشة. قد يمنع التطبيق تصوير المحتوى")
                        }
                    }
                }
            if (Build.VERSION.SDK_INT >= 34 && targetWindowId >= 0) {
                takeScreenshotOfWindow(targetWindowId, worker, callback)
            } else {
                takeScreenshot(android.view.Display.DEFAULT_DISPLAY, worker, callback)
            }
        } catch (_: Exception) {
            setBubbleLabel("اقرأ")
            speak("تعذر بدء التقاط الشاشة")
        }
    }

    private fun cropSelection(source: Bitmap, rect: RectF, windowBounds: Rect?): Bitmap {
        // The selector uses screen coordinates; a window screenshot is relative to that window.
        val bounds = windowBounds ?: Rect(0, 0, source.width, source.height)
        val scaleX = source.width.toFloat() / max(1, bounds.width())
        val scaleY = source.height.toFloat() / max(1, bounds.height())
        val left = ((rect.left - bounds.left) * scaleX).toInt().coerceIn(0, source.width - 1)
        val top = ((rect.top - bounds.top) * scaleY).toInt().coerceIn(0, source.height - 1)
        val right = ((rect.right - bounds.left) * scaleX).toInt().coerceIn(left + 1, source.width)
        val bottom = ((rect.bottom - bounds.top) * scaleY).toInt().coerceIn(top + 1, source.height)
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    private fun runOcr(bitmap: Bitmap) {
        worker.execute {
            var api: TessBaseAPI? = null
            try {
                val dataDir = File(filesDir, "tesseract")
                val tessData = File(dataDir, "tessdata")
                if (!tessData.exists()) tessData.mkdirs()
                val trainedData = File(tessData, "ara.traineddata")
                if (!trainedData.exists() || trainedData.length() < 100_000) downloadArabicModel(trainedData)
                api = TessBaseAPI()
                if (!api.init(dataDir.absolutePath, "ara")) throw IllegalStateException("Tesseract init failed")
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(bitmap)
                val result = api.getUTF8Text() ?: ""
                mainHandler.post {
                    setBubbleLabel("اقرأ")
                    if (result.isBlank()) speak("لم أتعرف على نص في المساحة المحددة. حاول تحديد الكلام بصورة أوضح")
                    else speak(result)
                }
            } catch (_: Exception) {
                mainHandler.post {
                    setBubbleLabel("اقرأ")
                    speak("تعذر تشغيل التعرف على النصوص. تحقق من اتصال الإنترنت لتنزيل اللغة العربية أول مرة")
                }
            } finally {
                try { api?.clear(); api?.end() } catch (_: Exception) { }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    private fun downloadArabicModel(destination: File) {
        val url = URL("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/ara.traineddata")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            requestMethod = "GET"
        }
        val temporary = File(destination.parentFile, "ara.traineddata.download")
        try {
            connection.inputStream.use { input -> FileOutputStream(temporary).use { output -> input.copyTo(output) } }
            if (temporary.length() < 100_000) throw IllegalStateException("Arabic OCR data download incomplete")
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        } finally {
            connection.disconnect()
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun setBubbleLabel(label: String) {
        mainHandler.post { bubble?.text = label }
    }

    private fun applySpeechPreferences() {
        val prefs = getSharedPreferences("eqra_settings", MODE_PRIVATE)
        val locale = if (prefs.getString("tts_locale", "ar-EG") == "ar") Locale("ar") else Locale("ar", "EG")
        val rate = prefs.getFloat("tts_speed", 0.82f).coerceIn(0.55f, 1.30f)
        val result = tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (result < TextToSpeech.LANG_AVAILABLE && locale.country.isNotEmpty()) tts?.setLanguage(Locale("ar"))
        tts?.setSpeechRate(rate)
    }

    private fun speak(text: String) {
        if (!ready || text.isBlank()) return
        applySpeechPreferences()
        val clean = text.replace(Regex("\\s+"), " ").trim().take(12000)
        val parts = splitForSpeech(clean)
        tts?.stop()
        parts.forEachIndexed { index, part ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts?.speak(part, queueMode, null, "eqra_lee_$index")
        }
    }

    private fun splitForSpeech(text: String): List<String> {
        if (text.length <= 2800) return listOf(text)
        val result = mutableListOf<String>()
        var current = StringBuilder()
        val sentences = text.split(Regex("(?<=[.!؟،؛\\n])"))
        for (sentence in sentences) {
            if (current.length + sentence.length > 2600 && current.isNotEmpty()) {
                result.add(current.toString().trim())
                current = StringBuilder()
            }
            var remaining = sentence
            while (remaining.length > 2600) {
                val cut = remaining.lastIndexOf(' ', 2600).let { if (it < 500) 2600 else it }
                if (current.isNotEmpty()) {
                    result.add(current.toString().trim())
                    current = StringBuilder()
                }
                result.add(remaining.substring(0, cut).trim())
                remaining = remaining.substring(cut).trimStart()
            }
            current.append(remaining)
        }
        if (current.isNotEmpty()) result.add(current.toString().trim())
        return result.filter { it.isNotBlank() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* Reading is user initiated. */ }
    override fun onInterrupt() { tts?.stop() }

    override fun onDestroy() {
        try { selectionView?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
        try { bubble?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
        selectionView = null
        bubble = null
        worker.shutdownNow()
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
