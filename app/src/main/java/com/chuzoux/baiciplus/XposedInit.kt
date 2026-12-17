package com.chuzoux.baiciplus

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class XposedInit : IXposedHookLoadPackage {

    companion object {
        const val TARGET_PACKAGE = "com.jiongji.andriod.card"
        const val TAG = "BaiCiPLUS"
        private const val AVATAR_REQUEST_CODE = 0x4BC1
        private const val AVATAR_FILE_NAME = "baiciplus_avatar_image"
        private const val MAX_AVATAR_FILE_SIZE = 20L * 1024L * 1024L
    }

    @Volatile
    private var runtimeConfig: UserConfig = UserConfig()

    @Volatile
    private var activeConfigDialog: android.app.AlertDialog? = null

    @Volatile
    private var activeAvatarPreview: android.widget.ImageView? = null

    @Volatile
    private var activeAvatarStatus: android.widget.TextView? = null

    @Volatile
    private var pendingAvatarUri: android.net.Uri? = null

    @Volatile
    private var clearAvatarRequested: Boolean = false

    @Volatile
    private var activeMyTabFragment: java.lang.ref.WeakReference<Any>? = null

    private val hookedActivityResultClasses = mutableSetOf<String>()
    private val avatarResultLock = Any()
    private var lastHandledAvatarUri: String? = null
    private var lastHandledAvatarAt: Long = 0L

    private val avatarBitmapCacheLock = Any()
    private var cachedAvatarPath: String? = null
    private var cachedAvatarModified: Long = -1L
    private var cachedAvatarBitmap: android.graphics.Bitmap? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // 严格检查包名和进程名，避免在其他应用或子进程中加载
        if (lpparam.packageName != TARGET_PACKAGE) return
        if (lpparam.processName != TARGET_PACKAGE) {
            XposedBridge.log("$TAG: 跳过子进程 - ${lpparam.processName}")
            return
        }

        XposedBridge.log("$TAG: 百词斩模块已加载 - 包名: ${lpparam.packageName}, 进程: ${lpparam.processName}")

        // 必须最先注册。百词斩 7.8.12 会在 LoadingPageActivity.onCreate() 中
        // 调用 oa.s.a(Context) 校验官方签名；LSPatch 重签名后原逻辑会直接抛异常。
        hookSafely("LSPatch签名兼容") {
            hookLspatchSignatureCompatibility(lpparam)
        }

        try {
            runtimeConfig = ConfigManager.loadConfig(lpparam)
            val config = runtimeConfig

            // 无论内部开关是否开启，都保留个人主页右上角设置按钮的长按配置入口。
            // 这样即使误关了模块，也可以通过长按重新开启。
            hookSafely("个人主页长按配置入口") {
                hookMyTabSettingsLongPress(lpparam)
            }

            // 更新禁用开关独立于资料修改功能。Hook 始终注册，运行时读取最新配置。
            hookSafely("禁用更新") {
                hookDisableUpdates(lpparam)
            }

            if (!config.enabled) {
                XposedBridge.log("$TAG: 模块内部开关未启用，仅保留长按配置入口")
                return
            }

            XposedBridge.log("$TAG: 配置加载成功，开始Hook")
            XposedBridge.log("$TAG: - 头像: ${config.avatarPath.orEmpty()}")
            XposedBridge.log("$TAG: - 用户名: ${config.customName}")
            XposedBridge.log("$TAG: - 年级: ${config.grade}")
            XposedBridge.log("$TAG: - 铜板: ${config.copperCount}")
            XposedBridge.log("$TAG: - 禁用更新: ${config.disableUpdates}")
            XposedBridge.log("$TAG: - 总单词数: ${config.totalWords}")
            XposedBridge.log("$TAG: - 坚持天数: ${config.continueDays}")

            // 每个Hook组独立进行异常保护，避免单点失败导致整体崩溃
            hookSafely("学习日历") {
                CalendarDisplay.install(lpparam.classLoader) { runtimeConfig.enabled }
            }
            hookSafely("用户信息") {
                hookUserRecord(lpparam, config)
            }

            hookSafely("个人主页学习数据") {
                hookMyPageAchievement(lpparam, config)
            }

            hookSafely("个人主页铜板显示") {
                hookCopperDisplay(lpparam, config)
            }

            hookSafely("学习进度") {
                hookProgress(lpparam, config)
            }

            hookSafely("连续学习天数") {
                hookWinStreakStatus(lpparam, config)
            }

            hookSafely("SharedPreferences学习数据") {
                hookSharedPreferences(lpparam, config)
            }

            // 调试用 TextView Hook 在发布版本中禁用，避免性能问题和意外修改
            // hookStudyTextView(lpparam)

        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 初始化失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    /**
     * 独立异常保护包装器
     * 确保单个Hook失败不会影响其他Hook的注册
     */
    private inline fun hookSafely(name: String, block: () -> Unit) {
        try {
            block()
            XposedBridge.log("$TAG: $name Hook注册成功")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: $name Hook注册失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    /**
     * LSPatch 会重新签名目标 APK。百词斩 7.8.12 在启动页中调用
     * oa.s.a(Context) 对签名 MD5 做硬编码校验，不匹配时抛出 SignatureException。
     *
     * 这里只跳过该无返回值校验方法，不修改 PackageManager，也不影响其他业务逻辑。
     * 必须在 LoadingPageActivity.onCreate() 执行前完成注册。
     */
    private fun hookLspatchSignatureCompatibility(
        lpparam: XC_LoadPackage.LoadPackageParam
    ) {
        val signatureChecker = XposedHelpers.findClass(
            "oa.s",
            lpparam.classLoader
        )

        XposedHelpers.findAndHookMethod(
            signatureChecker,
            "a",
            android.content.Context::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    // void 方法设置 result 后会跳过原方法，从而避免重签名导致的启动异常。
                    param.result = null
                    XposedBridge.log("$TAG: 已跳过百词斩启动签名校验 oa.s.a(Context)")
                }
            }
        )
    }

    /**
     * 禁用百词斩应用更新。
     *
     * 7.8.12 同时存在两套版本检查模型：
     * 1. AppNewVersionResult + UpgradeManager.UpdateType
     * 2. BczVersionInfo.has_new_version
     *
     * 所有 Hook 都在运行时读取 runtimeConfig，因此保存开关后无需重新安装模块；
     * 为了让已发起的检查完全停止，仍建议强制停止百词斩后重新打开。
     */
    private fun hookDisableUpdates(lpparam: XC_LoadPackage.LoadPackageParam) {
        // 新版更新类型判断：0=NONE、1=NEW、2=APPLE_TEST_FLIGHT。
        try {
            val updateTypeClass = XposedHelpers.findClass(
                "com.baicizhan.client.business.managers.upgrade.UpgradeManager\$UpdateType",
                lpparam.classLoader
            )
            XposedHelpers.findAndHookMethod(
                updateTypeClass,
                "typeOf",
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!runtimeConfig.disableUpdates) return
                        param.result = XposedHelpers.getStaticObjectField(updateTypeClass, "NONE")
                        XposedBridge.log("$TAG: 已拦截新版更新类型判断")
                    }
                }
            )
            XposedBridge.log("$TAG: 禁用更新 Hook成功：UpgradeManager.UpdateType.typeOf")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: UpdateType Hook失败 - ${e.message}")
        }

        // AppNewVersionResult 的部分业务代码会直接读取 type 字段，因此同时清零字段。
        try {
            val resultClass = XposedHelpers.findClass(
                "com.baicizhan.online.bcz_system_api.AppNewVersionResult",
                lpparam.classLoader
            )
            XposedBridge.hookAllConstructors(
                resultClass,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!runtimeConfig.disableUpdates) return
                        runCatching { XposedHelpers.setIntField(param.thisObject, "type", 0) }
                    }
                }
            )
            XposedHelpers.findAndHookMethod(
                resultClass,
                "getType",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (runtimeConfig.disableUpdates) param.result = 0
                    }
                }
            )
            XposedBridge.log("$TAG: 禁用更新 Hook成功：AppNewVersionResult")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: AppNewVersionResult Hook失败 - ${e.message}")
        }

        // 旧版检查链路。
        try {
            val versionInfoClass = XposedHelpers.findClass(
                "com.baicizhan.online.bcz_system_api.BczVersionInfo",
                lpparam.classLoader
            )
            XposedHelpers.findAndHookMethod(
                versionInfoClass,
                "isHas_new_version",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (runtimeConfig.disableUpdates) param.result = false
                    }
                }
            )
            XposedHelpers.findAndHookMethod(
                versionInfoClass,
                "setHas_new_version",
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (runtimeConfig.disableUpdates) param.args[0] = false
                    }
                }
            )
            XposedBridge.log("$TAG: 禁用更新 Hook成功：BczVersionInfo")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: BczVersionInfo Hook失败 - ${e.message}")
        }

        // 最后一层保护：即使某个页面拿到了更新结果，也不允许启动 APK 下载。
        try {
            val managerClass = XposedHelpers.findClass(
                "com.baicizhan.client.business.managers.upgrade.UpgradeManager",
                lpparam.classLoader
            )
            XposedBridge.hookAllMethods(
                managerClass,
                "s",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (runtimeConfig.disableUpdates) {
                            param.result = null
                            XposedBridge.log("$TAG: 已阻止更新包下载")
                        }
                    }
                }
            )
            XposedBridge.log("$TAG: 禁用更新 Hook成功：UpgradeManager.s")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: UpgradeManager 下载拦截失败 - ${e.message}")
        }
    }

    private fun hookUserRecord(lpparam: XC_LoadPackage.LoadPackageParam, config: UserConfig) {
        try {
            // 根据反编译代码，实际的用户信息类是 UserRecord
            val userRecordClass = XposedHelpers.findClass(
                "com.baicizhan.client.business.dataset.models.UserRecord",
                lpparam.classLoader
            )

            XposedBridge.log("$TAG: 成功找到 UserRecord 类")

            // Hook getNickName() - 返回用户昵称
            try {
                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getNickName",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.customName.isNotEmpty()) {
                                val original = param.result
                                param.result = config.customName
                                XposedBridge.log("$TAG: Hook昵称 '${original}' -> '${config.customName}'")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getNickName Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getNickName Hook失败 - ${e.message}")
            }

            // Hook getDisplayName() - 返回显示名称
            try {
                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getDisplayName",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.customName.isNotEmpty()) {
                                val original = param.result
                                param.result = config.customName
                                XposedBridge.log("$TAG: Hook显示名 '${original}' -> '${config.customName}'")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getDisplayName Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getDisplayName Hook失败 - ${e.message}")
            }

            // Hook getUser() - 返回用户标识
            try {
                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getUser",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.bczId.isNotEmpty()) {
                                val original = param.result
                                param.result = config.bczId
                                XposedBridge.log("$TAG: Hook用户ID '${original}' -> '${config.bczId}'")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getUser Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getUser Hook失败 - ${e.message}")
            }

            // Hook getUniqueId() - 返回唯一ID
            try {
                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getUniqueId",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.bczId.isNotEmpty()) {
                                try {
                                    val customId = config.bczId.toIntOrNull() ?: 999999
                                    param.result = customId
                                    XposedBridge.log("$TAG: Hook唯一ID -> $customId")
                                } catch (e: Exception) {
                                    XposedBridge.log("$TAG: Hook唯一ID转换失败 - ${e.message}")
                                }
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getUniqueId Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getUniqueId Hook失败 - ${e.message}")
            }

            // Hook getRole() - 返回角色信息（包含年级）
            try {
                val roleClass = XposedHelpers.findClass(
                    "com.baicizhan.client.business.dataset.models.UserRecord\$Role",
                    lpparam.classLoader
                )

                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getRole",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.grade > 0) {
                                try {
                                    val roleObj = param.result
                                    if (roleObj != null) {
                                        // 修改Role对象的grade字段
                                        XposedHelpers.setIntField(roleObj, "grade", config.grade)
                                        XposedBridge.log("$TAG: Hook年级 -> ${config.grade}")
                                    } else {
                                        // 如果Role为null，创建新的Role对象
                                        val newRole = XposedHelpers.newInstance(roleClass, 1, config.grade)
                                        param.result = newRole
                                        XposedBridge.log("$TAG: 创建新Role对象，年级 -> ${config.grade}")
                                    }
                                } catch (e: Exception) {
                                    XposedBridge.log("$TAG: Hook年级失败 - ${e.message}")
                                }
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getRole Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getRole Hook失败 - ${e.message}")
            }

            // Hook getEducation() - 返回教育信息
            try {
                val educationClass = XposedHelpers.findClass(
                    "com.baicizhan.client.business.dataset.models.UserRecord\$Education",
                    lpparam.classLoader
                )

                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "getEducation",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val eduObj = param.result
                                if (eduObj != null && config.grade in 14..17) {
                                    // Education.schoolYear 使用 1-4 表示大一到大四，
                                    // UserRecord.Role.grade 则使用 14-17。
                                    val universityYear = config.grade - 13
                                    XposedHelpers.setBooleanField(eduObj, "isUniversity", true)
                                    XposedHelpers.setLongField(
                                        eduObj,
                                        "schoolYear",
                                        universityYear.toLong()
                                    )
                                    XposedBridge.log(
                                        "$TAG: Hook教育信息 -> ${GradeOptions.labelOf(config.grade)}"
                                    )
                                }
                            } catch (e: Exception) {
                                XposedBridge.log("$TAG: Hook教育信息失败 - ${e.message}")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getEducation Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getEducation Hook失败 - ${e.message}")
            }

            // Hook toString() - 用于调试
            try {
                XposedHelpers.findAndHookMethod(
                    userRecordClass,
                    "toString",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val original = param.result as String
                            if (config.customName.isNotEmpty() || config.bczId.isNotEmpty()) {
                                XposedBridge.log("$TAG: UserRecord.toString() 被调用")
                                XposedBridge.log("$TAG: 原始值: ${original.substring(0, minOf(100, original.length))}")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                // toString hook失败不影响主要功能
            }

        } catch (e: Exception) {
            XposedBridge.log("$TAG: Hook UserRecord失败 - ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * 百词斩 7.8.12 个人主页"我的学习"卡片的数据类：
     * com.baicizhan.main.activity.mytab.task.data.a
     *
     * 反编译后的原始 Kotlin 数据类实际为 Achievement(days, words)：
     * - 字段 a / 方法 e() / component1 a()：坚持天数
     * - 字段 b / 方法 f() / component2 b()：累计学习单词数
     *
     * 个人主页由 Jetpack Compose 的 UiAchievement.kt 直接调用 e() 和 f()，
     * 因此 Hook Progress、WinStreakStatus 不会影响这里的显示。
     */
    private fun hookMyPageAchievement(
        lpparam: XC_LoadPackage.LoadPackageParam,
        config: UserConfig
    ) {
        try {
            val achievementClass = XposedHelpers.findClass(
                "com.baicizhan.main.activity.mytab.task.data.a",
                lpparam.classLoader
            )

            fun hookIntGetter(methodName: String, valueProvider: () -> Int, label: String) {
                try {
                    XposedHelpers.findAndHookMethod(
                        achievementClass,
                        methodName,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                val targetValue = valueProvider()
                                if (targetValue < 0) return

                                val original = param.result
                                param.result = targetValue
                                XposedBridge.log(
                                    "$TAG: 个人主页$label $original -> $targetValue ($methodName)"
                                )
                            }
                        }
                    )
                    XposedBridge.log("$TAG: Achievement.$methodName Hook成功")
                } catch (e: Throwable) {
                    XposedBridge.log(
                        "$TAG: Achievement.$methodName Hook失败 - ${e.message}"
                    )
                }
            }

            // Compose 页面实际调用的两个 getter
            hookIntGetter("e", { config.continueDays }, "坚持天数")
            hookIntGetter("f", { config.totalWords }, "累计学习单词数")

            // 同时覆盖 Kotlin data class 的 component1/component2，避免其他绑定路径读取原值
            hookIntGetter("a", { config.continueDays }, "坚持天数")
            hookIntGetter("b", { config.totalWords }, "累计学习单词数")

            // 修改新创建对象的底层字段，保证 equals/toString/copy 等路径也拿到一致数据
            try {
                XposedHelpers.findAndHookConstructor(
                    achievementClass,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val obj = param.thisObject ?: return
                            if (config.continueDays >= 0) {
                                XposedHelpers.setIntField(obj, "a", config.continueDays)
                            }
                            if (config.totalWords >= 0) {
                                XposedHelpers.setIntField(obj, "b", config.totalWords)
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: Achievement构造方法 Hook成功")
            } catch (e: Throwable) {
                XposedBridge.log("$TAG: Achievement构造方法 Hook失败 - ${e.message}")
            }

            // 原页面在数值 >= 100000 时会显示成"10W"一类缩写；改为始终显示完整数字
            try {
                XposedHelpers.findAndHookMethod(
                    "com.baicizhan.main.activity.mytab.task.f",
                    lpparam.classLoader,
                    "c",
                    Integer::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val value = param.args[0] as? Int ?: return
                            param.result = value.toString()
                        }
                    }
                )
                XposedBridge.log("$TAG: 个人主页数字格式化 Hook成功")
            } catch (e: Throwable) {
                XposedBridge.log("$TAG: 个人主页数字格式化 Hook失败 - ${e.message}")
            }

            XposedBridge.log("$TAG: 个人主页学习数据 Hook注册完成")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 个人主页学习数据 Hook失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    /**
     * 百词斩 7.8.12 个人主页铜板最终显示模型：g8.b（ReadableCoinInfo）。
     * Compose 页面读取无参方法 f() 显示"xx 个铜板"。
     * 此 Hook 只修改客户端 UI 返回值，不会改变服务器真实铜板余额。
     */
    private fun hookCopperDisplay(
        lpparam: XC_LoadPackage.LoadPackageParam,
        config: UserConfig
    ) {
        try {
            XposedHelpers.findAndHookMethod(
                "g8.b",
                lpparam.classLoader,
                "f",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!config.enabled || config.copperCount < 0) return

                        val original = param.result
                        param.result = when (original) {
                            is Long -> config.copperCount.toLong()
                            is Short -> config.copperCount.toShort()
                            is Byte -> config.copperCount.toByte()
                            else -> config.copperCount
                        }
                        XposedBridge.log(
                            "$TAG: 个人主页铜板 $original -> ${config.copperCount} (g8.b.f)"
                        )
                    }
                }
            )
            XposedBridge.log("$TAG: 个人主页铜板 Hook成功：g8.b.f()")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 个人主页铜板 Hook失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    private fun hookProgress(lpparam: XC_LoadPackage.LoadPackageParam, config: UserConfig) {
        try {
            // Hook学习进度类 Progress
            val progressClass = XposedHelpers.findClass(
                "com.baicizhan.main.home.plan.module.exam.Progress",
                lpparam.classLoader
            )

            XposedBridge.log("$TAG: 成功找到 Progress 类")

            // Hook getTotalWordsCount() - 总单词数
            try {
                XposedHelpers.findAndHookMethod(
                    progressClass,
                    "getTotalWordsCount",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.totalWords > 0) {
                                val original = param.result
                                param.result = config.totalWords
                                XposedBridge.log("$TAG: Hook总单词数 $original -> ${config.totalWords}")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getTotalWordsCount Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getTotalWordsCount Hook失败 - ${e.message}")
            }

            // Hook getFinishedWordsCount() - 已完成单词数
            try {
                XposedHelpers.findAndHookMethod(
                    progressClass,
                    "getFinishedWordsCount",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.totalWords > 0) {
                                // 设置为总单词数的80%
                                val finishedWords = (config.totalWords * 0.8).toInt()
                                val original = param.result
                                param.result = finishedWords
                                XposedBridge.log("$TAG: Hook已完成单词数 $original -> $finishedWords")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getFinishedWordsCount Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getFinishedWordsCount Hook失败 - ${e.message}")
            }

            // Hook getRemainDaysCount() - 剩余天数
            try {
                XposedHelpers.findAndHookMethod(
                    progressClass,
                    "getRemainDaysCount",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.continueDays > 0) {
                                // 设置剩余天数（可根据需要调整）
                                val remainDays = maxOf(1, config.continueDays / 10)
                                val original = param.result
                                param.result = remainDays
                                XposedBridge.log("$TAG: Hook剩余天数 $original -> $remainDays")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getRemainDaysCount Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getRemainDaysCount Hook失败 - ${e.message}")
            }

        } catch (e: Exception) {
            XposedBridge.log("$TAG: Hook Progress失败 - ${e.message}")
            e.printStackTrace()
        }
    }

    private fun hookWinStreakStatus(lpparam: XC_LoadPackage.LoadPackageParam, config: UserConfig) {
        try {
            // Hook连续学习天数类
            val winStreakClass = XposedHelpers.findClass(
                "com.baicizhan.online.user_study_api.WinStreakStatus",
                lpparam.classLoader
            )

            XposedBridge.log("$TAG: 成功找到 WinStreakStatus 类")

            // Hook getWin_streak_days() - 连续学习天数
            try {
                XposedHelpers.findAndHookMethod(
                    winStreakClass,
                    "getWin_streak_days",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (config.continueDays > 0) {
                                val original = param.result
                                param.result = config.continueDays
                                XposedBridge.log("$TAG: Hook连续学习天数 $original -> ${config.continueDays}")
                            }
                        }
                    }
                )
                XposedBridge.log("$TAG: getWin_streak_days Hook成功")
            } catch (e: Exception) {
                XposedBridge.log("$TAG: getWin_streak_days Hook失败 - ${e.message}")
            }

        } catch (e: Exception) {
            XposedBridge.log("$TAG: Hook WinStreakStatus失败 - ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * 调试用：Hook TextView.setText 追踪学习数据显示
     *
     * 警告：此方法会全局 Hook TextView.setText，调用频率极高
     * 可能导致：页面卡顿、日志爆量、ANR、启动缓慢
     *
     * 仅在开发调试时使用，发布版本必须禁用
     */
    @Suppress("unused")
    private fun hookStudyTextView(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            // Hook setText(CharSequence)
            XposedHelpers.findAndHookMethod(
                android.widget.TextView::class.java,
                "setText",
                CharSequence::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        logTextViewSetText(param)
                    }
                }
            )

            // Hook setText(int) - 资源ID
            XposedHelpers.findAndHookMethod(
                android.widget.TextView::class.java,
                "setText",
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val textView = param.thisObject as? android.widget.TextView ?: return
                        val resId = param.args[0] as? Int ?: return

                        try {
                            val text = textView.context.getString(resId)
                            XposedBridge.log("$TAG: >>>setText(resId=$resId): [$text]")
                        } catch (e: Exception) {
                            // 忽略
                        }
                    }
                }
            )

            XposedBridge.log("$TAG: TextView.setText 调试Hook注册成功")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: TextView.setText Hook失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    private fun logTextViewSetText(param: XC_MethodHook.MethodHookParam) {
        try {
            val textView = param.thisObject as? android.widget.TextView ?: return
            val text = param.args[0]?.toString()?.trim() ?: return

            // 只记录包含数字的文本
            if (!text.any { it.isDigit() }) return

            // 特别关注小数字和关键词
            val hasSmallNumber = text.contains("10") ||
                                text.matches(Regex(".*\\b[1-9]\\b.*")) ||
                                text.matches(Regex(".*\\b1[0-9]\\b.*"))

            val containsKeyword =
                text.contains("词") ||
                text.contains("天") ||
                text.contains("学习") ||
                text.contains("坚持") ||
                text.contains("单词") ||
                text.contains("累计")

            if (!hasSmallNumber && !containsKeyword) return

            val resourceName = try {
                val id = textView.id
                if (id != android.view.View.NO_ID) {
                    textView.resources.getResourceName(id)
                } else {
                    "NO_ID"
                }
            } catch (e: Throwable) {
                "UNKNOWN_ID"
            }

            XposedBridge.log(
                "$TAG: >>>TextView.setText" +
                    "\n  文本: [$text]" +
                    "\n  ID: $resourceName"
            )

            val stackTrace = Throwable().stackTrace
            stackTrace
                .filterNot {
                    it.className.startsWith("android.") ||
                    it.className.startsWith("java.") ||
                    it.className.startsWith("de.robv.android.xposed.") ||
                    it.className.startsWith("com.chuzoux.baiciplus.")
                }
                .take(6)
                .forEach {
                    XposedBridge.log("$TAG:   >> ${it.className}.${it.methodName}:${it.lineNumber}")
                }

            XposedBridge.log("$TAG: <<<End")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: logTextViewSetText错误: ${e.message}")
        }
    }

    private fun hookSharedPreferences(lpparam: XC_LoadPackage.LoadPackageParam, config: UserConfig) {
        try {
            // Hook SharedPreferences.getInt - 可能用于读取单词数和天数
            XposedHelpers.findAndHookMethod(
                android.content.SharedPreferences::class.java,
                "getInt",
                String::class.java,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        val value = param.result as? Int ?: return

                        // 只关注可能是学习数据的key
                        val isRelevant = key.contains("word", ignoreCase = true) ||
                                        key.contains("day", ignoreCase = true) ||
                                        key.contains("study", ignoreCase = true) ||
                                        key.contains("learn", ignoreCase = true) ||
                                        key.contains("total", ignoreCase = true) ||
                                        key.contains("count", ignoreCase = true) ||
                                        key.contains("streak", ignoreCase = true)

                        if (!isRelevant) return

                        // 记录原始值
                        XposedBridge.log("$TAG: SharedPreferences.getInt('$key') = $value")

                        // 尝试替换
                        if (key.contains("total", ignoreCase = true) && key.contains("word", ignoreCase = true)) {
                            param.result = config.totalWords
                            XposedBridge.log("$TAG:   -> 替换为 ${config.totalWords}")
                        } else if (key.contains("day", ignoreCase = true) || key.contains("streak", ignoreCase = true)) {
                            param.result = config.continueDays
                            XposedBridge.log("$TAG:   -> 替换为 ${config.continueDays}")
                        }
                    }
                }
            )

            // Hook SharedPreferences.getLong - 某些数据可能用long存储
            XposedHelpers.findAndHookMethod(
                android.content.SharedPreferences::class.java,
                "getLong",
                String::class.java,
                Long::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        val value = param.result as? Long ?: return

                        val isRelevant = key.contains("word", ignoreCase = true) ||
                                        key.contains("day", ignoreCase = true) ||
                                        key.contains("study", ignoreCase = true) ||
                                        key.contains("learn", ignoreCase = true) ||
                                        key.contains("total", ignoreCase = true) ||
                                        key.contains("count", ignoreCase = true)

                        if (!isRelevant) return

                        XposedBridge.log("$TAG: SharedPreferences.getLong('$key') = $value")
                    }
                }
            )

            XposedBridge.log("$TAG: SharedPreferences Hook成功")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: SharedPreferences Hook失败 - ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * 百词斩 7.8.12 个人主页右上角有两个 ImageView：
     * - binding.x：扫一扫
     * - binding.y：设置
     * - binding.b：个人主页头像 RoundedImageView
     *
     * 这里只给 binding.y 添加长按监听，短按进入官方设置页的逻辑不受影响；
     * 如果配置了自定义头像，则直接替换 binding.b 的显示内容。
     */
    /**
     * Hook 个人主页右上角设置按钮，添加长按监听
     *
     * 必须在生命周期回调中操作 UI，不能在 handleLoadPackage 阶段直接访问
     */
    private fun hookMyTabSettingsLongPress(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val fragmentClass = XposedHelpers.findClass(
                "com.baicizhan.main.activity.mytab.MyTabFragment",
                lpparam.classLoader
            )

            XposedHelpers.findAndHookMethod(
                fragmentClass,
                "onCreateView",
                android.view.LayoutInflater::class.java,
                android.view.ViewGroup::class.java,
                android.os.Bundle::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val fragment = param.thisObject
                        val rootView = param.result as? android.view.View ?: return
                        activeMyTabFragment = java.lang.ref.WeakReference(fragment)

                        // 官方头像可能在 LiveData/网络图片回调中稍后再次写入，分阶段覆盖。
                        scheduleAvatarApply(fragment, rootView, 0L)
                        scheduleAvatarApply(fragment, rootView, 350L)
                        scheduleAvatarApply(fragment, rootView, 1200L)

                        // 等待 DataBinding 完成首次绑定，确保官方短按监听已经安装。
                        rootView.post {
                            try {
                                installLongPressListener(fragment)
                            } catch (e: Throwable) {
                                XposedBridge.log(
                                    "$TAG: 安装个人主页设置按钮长按入口失败 - ${e.message}"
                                )
                                XposedBridge.log(e)
                            }
                        }
                    }
                }
            )

            // 从其他页面返回个人主页时再次应用头像。
            XposedHelpers.findAndHookMethod(
                fragmentClass,
                "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val fragment = param.thisObject
                        activeMyTabFragment = java.lang.ref.WeakReference(fragment)
                        val rootView = try {
                            XposedHelpers.callMethod(fragment, "getView") as? android.view.View
                        } catch (_: Throwable) {
                            null
                        }
                        if (rootView != null) {
                            scheduleAvatarApply(fragment, rootView, 100L)
                            scheduleAvatarApply(fragment, rootView, 700L)
                        }
                    }
                }
            )

            XposedBridge.log("$TAG: MyTabFragment长按设置与头像Hook注册成功")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: MyTabFragment长按设置与头像Hook注册失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    /**
     * 安装长按监听器到设置按钮
     * 必须在主线程且 Activity 有效时调用
     */
    private fun installLongPressListener(fragment: Any) {
        val binding = XposedHelpers.getObjectField(fragment, "h")
        val settingsButton = XposedHelpers.getObjectField(binding, "y")
                as? android.view.View
            ?: run {
                XposedBridge.log("$TAG: 未找到个人主页设置按钮 binding.y")
                return
            }

        val activity = XposedHelpers.callMethod(fragment, "getActivity")
                as? android.app.Activity
            ?: run {
                XposedBridge.log("$TAG: 个人主页尚未附加到Activity")
                return
            }

        // 检查 Activity 是否有效
        if (activity.isFinishing || activity.isDestroyed) {
            XposedBridge.log("$TAG: Activity已销毁，跳过安装长按监听")
            return
        }

        settingsButton.isLongClickable = true
        settingsButton.setOnLongClickListener { view ->
            view.performHapticFeedback(
                android.view.HapticFeedbackConstants.LONG_PRESS
            )
            showConfigDialog(activity)
            true
        }

        val resourceName = try {
            if (settingsButton.id != android.view.View.NO_ID) {
                settingsButton.resources.getResourceName(settingsButton.id)
            } else {
                "NO_ID"
            }
        } catch (_: Throwable) {
            "UNKNOWN_ID"
        }

        XposedBridge.log(
            "$TAG: 个人主页设置按钮长按入口安装成功 - $resourceName"
        )
    }

    private fun scheduleAvatarApply(
        fragment: Any,
        rootView: android.view.View,
        delayMillis: Long
    ) {
        rootView.postDelayed(
            { applyCustomAvatarToFragment(fragment) },
            delayMillis
        )
    }

    private fun applyCustomAvatarToFragment(fragment: Any) {
        if (!runtimeConfig.enabled) return
        val avatarPath = runtimeConfig.avatarPath.orEmpty()
        if (avatarPath.isBlank()) return

        val avatarFile = java.io.File(avatarPath)
        if (!avatarFile.exists() || avatarFile.length() <= 0L) {
            XposedBridge.log("$TAG: 自定义头像文件不存在 - $avatarPath")
            return
        }

        try {
            val binding = XposedHelpers.getObjectField(fragment, "h")
            val avatarView = XposedHelpers.getObjectField(binding, "b")
                    as? android.widget.ImageView
                ?: return
            val activity = XposedHelpers.callMethod(fragment, "getActivity")
                    as? android.app.Activity
                ?: return

            Thread {
                val bitmap = loadAvatarBitmapFromPath(avatarPath, 640)
                if (bitmap == null) {
                    XposedBridge.log("$TAG: 解码自定义头像失败 - $avatarPath")
                    return@Thread
                }

                activity.runOnUiThread {
                    try {
                        if (!activity.isFinishing && !activity.isDestroyed &&
                            runtimeConfig.avatarPath.orEmpty() == avatarPath
                        ) {
                            avatarView.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                            avatarView.setImageBitmap(bitmap)
                        }
                    } catch (e: Throwable) {
                        XposedBridge.log("$TAG: 设置个人主页头像失败 - ${e.message}")
                    }
                }
            }.start()
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 应用自定义头像失败 - ${e.message}")
            XposedBridge.log(e)
        }
    }

    private fun showConfigDialog(activity: android.app.Activity) {
        try {
            // 严格检查 Activity 状态，避免 BadTokenException
            if (activity.isFinishing || activity.isDestroyed) {
                XposedBridge.log("$TAG: Activity已销毁，无法显示配置对话框")
                return
            }

            if (activeConfigDialog?.isShowing == true) return

            ensureAvatarResultHook(activity)
            pendingAvatarUri = null
            clearAvatarRequested = false

            // 使用启动时传给各个 Hook 的同一个可变配置对象。
            // 保存后，后续 getter 调用可以直接读取新值。
            val config = runtimeConfig
            val layout = createDialogLayout(activity, config)

            val dialog = android.app.AlertDialog.Builder(activity)
                .setCustomTitle(createDialogTitle(activity))
                .setView(layout)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create()

            dialog.setOnShowListener {
                fitDialogToScreen(activity, dialog)
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener {
                        if (saveDialogConfig(activity, config, layout)) {
                            dialog.dismiss()
                        }
                    }
            }

            dialog.setOnDismissListener {
                if (activeConfigDialog === dialog) {
                    activeConfigDialog = null
                }
                activeAvatarPreview = null
                activeAvatarStatus = null
                pendingAvatarUri = null
                clearAvatarRequested = false
            }

            activeConfigDialog = dialog

            // 在主线程显示对话框
            activity.runOnUiThread {
                try {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        dialog.show()
                        XposedBridge.log("$TAG: 显示个人主页长按配置对话框")
                    }
                } catch (e: Throwable) {
                    XposedBridge.log("$TAG: 显示对话框失败 - ${e.message}")
                    XposedBridge.log(e)
                }
            }
        } catch (e: Throwable) {
            activeConfigDialog = null
            activeAvatarPreview = null
            activeAvatarStatus = null
            pendingAvatarUri = null
            clearAvatarRequested = false
            XposedBridge.log("$TAG: 显示配置对话框失败 - ${e.message}")
            XposedBridge.log(e)

            try {
                android.widget.Toast.makeText(
                    activity,
                    "打开配置失败：${e.message}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } catch (_: Throwable) {
                // 忽略 Toast 失败
            }
        }
    }

    private fun createDialogTitle(activity: android.app.Activity): android.view.View {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        return android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(10), dp(10), dp(6))

            addView(android.widget.TextView(activity).apply {
                text = "BaiCiPLUS 配置"
                textSize = 20f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, android.widget.LinearLayout.LayoutParams(
                0,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ))

            addView(android.widget.TextView(activity).apply {
                text = "关于"
                textSize = 15f
                gravity = android.view.Gravity.CENTER
                setPadding(dp(14), dp(10), dp(14), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener { openAboutPage(activity) }
            }, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun openAboutPage(activity: android.app.Activity) {
        try {
            val density = activity.resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density + 0.5f).toInt()

            val moduleVersion = try {
                val packageInfo = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    activity.packageManager.getPackageInfo(
                        "com.chuzoux.baiciplus",
                        android.content.pm.PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    activity.packageManager.getPackageInfo("com.chuzoux.baiciplus", 0)
                }
                packageInfo.versionName ?: "未知"
            } catch (_: Throwable) {
                "未知"
            }

            val content = android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(dp(24), dp(8), dp(24), dp(8))
            }

            fun addInfoRow(label: String, value: String) {
                content.addView(android.widget.TextView(activity).apply {
                    text = "$label：$value"
                    textSize = 16f
                    setTextColor(android.graphics.Color.rgb(45, 45, 45))
                    setPadding(0, dp(8), 0, dp(8))
                })
            }

            fun addLinkRow(label: String, url: String) {
                content.addView(android.widget.TextView(activity).apply {
                    text = "$label：$url"
                    textSize = 16f
                    setTextColor(android.graphics.Color.rgb(25, 118, 210))
                    paint.isUnderlineText = true
                    setPadding(0, dp(8), 0, dp(8))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        try {
                            activity.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(url)
                                )
                            )
                        } catch (e: Throwable) {
                            XposedBridge.log("$TAG: 打开链接失败 - ${e.message}")
                            android.widget.Toast.makeText(
                                activity,
                                "无法打开链接",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                })
            }

            addInfoRow("作者", "chuzouX")
            addLinkRow("作者主页", "  https://space.chuzoux.top/")
            addLinkRow("作者博客", "  https://chuzoux.top/")
            addInfoRow("软件当前版本", moduleVersion.takeIf { it != "未知" } ?: "2.0")

            val dialog = android.app.AlertDialog.Builder(activity)
                .setTitle("关于 BaiCiPLUS")
                .setView(content)
                .setPositiveButton("确定", null)
                .show()
            fitDialogToScreen(activity, dialog)

            XposedBridge.log("$TAG: 已显示关于弹窗")
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 显示关于弹窗失败 - ${e.message}")
            XposedBridge.log(e)
            android.widget.Toast.makeText(
                activity,
                "打开关于弹窗失败：${e.message}",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun createDialogLayout(
        activity: android.app.Activity,
        config: UserConfig
    ): android.view.View {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        val layout = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(16))
        }

        val scrollView = android.widget.ScrollView(activity).apply {
            isFillViewport = true
            addView(
                layout,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // 用户头像配置保持在弹窗最上方。
        layout.addView(android.widget.TextView(activity).apply {
            text = "用户头像"
            textSize = 16f
            setPadding(0, 0, 0, dp(8))
        })

        val avatarPreview = android.widget.ImageView(activity).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(92), dp(92)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            }
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            setPadding(dp(2), dp(2), dp(2), dp(2))
            setBackgroundColor(0xFFE8E8E8.toInt())
            tag = "avatar_preview"
        }
        activeAvatarPreview = avatarPreview
        layout.addView(avatarPreview)

        showCurrentAvatarInPreview(activity, avatarPreview, config)

        val avatarButtonRow = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        avatarButtonRow.addView(android.widget.Button(activity).apply {
            text = "选择头像"
            setOnClickListener {
                activeAvatarPreview = avatarPreview
                launchAvatarPicker(activity)
            }
        })
        avatarButtonRow.addView(android.widget.Button(activity).apply {
            text = "恢复默认"
            setOnClickListener {
                pendingAvatarUri = null
                clearAvatarRequested = true
                avatarPreview.setImageResource(android.R.drawable.sym_def_app_icon)
                activeAvatarStatus?.text = "保存后恢复百词斩原头像"
            }
        })
        layout.addView(avatarButtonRow)

        val avatarStatus = android.widget.TextView(activity).apply {
            text = if (config.avatarPath.orEmpty().isNotBlank()) {
                "当前：已启用自定义头像"
            } else {
                "当前：使用百词斩原头像"
            }
            textSize = 12f
            alpha = 0.65f
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
            tag = "avatar_status"
        }
        activeAvatarStatus = avatarStatus
        layout.addView(avatarStatus)

        val switchLayout = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        switchLayout.addView(android.widget.TextView(activity).apply {
            text = "启用模块"
            textSize = 16f
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        })
        switchLayout.addView(android.widget.Switch(activity).apply {
            isChecked = config.enabled
            tag = "enabled"
        })
        layout.addView(switchLayout)

        fun addEditField(
            label: String,
            value: String,
            fieldTag: String,
            inputType: Int = android.text.InputType.TYPE_CLASS_TEXT
        ) {
            layout.addView(android.widget.TextView(activity).apply {
                text = label
                textSize = 14f
                setPadding(0, dp(14), 0, dp(4))
            })

            layout.addView(android.widget.EditText(activity).apply {
                setText(value)
                this.inputType = inputType
                this.tag = fieldTag
                setSelectAllOnFocus(false)
            })
        }

        addEditField("用户名称", config.customName, "name")
        addEditField("BczID(默认10位数)", config.bczId, "id")

        layout.addView(android.widget.TextView(activity).apply {
            text = "年级"
            textSize = 14f
            setPadding(0, dp(14), 0, dp(4))
        })
        layout.addView(android.widget.Spinner(activity).apply {
            adapter = android.widget.ArrayAdapter(
                activity,
                android.R.layout.simple_spinner_item,
                GradeOptions.labels
            ).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(GradeOptions.indexOfGrade(config.grade))
            tag = "grade"
        })

        addEditField(
            "累计学习单词数",
            config.totalWords.toString(),
            "words",
            android.text.InputType.TYPE_CLASS_NUMBER
        )
        addEditField(
            "坚持天数",
            config.continueDays.toString(),
            "days",
            android.text.InputType.TYPE_CLASS_NUMBER
        )

        addEditField(
            "铜板",
            config.copperCount.toString(),
            "copper",
            android.text.InputType.TYPE_CLASS_NUMBER
        )
        layout.addView(android.widget.TextView(activity).apply {
            text = "仅修改客户端显示，不改变真实铜板余额或兑换结果。"
            textSize = 12f
            alpha = 0.65f
            setPadding(0, dp(4), 0, dp(8))
        })

        layout.addView(android.widget.Button(activity).apply {
            text = "修改我的日历"
            setOnClickListener { CalendarEditor(activity).show() }
        })
        val disableUpdateLayout = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        disableUpdateLayout.addView(android.widget.TextView(activity).apply {
            text = "禁用更新"
            textSize = 16f
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        })
        disableUpdateLayout.addView(android.widget.Switch(activity).apply {
            isChecked = config.disableUpdates
            tag = "disable_updates"
        })
        layout.addView(disableUpdateLayout)
        layout.addView(android.widget.TextView(activity).apply {
            text = "开启后阻止百词斩的新版本提示和更新包下载。"
            textSize = 12f
            alpha = 0.65f
            setPadding(0, dp(2), 0, dp(2))
        })

        layout.addView(android.widget.TextView(activity).apply {
            text = "保存后会立即尝试刷新头像；其他资料重新进入个人主页即可刷新。"
            textSize = 12f
            alpha = 0.65f
            setPadding(0, dp(14), 0, 0)
        })

        return scrollView
    }

    private fun showCurrentAvatarInPreview(
        activity: android.app.Activity,
        preview: android.widget.ImageView,
        config: UserConfig
    ) {
        val avatarPath = config.avatarPath.orEmpty()
        if (avatarPath.isNotBlank() && java.io.File(avatarPath).exists()) {
            Thread {
                val bitmap = loadAvatarBitmapFromPath(avatarPath, 512)
                activity.runOnUiThread {
                    if (bitmap != null && activeAvatarPreview === preview) {
                        preview.setImageBitmap(bitmap)
                    } else if (bitmap == null) {
                        showOriginalAvatarInPreview(preview)
                    }
                }
            }.start()
        } else {
            showOriginalAvatarInPreview(preview)
        }
    }

    private fun showOriginalAvatarInPreview(preview: android.widget.ImageView) {
        val originalDrawable = try {
            val fragment = activeMyTabFragment?.get()
            val binding = fragment?.let { XposedHelpers.getObjectField(it, "h") }
            val avatarView = binding?.let { XposedHelpers.getObjectField(it, "b") }
                    as? android.widget.ImageView
            avatarView?.drawable?.constantState?.newDrawable()?.mutate()
        } catch (_: Throwable) {
            null
        }

        if (originalDrawable != null) {
            preview.setImageDrawable(originalDrawable)
        } else {
            preview.setImageResource(android.R.drawable.sym_def_app_icon)
        }
    }

    private fun launchAvatarPicker(activity: android.app.Activity) {
        try {
            ensureAvatarResultHook(activity)
            val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            activity.startActivityForResult(intent, AVATAR_REQUEST_CODE)
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 打开头像选择器失败 - ${e.message}")
            XposedBridge.log(e)
            showConfigError(activity, "无法打开图片选择器：${e.message}")
        }
    }

    private fun ensureAvatarResultHook(activity: android.app.Activity) {
        val classes = linkedSetOf<Class<*>>()
        classes.add(android.app.Activity::class.java)
        classes.add(activity.javaClass)

        for (clazz in classes) {
            val shouldHook = synchronized(hookedActivityResultClasses) {
                hookedActivityResultClasses.add(clazz.name)
            }
            if (!shouldHook) continue

            try {
                val hooks = XposedBridge.hookAllMethods(
                    clazz,
                    "onActivityResult",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val resultActivity = param.thisObject as? android.app.Activity ?: return
                            handleAvatarPickerResult(resultActivity, param.args)
                        }
                    }
                )
                XposedBridge.log(
                    "$TAG: 头像选择结果Hook已安装 - ${clazz.name}, methods=${hooks.size}"
                )
            } catch (e: Throwable) {
                synchronized(hookedActivityResultClasses) {
                    hookedActivityResultClasses.remove(clazz.name)
                }
                XposedBridge.log("$TAG: 安装头像选择结果Hook失败 - ${clazz.name}: ${e.message}")
            }
        }
    }

    private fun handleAvatarPickerResult(
        activity: android.app.Activity,
        args: Array<out Any?>
    ) {
        val requestCode = args.getOrNull(0) as? Int ?: return
        val resultCode = args.getOrNull(1) as? Int ?: return
        val data = args.getOrNull(2) as? android.content.Intent

        if (requestCode != AVATAR_REQUEST_CODE || resultCode != android.app.Activity.RESULT_OK) {
            return
        }

        val uri = data?.data ?: return
        val uriText = uri.toString()
        val now = android.os.SystemClock.elapsedRealtime()
        synchronized(avatarResultLock) {
            if (lastHandledAvatarUri == uriText && now - lastHandledAvatarAt < 1500L) {
                return
            }
            lastHandledAvatarUri = uriText
            lastHandledAvatarAt = now
        }

        try {
            val takeFlags = data.flags and
                (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            activity.contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (_: Throwable) {
            // 某些相册不支持持久化授权；本次会在保存时立即复制到百词斩私有目录。
        }

        pendingAvatarUri = uri
        clearAvatarRequested = false
        val preview = activeAvatarPreview ?: return

        Thread {
            val bitmap = loadAvatarBitmapFromUri(activity, uri, 512)
            activity.runOnUiThread {
                if (bitmap != null && activeAvatarPreview === preview) {
                    preview.setImageBitmap(bitmap)
                    activeAvatarStatus?.text = "已选择新头像，点击保存后生效"
                } else if (bitmap == null) {
                    showConfigError(activity, "所选图片无法读取，请更换图片")
                }
            }
        }.start()
    }

    private fun saveDialogConfig(
        activity: android.app.Activity,
        config: UserConfig,
        rootView: android.view.View
    ): Boolean {
        return try {
            val enabled = (findViewByTag(rootView, "enabled") as? android.widget.Switch)
                ?.isChecked ?: true
            val disableUpdates = (findViewByTag(rootView, "disable_updates") as? android.widget.Switch)
                ?.isChecked ?: false
            val customName = (findViewByTag(rootView, "name") as? android.widget.EditText)
                ?.text?.toString()?.trim().orEmpty()
            val bczId = (findViewByTag(rootView, "id") as? android.widget.EditText)
                ?.text?.toString()?.trim().orEmpty()
            val copperCountLong = (findViewByTag(rootView, "copper") as? android.widget.EditText)
                ?.text?.toString()?.toLongOrNull()
            val copperCount = copperCountLong
                ?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
                ?.toInt()
            val gradeSpinner = findViewByTag(rootView, "grade") as? android.widget.Spinner
            val grade = gradeSpinner?.let {
                GradeOptions.gradeAt(it.selectedItemPosition)
            }
            val totalWords = (findViewByTag(rootView, "words") as? android.widget.EditText)
                ?.text?.toString()?.toIntOrNull()
            val continueDays = (findViewByTag(rootView, "days") as? android.widget.EditText)
                ?.text?.toString()?.toIntOrNull()

            when {
                enabled && customName.isBlank() -> {
                    showConfigError(activity, "用户名称不能为空")
                    false
                }
                copperCount == null -> {
                    showConfigError(activity, "铜板数量必须是0到${Int.MAX_VALUE}之间的整数")
                    false
                }
                grade == null || !GradeOptions.isValid(grade) -> {
                    showConfigError(activity, "请选择有效年级")
                    false
                }
                totalWords == null || totalWords < 0 -> {
                    showConfigError(activity, "累计学习单词数必须是非负整数")
                    false
                }
                continueDays == null || continueDays < 0 -> {
                    showConfigError(activity, "坚持天数必须是非负整数")
                    false
                }
                else -> {
                    if (clearAvatarRequested) {
                        deleteCustomAvatar(config.avatarPath)
                        config.avatarPath = null
                        clearAvatarBitmapCache()
                    } else {
                        val selectedUri = pendingAvatarUri
                        if (selectedUri != null) {
                            val savedPath = saveAvatarToPrivateFile(activity, selectedUri)
                                ?: throw IllegalStateException("头像图片保存失败")
                            config.avatarPath = savedPath
                            clearAvatarBitmapCache()
                        }
                    }

                    config.enabled = enabled
                    config.customName = customName
                    config.bczId = bczId
                    config.grade = grade
                    config.copperCount = copperCount
                    config.disableUpdates = disableUpdates
                    config.totalWords = totalWords
                    config.continueDays = continueDays

                    ConfigManager.saveConfig(activity, config)
                    runtimeConfig = config

                    if (config.avatarPath.orEmpty().isNotBlank()) {
                        activeMyTabFragment?.get()?.let { applyCustomAvatarToFragment(it) }
                    }

                    android.widget.Toast.makeText(
                        activity,
                        "配置已保存：${GradeOptions.labelOf(config.grade)}，重新进入个人主页可完整刷新",
                        android.widget.Toast.LENGTH_LONG
                    ).show()

                    XposedBridge.log(
                        "$TAG: 配置已保存 - enabled=${config.enabled}, " +
                            "name=${config.customName}, id=${config.bczId}, " +
                            "grade=${config.grade}, copper=${config.copperCount}, " +
                            "disableUpdates=${config.disableUpdates}, " +
                            "words=${config.totalWords}, " +
                            "days=${config.continueDays}, avatar=${config.avatarPath.orEmpty()}"
                    )
                    true
                }
            }
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 保存配置失败 - ${e.message}")
            XposedBridge.log(e)
            showConfigError(activity, "保存失败：${e.message}")
            false
        }
    }

    private fun saveAvatarToPrivateFile(
        activity: android.app.Activity,
        uri: android.net.Uri
    ): String? {
        val outputFile = java.io.File(activity.filesDir, AVATAR_FILE_NAME)
        val tempFile = java.io.File(activity.filesDir, "$AVATAR_FILE_NAME.tmp")

        return try {
            activity.contentResolver.openInputStream(uri)?.use { input ->
                java.io.FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_AVATAR_FILE_SIZE) {
                            throw IllegalArgumentException("头像文件不能超过20MB")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: return null

            if (tempFile.length() <= 0L) {
                tempFile.delete()
                return null
            }

            // 先验证图片能否解码，避免保存非图片或损坏文件。
            if (decodeAvatarBitmapFromFile(tempFile, 128) == null) {
                tempFile.delete()
                return null
            }

            if (outputFile.exists() && !outputFile.delete()) {
                throw java.io.IOException("无法覆盖旧头像文件")
            }
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }

            outputFile.setReadable(true, true)
            outputFile.absolutePath
        } catch (e: Throwable) {
            tempFile.delete()
            XposedBridge.log("$TAG: 保存头像文件失败 - ${e.message}")
            XposedBridge.log(e)
            null
        }
    }

    private fun deleteCustomAvatar(path: String?) {
        try {
            val configuredFile = path.orEmpty().takeIf { it.isNotBlank() }?.let { java.io.File(it) }
            if (configuredFile != null && configuredFile.exists()) {
                configuredFile.delete()
            }
            val defaultFile = java.io.File(
                "/data/data/$TARGET_PACKAGE/files",
                AVATAR_FILE_NAME
            )
            if (defaultFile.exists()) defaultFile.delete()
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 删除自定义头像失败 - ${e.message}")
        }
    }

    /**
     * 从 URI 加载头像并降采样
     * 防止大图导致 OOM
     */
    private fun loadAvatarBitmapFromUri(
        context: android.content.Context,
        uri: android.net.Uri,
        targetSize: Int
    ): android.graphics.Bitmap? {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val width = info.size.width.coerceAtLeast(1)
                    val height = info.size.height.coerceAtLeast(1)
                    val maxSide = maxOf(width, height)
                    if (maxSide > targetSize) {
                        val scale = targetSize.toDouble() / maxSide.toDouble()
                        decoder.setTargetSize(
                            (width * scale).toInt().coerceAtLeast(1),
                            (height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE)
                }
            } else {
                decodeBitmapWithStreams(
                    { context.contentResolver.openInputStream(uri) },
                    targetSize
                )
            }
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 解码所选头像失败 - ${e.message}")
            XposedBridge.log(e)
            null
        }
    }

    /**
     * 从文件路径加载头像，带缓存机制
     */
    private fun loadAvatarBitmapFromPath(
        path: String,
        targetSize: Int
    ): android.graphics.Bitmap? {
        val file = java.io.File(path)
        if (!file.exists()) return null

        val modified = file.lastModified()
        synchronized(avatarBitmapCacheLock) {
            if (cachedAvatarPath == path && cachedAvatarModified == modified) {
                cachedAvatarBitmap?.let { return it }
            }
        }

        val bitmap = decodeAvatarBitmapFromFile(file, targetSize) ?: return null
        synchronized(avatarBitmapCacheLock) {
            cachedAvatarPath = path
            cachedAvatarModified = modified
            cachedAvatarBitmap = bitmap
        }
        return bitmap
    }

    /**
     * 从文件解码头像
     */
    private fun decodeAvatarBitmapFromFile(
        file: java.io.File,
        targetSize: Int
    ): android.graphics.Bitmap? {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val source = android.graphics.ImageDecoder.createSource(file)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val width = info.size.width.coerceAtLeast(1)
                    val height = info.size.height.coerceAtLeast(1)
                    val maxSide = maxOf(width, height)
                    if (maxSide > targetSize) {
                        val scale = targetSize.toDouble() / maxSide.toDouble()
                        decoder.setTargetSize(
                            (width * scale).toInt().coerceAtLeast(1),
                            (height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE)
                }
            } else {
                decodeBitmapWithStreams(
                    { java.io.FileInputStream(file) },
                    targetSize
                )
            }
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 解码头像文件失败 - ${e.message}")
            XposedBridge.log(e)
            null
        }
    }

    /**
     * 使用传统 BitmapFactory 方式解码（兼容 API < 28）
     * 通过 inSampleSize 控制内存占用
     */
    private fun decodeBitmapWithStreams(
        streamProvider: () -> java.io.InputStream?,
        targetSize: Int
    ): android.graphics.Bitmap? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            streamProvider()?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sampleSize > targetSize * 2) {
                sampleSize *= 2
            }

            val options = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
            streamProvider()?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, options)
            }
        } catch (e: Throwable) {
            XposedBridge.log("$TAG: 使用流解码头像失败 - ${e.message}")
            XposedBridge.log(e)
            null
        }
    }

    private fun clearAvatarBitmapCache() {
        synchronized(avatarBitmapCacheLock) {
            cachedAvatarPath = null
            cachedAvatarModified = -1L
            cachedAvatarBitmap = null
        }
    }

    private fun showConfigError(activity: android.app.Activity, message: String) {
        android.widget.Toast.makeText(
            activity,
            message,
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    private fun findViewByTag(view: android.view.View?, tag: String): android.view.View? {
        if (view == null) return null
        if (view.tag == tag) return view

        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findViewByTag(view.getChildAt(i), tag)
                if (found != null) return found
            }
        }

        return null
    }
}
