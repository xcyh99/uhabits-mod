package cn.xcyh.wubi98

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.shiyu.handwritten.runtime.HCCRRecognizer
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {
    private lateinit var canvas: InkCanvasView
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var code: TextView
    private lateinit var keyInfo: TextView
    private var localRecognizer: HCCRRecognizer? = null
    private var onlineRecognizer: DigitalInkRecognizer? = null
    private var onlineBusy = false
    private val codeMap = HashMap<String, String>()

    private val keyNames = mapOf(
        'G' to "王旁青头五夫一", 'F' to "土干十寸未甘雨", 'D' to "大犬戊其古石厂",
        'S' to "木丁西甫", 'A' to "工戈草头右框七", 'H' to "目上卜止虎具头",
        'J' to "日早两竖与虫依", 'K' to "口流川", 'L' to "田甲方框四车里",
        'M' to "山由贝骨下框集", 'T' to "禾竹反文双人立", 'R' to "白斤气丘叉手提",
        'E' to "月用力豸毛衣臼", 'W' to "人八登头单人几", 'Q' to "金夕鸟儿犭边鱼",
        'Y' to "言文方点谁人去", 'U' to "立辛六羊病门里", 'I' to "水族三点鳖头小",
        'O' to "火业广鹿四点米", 'P' to "之字宝盖补示衣", 'N' to "已类左框心尸羽",
        'B' to "子耳了也乃框皮", 'V' to "女刀九良山西倒", 'C' to "又巴牛入马失蹄",
        'X' to "幺母贯头弓和匕"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadCodeTable()
        buildScreen()
        initLocalRecognizer()
        initOnlineRecognizerWithoutDownloading()
    }

    private fun initLocalRecognizer() {
        status.text = "正在加载本地离线模型…"
        try {
            HCCRRecognizer.loadNativeLibrary("hccr_jni")
            localRecognizer = HCCRRecognizer(
                assets,
                "model.ncnn.param",
                "model.ncnn.bin",
                "charset.json"
            )
            status.text = "离线识别已就绪；在线识别可作为备用"
        } catch (error: Throwable) {
            localRecognizer = null
            status.text = "本地模型暂不可用，可尝试在线备用识别：" +
                (error.localizedMessage ?: error.javaClass.simpleName)
        }
    }

    // 只创建识别器，不触发模型下载；在线模型只会在用户主动点“在线备用”时检查/下载。
    private fun initOnlineRecognizerWithoutDownloading() {
        try {
            val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("zh-Hans")
            if (identifier != null) {
                val model = DigitalInkRecognitionModel.builder(identifier).build()
                onlineRecognizer = DigitalInkRecognition.getClient(
                    DigitalInkRecognizerOptions.builder(model).build()
                )
            }
        } catch (_: Throwable) {
            onlineRecognizer = null
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "98五笔拆字查询"
            textSize = 23f
            setTextColor(Color.rgb(30, 40, 55))
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(-1, dp(42)))

        status = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(105, 115, 128))
            text = "正在准备识别引擎…"
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(34)))
        root.addView(TextView(this).apply {
            text = "请在下面手写一个汉字"
            textSize = 14f
            setTextColor(Color.DKGRAY)
        })

        canvas = InkCanvasView(this)
        val canvasParams = LinearLayout.LayoutParams(-1, dp(230))
        canvasParams.topMargin = dp(8)
        root.addView(canvas, canvasParams)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val clear = Button(this).apply {
            text = "清除"
            setOnClickListener {
                canvas.clearInk()
                result.text = "识别结果：—"
                code.text = "98版五笔编码：等待查询"
                keyInfo.text = ""
                removeCandidatePicker()
            }
        }
        val recognizeOffline = Button(this).apply {
            text = "离线识别"
            setOnClickListener { recognizeOffline() }
        }
        val recognizeOnline = Button(this).apply {
            text = "在线备用"
            setOnClickListener { recognizeOnline() }
        }
        actions.addView(clear, LinearLayout.LayoutParams(0, dp(48), 0.8f))
        actions.addView(recognizeOffline, LinearLayout.LayoutParams(0, dp(48), 1.1f))
        actions.addView(recognizeOnline, LinearLayout.LayoutParams(0, dp(48), 1.1f))
        root.addView(actions)

        val scroll = ScrollView(this)
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        result = TextView(this).apply {
            text = "识别结果：—"
            textSize = 30f
            setTextColor(Color.rgb(30, 40, 55))
        }
        code = TextView(this).apply {
            text = "98版五笔编码：等待查询"
            textSize = 19f
            setTextColor(Color.rgb(25, 105, 85))
            setPadding(0, dp(12), 0, dp(8))
        }
        keyInfo = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(75, 85, 100))
        }
        details.addView(result)
        details.addView(code)
        details.addView(keyInfo)
        scroll.addView(details)
        val scrollParams = LinearLayout.LayoutParams(-1, 0, 1f)
        scrollParams.topMargin = dp(12)
        root.addView(scroll, scrollParams)
        setContentView(root)
    }

    private fun recognizeOffline() {
        if (!canvas.hasInk()) {
            status.text = "请先手写一个汉字"
            return
        }
        val engine = localRecognizer
        if (engine == null) {
            status.text = "本地模型没有成功加载，请使用“在线备用”"
            return
        }
        var bitmap: Bitmap? = null
        try {
            status.text = "正在进行本地离线识别…"
            bitmap = canvas.renderToBitmap()
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val gray = ByteArray(width * height)
            for (i in pixels.indices) {
                val color = pixels[i]
                val red = (color shr 16) and 0xff
                val green = (color shr 8) and 0xff
                val blue = color and 0xff
                gray[i] = ((299 * red + 587 * green + 114 * blue) / 1000).toByte()
            }
            val input = FloatArray(64 * 64)
            if (!engine.preprocess(gray, width, height, input)) {
                status.text = "没有检测到有效笔画，请重新书写"
                return
            }
            val candidates = engine.predict(input, 10)
                .map { it.text }
                .filter { it.isNotBlank() && it != "?" }
                .distinct()
            if (candidates.isEmpty()) {
                status.text = "离线识别没有得到候选字，请换一种写法再试"
            } else {
                status.text = "本地离线识别完成，请选择候选字"
                showCandidates(candidates)
            }
        } catch (error: Throwable) {
            status.text = "本地识别异常，应用已保护未退出：" +
                (error.localizedMessage ?: error.javaClass.simpleName)
        } finally {
            bitmap?.recycle()
        }
    }

    private fun recognizeOnline() {
        if (!canvas.hasInk()) {
            status.text = "请先手写一个汉字"
            return
        }
        if (onlineBusy) return
        val recognizer = onlineRecognizer
        if (recognizer == null) {
            status.text = "在线识别引擎初始化失败"
            return
        }
        val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("zh-Hans")
        if (identifier == null) {
            status.text = "当前版本暂不支持中文在线识别模型"
            return
        }
        val model = DigitalInkRecognitionModel.builder(identifier).build()
        onlineBusy = true
        status.text = "正在检查在线模型…"
        try {
            RemoteModelManager.getInstance().isModelDownloaded(model)
                .addOnSuccessListener { downloaded ->
                    if (downloaded) {
                        runOnlineRecognition(recognizer)
                    } else {
                        status.text = "首次使用在线备用识别，需要下载中文模型…"
                        try {
                            RemoteModelManager.getInstance()
                                .download(model, DownloadConditions.Builder().build())
                                .addOnSuccessListener { runOnlineRecognition(recognizer) }
                                .addOnFailureListener { error ->
                                    onlineBusy = false
                                    status.text = "在线模型下载失败；离线识别仍可使用：" +
                                        (error.localizedMessage ?: "未知错误")
                                }
                        } catch (error: Throwable) {
                            onlineBusy = false
                            status.text = "在线模型下载异常：" +
                                (error.localizedMessage ?: error.javaClass.simpleName)
                        }
                    }
                }
                .addOnFailureListener { error ->
                    onlineBusy = false
                    status.text = "在线模型状态检查失败：" +
                        (error.localizedMessage ?: "未知错误")
                }
        } catch (error: Throwable) {
            onlineBusy = false
            status.text = "在线识别初始化异常：" +
                (error.localizedMessage ?: error.javaClass.simpleName)
        }
    }

    private fun runOnlineRecognition(recognizer: DigitalInkRecognizer) {
        try {
            status.text = "正在进行在线备用识别…"
            val context = RecognitionContext.builder()
                .setWritingArea(WritingArea(canvas.width.toFloat(), canvas.height.toFloat()))
                .build()
            recognizer.recognize(canvas.toInk(), context)
                .addOnSuccessListener { recognition ->
                    onlineBusy = false
                    val candidates = recognition.candidates.map { it.text }.distinct().take(10)
                    if (candidates.isEmpty()) {
                        status.text = "在线识别没有得到候选字"
                    } else {
                        status.text = "在线备用识别完成，请选择候选字"
                        showCandidates(candidates)
                    }
                }
                .addOnFailureListener { error ->
                    onlineBusy = false
                    status.text = "在线识别失败：" + (error.localizedMessage ?: "未知错误")
                }
        } catch (error: Throwable) {
            onlineBusy = false
            status.text = "在线识别异常：" +
                (error.localizedMessage ?: error.javaClass.simpleName)
        }
    }

    private fun loadCodeTable() {
        try {
            assets.open("wubi98.txt").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val parts = line.trim().removePrefix("\uFEFF").split(Regex("\\s+"))
                    if (parts.size >= 2 && parts[0].codePointCount(0, parts[0].length) == 1) {
                        val char = parts[0]
                        val candidate = parts[1].uppercase()
                        val old = codeMap[char]
                        if (old == null || candidate.length > old.length) codeMap[char] = candidate
                    }
                }
            }
        } catch (_: Exception) {
            // The workflow downloads the 98-Wubi code table into this asset.
        }
    }

    private fun showCandidates(candidates: List<String>) {
        result.text = "识别候选："
        lookup(candidates.first())
        removeCandidatePicker()
        val picker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "candidate_picker"
        }
        candidates.forEach { candidate ->
            val item = TextView(this).apply {
                text = candidate
                textSize = 24f
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setTextColor(Color.rgb(35, 75, 145))
                setOnClickListener { lookup(candidate) }
            }
            picker.addView(item)
        }
        val root = (findViewById<View>(android.R.id.content) as ViewGroup)
            .getChildAt(0) as LinearLayout
        root.addView(picker, root.childCount - 1)
    }

    private fun removeCandidatePicker() {
        val root = (findViewById<View>(android.R.id.content) as? ViewGroup)
            ?.getChildAt(0) as? LinearLayout ?: return
        val picker = root.findViewWithTag<View>("candidate_picker")
        if (picker != null) root.removeView(picker)
    }

    private fun lookup(char: String) {
        val single = String(Character.toChars(char.codePointAt(0)))
        result.text = "当前汉字：$single"
        val found = codeMap[single]
        if (found == null) {
            code.text = "98版五笔编码：暂未收录"
            keyInfo.text = "该字可能属于扩展字集，后续可接入完整拆分库。"
            return
        }
        code.text = "98版五笔全码：$found"
        keyInfo.text = found.mapIndexed { index, key ->
            val name = keyNames[key] ?: "键位"
            "${index + 1}. $key 键：$name"
        }.joinToString("\n") +
            "\n\n以上为编码键位提示；准确的字根形体拆分与笔顺展示将在接入专用拆分字库后补齐。"
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        localRecognizer?.close()
        onlineRecognizer?.close()
        super.onDestroy()
    }
}
