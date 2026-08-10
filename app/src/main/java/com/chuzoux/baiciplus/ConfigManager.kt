package com.chuzoux.baiciplus

import android.content.Context
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.json.JSONObject
import java.io.File

data class UserConfig(
    var enabled: Boolean = true,
    var avatarPath: String? = null,
    var customName: String = "BczUser",
    var bczId: String = "888888",
    var grade: Int = 15,
    var copperCount: Int = 9999,
    var disableUpdates: Boolean = false,
    var totalWords: Int = 5000,
    var continueDays: Int = 100
)

object ConfigManager {
    private const val TAG = "BaiCiPLUS"
    private const val TARGET_PACKAGE = "com.jiongji.andriod.card"
    private const val CONFIG_DIR = "/data/data/$TARGET_PACKAGE/files"
    private const val CONFIG_FILE = "baicizhan_lsp_config.json"

    /**
     * 读取目标应用私有目录中的配置。
     * 使用 Android 自带 JSONObject，避免嵌入模块与目标应用的 Gson 版本冲突。
     */
    fun loadConfig(@Suppress("UNUSED_PARAMETER") lpparam: XC_LoadPackage.LoadPackageParam): UserConfig {
        return try {
            val configFile = File(CONFIG_DIR, CONFIG_FILE)
            XposedBridge.log("$TAG: 配置文件路径: ${configFile.absolutePath}")

            if (!configFile.isFile || !configFile.canRead()) {
                XposedBridge.log("$TAG: 配置文件不存在或不可读，使用默认配置")
                return UserConfig()
            }

            val json = JSONObject(configFile.readText())
            val avatarPath = if (json.has("avatarPath") && !json.isNull("avatarPath")) {
                json.optString("avatarPath").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }

            UserConfig(
                enabled = json.optBoolean("enabled", true),
                avatarPath = avatarPath,
                customName = json.optString("customName", "BczUser"),
                bczId = json.optString("bczId", "888888"),
                grade = json.optInt("grade", 15),
                copperCount = json.optInt("copperCount", 9999).coerceAtLeast(0),
                disableUpdates = json.optBoolean("disableUpdates", false),
                totalWords = json.optInt("totalWords", 5000).coerceAtLeast(0),
                continueDays = json.optInt("continueDays", 100).coerceAtLeast(0)
            ).also {
                XposedBridge.log(
                    "$TAG: 读取配置成功 - enabled=${it.enabled}, name=${it.customName}, " +
                        "id=${it.bczId}, grade=${it.grade}, copper=${it.copperCount}, " +
                        "disableUpdates=${it.disableUpdates}"
                )
            }
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 加载配置失败 - ${e.message}")
            XposedBridge.log(e)
            UserConfig()
        }
    }

    /**
     * 配置由百词斩进程内的弹窗保存，因此直接写入目标应用 files 目录。
     */
    fun saveConfig(context: Context, config: UserConfig) {
        try {
            val configDir = File(CONFIG_DIR)
            if (!configDir.exists() && !configDir.mkdirs()) {
                throw IllegalStateException("无法创建配置目录")
            }

            val json = JSONObject().apply {
                put("enabled", config.enabled)
                put("avatarPath", config.avatarPath ?: JSONObject.NULL)
                put("customName", config.customName)
                put("bczId", config.bczId)
                put("grade", config.grade)
                put("copperCount", config.copperCount.coerceAtLeast(0))
                put("disableUpdates", config.disableUpdates)
                put("totalWords", config.totalWords.coerceAtLeast(0))
                put("continueDays", config.continueDays.coerceAtLeast(0))
            }.toString()

            val configFile = File(configDir, CONFIG_FILE)
            val tempFile = File(configDir, "$CONFIG_FILE.tmp")
            tempFile.writeText(json)
            if (configFile.exists() && !configFile.delete()) {
                throw IllegalStateException("无法覆盖旧配置")
            }
            if (!tempFile.renameTo(configFile)) {
                tempFile.copyTo(configFile, overwrite = true)
                tempFile.delete()
            }

            android.util.Log.d(TAG, "配置已保存到: ${configFile.absolutePath}")

            // 独立安装模块时保留一份备份；嵌入模式下通常与主文件路径相同。
            runCatching {
                val backupFile = File(context.filesDir, CONFIG_FILE)
                if (backupFile.absolutePath != configFile.absolutePath) {
                    backupFile.writeText(json)
                }
            }
        } catch (e: Throwable) {
            android.util.Log.e(TAG, "保存配置失败", e)
        }
    }
}
