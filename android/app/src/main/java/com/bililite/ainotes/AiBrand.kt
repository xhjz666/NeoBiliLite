package com.bililite.ainotes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v2.4.1: 模型品牌识别 + 自绘徽标。
 *
 * 为什么不用官方 Logo 图片：
 *   ① 各家 Logo 是注册商标，随包分发有授权风险；
 *   ② 几十个 PNG/SVG 会让包体多出几百 KB，而这些图标只在模型列表里出现一次；
 *   ③ 后端以后可能随时上架新模型（甚至是自建/微调模型），图片资源无法覆盖，
 *      而「按名称关键词识别」可以立刻给出一个像样的图标，认不出来时再回落到首字母渐变。
 *
 * 所以这里是「品牌色 + 品牌代号」的矢量徽标：视觉上足够区分（各家主色差异很大），
 * 又不涉及素材版权，且新增品牌只要在下面的表里加一行。
 *
 * 识别逻辑：把模型 id / 名称 / 标签拼成一个小写串，逐个品牌找命中的关键词，
 * 取「命中最长关键词」的那个品牌（越长越具体，避免 "yi" 这类短词误伤）。
 */
data class AiBrand(
    /** 内部标识，仅用于日志与去重 */
    val id: String,
    /** 展示名（英文品牌名） */
    val name: String,
    /** 厂商中文名，列表副标题用 */
    val vendor: String,
    /** 徽标文字，2~3 个字符 */
    val badge: String,
    /** 主色（渐变起点） */
    val colorA: Long,
    /** 辅色（渐变终点） */
    val colorB: Long,
    /** 命中关键词（全小写）；越长越优先 */
    val keys: List<String>,
)

object AiBrands {

    // ---------- 国外主流 ----------
    val OPENAI = AiBrand(
        "openai", "ChatGPT", "OpenAI", "GPT", 0xFF10A37F, 0xFF0B7A5E,
        listOf("chatgpt", "openai", "gpt-4", "gpt-3", "gpt4", "gpt35", "gpt-5", "gpt5",
            "o1-preview", "o1-mini", "o3-mini", "o4-mini", "davinci", "text-embedding")
    )
    val CLAUDE = AiBrand(
        "claude", "Claude", "Anthropic", "CL", 0xFFD97757, 0xFFB4552F,
        listOf("anthropic", "claude")
    )
    val GEMINI = AiBrand(
        "gemini", "Gemini", "Google", "GEM", 0xFF4285F4, 0xFF9B72CB,
        listOf("gemini", "gemma", "bard", "palm-2", "vertex-ai")
    )
    val LLAMA = AiBrand(
        "llama", "Llama", "Meta", "LMA", 0xFF0866FF, 0xFF0A4BD6,
        listOf("meta-llama", "llama-2", "llama-3", "llama3", "llama4", "llama")
    )
    val MISTRAL = AiBrand(
        "mistral", "Mistral", "Mistral AI", "MIS", 0xFFFF7000, 0xFFE03E00,
        listOf("mixtral", "codestral", "pixtral", "mistral")
    )
    val GROK = AiBrand(
        "grok", "Grok", "xAI", "GRK", 0xFF2B2B2B, 0xFF0F0F0F,
        listOf("grok", "xai-")
    )
    val COHERE = AiBrand(
        "cohere", "Command", "Cohere", "COH", 0xFF39594D, 0xFF6E9A87,
        listOf("command-r", "cohere", "embed-english", "embed-multilingual")
    )
    val MICROSOFT = AiBrand(
        "microsoft", "Phi", "Microsoft", "PHI", 0xFF0078D4, 0xFF00B7C3,
        listOf("phi-3", "phi-4", "phi3", "phi4")
    )
    val PERPLEXITY = AiBrand(
        "perplexity", "Sonar", "Perplexity", "PPX", 0xFF20808D, 0xFF14B8A6,
        listOf("perplexity", "pplx", "sonar")
    )
    val AMAZON = AiBrand(
        "amazon", "Nova", "Amazon", "NOV", 0xFFFF9900, 0xFFE07B00,
        listOf("amazon-nova", "nova-pro", "nova-lite", "nova-micro", "titan-", "bedrock")
    )

    // ---------- 国内主流 ----------
    val DEEPSEEK = AiBrand(
        "deepseek", "DeepSeek", "深度求索", "DS", 0xFF4D6BFE, 0xFF2A43C7,
        listOf("deepseek")
    )
    val GLM = AiBrand(
        "glm", "GLM", "智谱 AI", "GLM", 0xFF2E5BFF, 0xFF0B1F6B,
        listOf("chatglm", "codegeex", "zhipu", "glm-4", "glm4", "glm-3", "glm")
    )
    val QWEN = AiBrand(
        "qwen", "Qwen", "阿里通义", "QW", 0xFF615CED, 0xFF8B5CF6,
        listOf("qwen", "tongyi", "dashscope", "qwq")
    )
    val KIMI = AiBrand(
        "kimi", "Kimi", "月之暗面", "K", 0xFF2B2B2B, 0xFF666666,
        listOf("moonshot", "kimi")
    )
    val DOUBAO = AiBrand(
        "doubao", "豆包", "字节跳动", "DB", 0xFF3D6CFF, 0xFF00C8FF,
        listOf("doubao", "volcengine", "ark-", "ep-202")
    )
    val ERNIE = AiBrand(
        "ernie", "文心一言", "百度", "ERN", 0xFF2932E1, 0xFF00A0FF,
        listOf("ernie", "qianfan")
    )
    val HUNYUAN = AiBrand(
        "hunyuan", "混元", "腾讯", "HY", 0xFF0057FF, 0xFF00A4FF,
        listOf("hunyuan")
    )
    val SPARK = AiBrand(
        "spark", "星火", "科大讯飞", "SPK", 0xFFFF7A00, 0xFFFF3B30,
        listOf("xinghuo", "iflytek", "spark")
    )
    val MINIMAX = AiBrand(
        "minimax", "MiniMax", "MiniMax", "MM", 0xFFFF4D6D, 0xFFFF8A3D,
        listOf("minimax", "abab")
    )
    val YI = AiBrand(
        "yi", "Yi", "零一万物", "Yi", 0xFF12C2A0, 0xFF0E9F6E,
        listOf("01-ai", "yi-large", "yi-lightning", "yi-vision", "yi-medium", "yi-34b")
    )
    val BAICHUAN = AiBrand(
        "baichuan", "百川", "百川智能", "BC", 0xFFFF8A00, 0xFFFFB020,
        listOf("baichuan")
    )
    val STEP = AiBrand(
        "step", "Step", "阶跃星辰", "ST", 0xFF4B5BFB, 0xFF7A5AF8,
        listOf("stepfun", "step-1", "step-2", "step-3")
    )
    val SENSENOVA = AiBrand(
        "sensenova", "日日新", "商汤", "SN", 0xFF0E4C92, 0xFF1BA3D8,
        listOf("sensenova", "sensechat", "sense-time")
    )
    val INTERNLM = AiBrand(
        "internlm", "书生", "上海 AI Lab", "ILM", 0xFF2B4EFF, 0xFF00B2FF,
        listOf("internlm", "intern-")
    )
    val MINICPM = AiBrand(
        "minicpm", "MiniCPM", "面壁智能", "CPM", 0xFF6A5ACD, 0xFF00BFFF,
        listOf("minicpm")
    )
    val SKYWORK = AiBrand(
        "skywork", "天工", "昆仑万维", "SKY", 0xFFFF5E00, 0xFFFFB300,
        listOf("skywork")
    )
    val BLUELM = AiBrand(
        "bluelm", "BlueLM", "vivo", "BL", 0xFF415FFF, 0xFF00A6FF,
        listOf("bluelm")
    )

    /**
     * 顺序 = 同长度关键词的优先级。长关键词永远优先，
     * 所以 "gpt-4o" 不会被 "o1" 之类的短词抢走。
     */
    val all: List<AiBrand> = listOf(
        OPENAI, CLAUDE, GEMINI, LLAMA, MISTRAL, GROK, COHERE, MICROSOFT, PERPLEXITY, AMAZON,
        DEEPSEEK, GLM, QWEN, KIMI, DOUBAO, ERNIE, HUNYUAN, SPARK, MINIMAX, YI,
        BAICHUAN, STEP, SENSENOVA, INTERNLM, MINICPM, SKYWORK, BLUELM
    )

    /**
     * 按模型 id / 名称 / 标签识别品牌，识别不出返回 null（调用方回落到首字母渐变图标）。
     * 不区分大小写；中文关键词也支持（后端可能直接返回「混元」这种名字）。
     */
    fun detect(vararg texts: String?): AiBrand? {
        val hay = buildString {
            texts.forEach { t ->
                if (!t.isNullOrBlank()) {
                    if (isNotEmpty()) append(' ')
                    append(t.lowercase())
                }
            }
        }
        if (hay.isBlank()) return null
        var best: AiBrand? = null
        var bestLen = 0
        for (b in all) {
            for (k in b.keys) {
                // 命中的关键词越长越具体；同长度时先出现的品牌胜出（列表顺序即优先级）
                if (k.length > bestLen && hay.contains(k)) {
                    best = b
                    bestLen = k.length
                }
            }
        }
        return best
    }

    /** 供设置页做「已识别的品牌」小字提示 */
    fun labelOf(brand: AiBrand?): String? = brand?.let { "${it.vendor} · ${it.name}" }
}

/**
 * 品牌徽标：圆角方块 + 品牌色渐变 + 代号。
 * 无品牌时回落到「名称首字母 + 散列渐变」，保证列表里每一项都有图标，不会出现空洞。
 */
@Composable
internal fun AiBrandBadge(
    brand: AiBrand?,
    name: String,
    size: Dp = 40.dp,
    cornerRatio: Float = 0.30f,
) {
    val shape = RoundedCornerShape(size * cornerRatio)
    Box(
        Modifier.size(size).clip(shape)
            .background(
                if (brand != null) Brush.linearGradient(listOf(Color(brand.colorA), Color(brand.colorB)))
                else modelIconBrush(name)
            ),
        contentAlignment = Alignment.Center
    ) {
        // 顶部一层微光，让纯色块看起来有立体感（不引入任何图片）
        Box(
            Modifier.matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )
        if (brand != null) {
            // v3.3.0：认识的品牌直接画矢量符号（鲸尾、Z 折线、六边花……），
            // 比两个字母更好认；认不出来才退回首字母。
            AiModelGlyph(
                brandId = brand.id,
                color = Color.White,
                modifier = Modifier.fillMaxSize().padding(size * 0.24f)
            )
        } else {
            val text = if (name.isBlank()) "AI" else name.trim().take(1).uppercase()
            Text(
                text,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.44f).sp,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
            )
        }
    }
}