package cn.xcyh.wubi98

import android.app.Activity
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
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {
    private lateinit var canvas: InkCanvasView
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var code: TextView
    private lateinit var keyInfo: TextView
    private lateinit var recognizer: DigitalInkRecognizer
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
        buildRecognizer()
        buildScreen()
        status.text = "首次识别需下载中文手写模型（约20MB）"
    }

    private fun buildRecognizer() {
        val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("zh-Hans")
        val model = DigitalInkRecognitionModel.builder(identifier!!).build()
        recognizer = DigitalInkRecognition.getClient(
            DigitalInkRecognizerOptions.builder(model).build()
        )
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.rgb(246, 247, 249))
        }
        val title = TextView(this).apply {
            text = "98五笔拆字查询"
            textSize = 23f
            setTextColor(Color.rgb(30, 40, 55))
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(title, LinearLayout.LayoutParams(-1, dp(42)))
        status = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(105, 115, 128))
            text = "正在准备手写识别…"
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(30)))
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
        val recognize = Button(this).apply {
            text = "识别并查询"
            setOnClickListener { recognizeHandwriting() }
        }
        actions.addView(clear, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(recognize, LinearLayout.LayoutParams(0, dp(48), 1f))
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
            // The build workflow downloads the published 98-Wubi code table into this asset.
        }
    }

    private fun recognizeHandwriting() {
        if (!canvas.hasInk()) {
            status.text = "请先手写一个汉字"
            return
        }
        status.text = "正在准备中文识别模型…"
        val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("zh-Hans")!!
        val model = DigitalInkRecognitionModel.builder(identifier).build()
        RemoteModelManager.getInstance()
            .download(model, DownloadConditions.Builder().build())
            .addOnSuccessListener {
                status.text = "正在识别…"
                val context = RecognitionContext.builder()
                    .setWritingArea(WritingArea(canvas.width.toFloat(), canvas.height.toFloat()))
                    .build()
                recognizer.recognize(canvas.toInk(), context)
                    .addOnSuccessListener { recognition ->
                        val candidates = recognition.candidates.map { it.text }.distinct().take(5)
                        if (candidates.isEmpty()) {
                            status.text = "没有识别出来，请写大一些再试"
                        } else {
                            status.text = "请选择识别结果"
                            showCandidates(candidates)
                        }
                    }
                    .addOnFailureListener { error ->
                        status.text = "识别失败：" + (error.localizedMessage ?: "未知错误")
                    }
            }
            .addOnFailureListener { error ->
                status.text = "模型下载失败，请检查网络：" + (error.localizedMessage ?: "")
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
        val root = (findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0) as LinearLayout
        root.addView(picker, root.childCount - 1)
    }

    private fun removeCandidatePicker() {
        val root = (findViewById<View>(android.R.id.content) as? ViewGroup)?.getChildAt(0) as? LinearLayout ?: return
        val picker = root.findViewWithTag<View>("candidate_picker")
        if (picker != null) root.removeView(picker)
    }

    private fun lookup(char: String) {
        val cp = char.codePointAt(0)
        val single = String(Character.toChars(cp))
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
        }.joinToString("\n") + "\n\n以上为编码键位提示；准确的字根形体拆分与笔顺展示将在接入专用拆分字库后补齐。"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        if (::recognizer.isInitialized) recognizer.close()
    }
}
