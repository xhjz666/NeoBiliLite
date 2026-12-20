// ============================================================================
// NeoBiliLite v1.2 — 对话页模型选择（阶段 7 · feat 1）
// 规则：用户不选就一直用后端默认模型（返回 null）；用户选过后记住该场景选择，
// 后台换默认不影响他；若该模型被下架（不在 /api/config/scenes 列表里）则自动回落默认。
// ============================================================================
package com.bililite.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object ModelChoice {
    private const val PREF = "bililite_model_choice"
    private const val KEY_PREFIX = "scene_"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** 返回用户为该场景选择的 modelId；未选返回 null（=用后端默认）。 */
    fun selected(ctx: Context, feature: String): String? =
        prefs(ctx).getString(KEY_PREFIX + feature, null)?.takeIf { it.isNotBlank() }

    fun save(ctx: Context, feature: String, modelId: String?) {
        if (modelId.isNullOrBlank()) prefs(ctx).edit().remove(KEY_PREFIX + feature).apply()
        else prefs(ctx).edit().putString(KEY_PREFIX + feature, modelId).apply()
    }

    fun clearAll(ctx: Context) = prefs(ctx).edit().clear().apply()

    data class ModelItem(val id: String, val name: String, val defaultFor: String? = null)

    /** 拉取 /api/config/scenes 并解析出模型列表 + 各场景默认模型。 */
    suspend fun load(ctx: Context): Config = withContext(Dispatchers.IO) {
        val json = try { BackendApi.scenes(ctx) } catch (_: Exception) { JSONObject() }
        val models = JSONArray()
        // 兼容 data.models / data / models 三种结构
        val d = json.optJSONObject("data") ?: json
        val arr = d.optJSONArray("models") ?: d.optJSONArray("scenes") ?: json.optJSONArray("models") ?: JSONArray()
        val defaults = HashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", o.optString("modelId", "")).ifBlank { continue }
            val name = o.optString("name", o.optString("modelName", id))
            // v2.1.2: 带上倍率与标签徽章，供新版模型选择列表展示
            models.put(
                JSONObject().put("id", id).put("name", name)
                    .put("multiplier", o.optDouble("multiplier", 1.0))
                    .put("label", o.optString("label", o.optString("tag", "")))
            )
            val defFor = o.optString("defaultFor", o.optString("feature", ""))
            if (defFor.isNotBlank()) defaults[defFor] = id
        }
        // scenes 也可能是对象：{"summary":{"default":"xxx","models":[...]}, ...}
        d.optJSONObject("scenes")?.let { sceneObj ->
            val keys = sceneObj.keys()
            while (keys.hasNext()) {
                val f = keys.next()
                val so = sceneObj.optJSONObject(f) ?: continue
                so.optString("default", so.optString("defaultModel", "")).takeIf { it.isNotBlank() }
                    ?.let { defaults[f] = it }
            }
        }
        // v2.1 fix: 后端实际结构是 features:[{feature, defaultModelId}]，旧版没解析导致默认模型不显示
        d.optJSONArray("features")?.let { fa ->
            for (i in 0 until fa.length()) {
                val o = fa.optJSONObject(i) ?: continue
                val f = o.optString("feature", "")
                val mid = o.optString("defaultModelId", "")
                if (f.isNotBlank() && mid.isNotBlank()) defaults[f] = mid
            }
        }
        Config(models, defaults)
    }

    data class Config(val models: JSONArray, val defaults: Map<String, String>)

    /** 校验已保存的选择是否仍有效（未被下架）；无效则回落默认（清除本地选择）。 */
    fun reconcile(ctx: Context, feature: String, config: Config) {
        val sel = selected(ctx, feature) ?: return
        var found = false
        for (i in 0 until config.models.length()) {
            if (config.models.optJSONObject(i)?.optString("id") == sel) { found = true; break }
        }
        if (!found) save(ctx, feature, null) // 下架 → 自动回落默认
    }
}
