package top.chuzoux.baiciplus

import android.content.Context
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.Calendar
import java.util.WeakHashMap

// BaiCiZhan 7.8.12. Keep edits confined to DakaCalendarActivity's binding adapters.
internal object CalendarDisplay {
    private fun Any.field(name: String) = XposedHelpers.getObjectField(this, name)
    private fun Any.value(name: String) = XposedHelpers.callMethod(field(name), "get")

    private fun selected(model: Any, context: Context): DayEdit? {
        val date = model.value("f") as? Calendar ?: return null
        return CalendarConfigManager(context)[date.dayKey()]
    }

    private val original = WeakHashMap<Any, Boolean>()

    fun install(loader: ClassLoader, enabled: () -> Boolean) {
        val adapter = loader.loadClass("g7.a")
        val model = loader.loadClass("g7.l")
        val detail = loader.loadClass("hl.m")
        val month = loader.loadClass("g7.b")
        val view = loader.loadClass("com.baicizhan.main.customview.calendar.CalendarView")
        val dailySubscriber = loader.loadClass("g7.g\$a")
        val dailyInfo = loader.loadClass("com.baicizhan.online.user_study_api.CalendarDailyInfo")
        val dailyWord = loader.loadClass("com.baicizhan.online.user_study_api.CalendarDailyWord")
        val recordAdapter = loader.loadClass("com.baicizhan.main.activity.calendar.a")
        val methods = listOf(
            adapter.getDeclaredMethod("b", view, month),
            model.getDeclaredMethod("q", Calendar::class.java),
            model.getDeclaredMethod("t", Int::class.javaPrimitiveType, String::class.java),
            detail.getDeclaredMethod("executeBindings"),
            dailySubscriber.getDeclaredMethod("r", dailyInfo),
            dailySubscriber.getDeclaredMethod("onError", Throwable::class.java),
            recordAdapter.getDeclaredMethod("l", dailyWord, View::class.java)
        )
        val hooks = mutableListOf<XC_MethodHook.Unhook>()
        try {
            methods.forEach { method ->
                hooks += XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!enabled()) return
                        when {
                            method.declaringClass == adapter && method.name == "b" -> guarded {
                                val data = param.args[1] ?: return@guarded
                                val context = (param.args[0] as View).context
                                param.args[1] = copyMonth(context, data)
                            }
                            method.declaringClass == dailySubscriber && method.name == "r" -> guarded {
                                val originalInfo = param.args[0] ?: return@guarded
                                val injected = buildDailyInfo(param.thisObject, originalInfo, dailyWord)
                                if (injected != null) param.args[0] = injected
                            }
                            method.declaringClass == dailySubscriber && method.name == "onError" -> guarded {
                                val injected = buildDailyInfo(param.thisObject, null, dailyWord, dailyInfo)
                                if (injected != null) {
                                    XposedHelpers.callMethod(param.thisObject, "r", injected)
                                    param.result = null
                                }
                            }
                            method.declaringClass == recordAdapter && method.name == "l" -> guarded {
                                val word = param.args[0] ?: return@guarded
                                val topicId = XposedHelpers.getIntField(word, "topic_id")
                                if (topicId <= 0) param.result = null
                            }
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!enabled() || param.hasThrowable()) return
                        guarded {
                            when {
                                method.declaringClass == model && (method.name == "q" || method.name == "t") ->
                                    status(param.thisObject, method.name == "t")
                                method.declaringClass == detail && method.name == "executeBindings" ->
                                    summary(param.thisObject)
                            }
                        }
                    }
                })
            }
        } catch (error: Throwable) {
            hooks.forEach { it.unhook() }
            throw error
        }
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            XposedBridge.log("BaiCiPLUS: 日历显示适配失败 $error")
        }
    }

    private fun copyMonth(context: Context, data: Any): Any {
        val current = data.field("c") as? Calendar ?: return data
        val store = CalendarConfigManager(context)
        val date = current.clone() as Calendar
        val changes = mutableMapOf<String, Pair<Calendar, Boolean>>()
        for (day in 1..date.getActualMaximum(Calendar.DAY_OF_MONTH)) {
            date.set(Calendar.DAY_OF_MONTH, day)
            val key = date.dayKey()
            val done = store[key]?.done ?: continue
            changes[key] = (date.clone() as Calendar) to done
        }
        if (changes.isEmpty()) return data
        val copy = XposedHelpers.newInstance(data.javaClass)
        XposedHelpers.setObjectField(copy, "c", current)
        for (name in listOf("a", "b")) {
            val days = (data.field(name) as List<*>).map { it as Calendar }
                .filterNot { it.dayKey() in changes }.toMutableList()
            changes.values.forEach { (day, done) -> if (done == (name == "a")) days.add(day) }
            days.sort()
            XposedHelpers.setObjectField(copy, name, days)
        }
        return copy
    }

    private fun buildDailyInfo(
        subscriber: Any,
        originalInfo: Any?,
        wordClass: Class<*>,
        infoClass: Class<*>? = null
    ): Any? {
        val vm = subscriber.field("a") ?: return null
        val existingWords = vm.field("c") as? List<*>
        if (existingWords != null && existingWords.isNotEmpty()) return null
        val head = vm.field("a") ?: return null
        val date = head.value("f") as? Calendar ?: return null
        val context = XposedHelpers.callMethod(vm, "getApplication") as? Context ?: return null
        val dateKey = date.dayKey()
        val count = CalendarConfigManager(context)[dateKey]?.learned ?: return null
        if (count <= 0) return null

        val sampled = Cet4Words.sample(dateKey, count)
        if (sampled.isEmpty()) return null

        val wordList = ArrayList<Any>(sampled.size)
        for ((word, mean) in sampled) {
            val item = XposedHelpers.newInstance(wordClass)
            XposedHelpers.setObjectField(item, "word", word)
            XposedHelpers.setObjectField(item, "mean", mean)
            XposedHelpers.setObjectField(item, "accent", "")
            XposedHelpers.setObjectField(item, "audio_uri", "")
            XposedHelpers.setIntField(item, "topic_id", 0)
            XposedHelpers.setIntField(item, "word_level_id", 0)
            wordList.add(item)
        }

        val info = if (originalInfo != null) {
            XposedHelpers.newInstance(originalInfo.javaClass, originalInfo)
        } else {
            val cls = infoClass ?: return null
            XposedHelpers.newInstance(cls)
        }
        XposedHelpers.setIntField(info, "state", 1)
        XposedHelpers.setObjectField(info, "hint", null)
        XposedHelpers.setObjectField(info, "words", wordList)
        XposedHelpers.setIntField(info, "daily_word_count", wordList.size)
        return info
    }

    // q selects a date, t receives native completion state. Never call the resign service.
    private fun status(model: Any, response: Boolean) {
        val context = XposedHelpers.callMethod(model, "getApplication") as Context
        val native = model.value("g") as Boolean
        if (response) original.remove(model)
        val done = selected(model, context)?.done
        val result = if (done == null) original.remove(model) ?: return else {
            if (model !in original) original[model] = native
            done
        }
        if (result != native) XposedHelpers.callMethod(model.field("g"), "set", result)
    }

    private val emptyLabels = WeakHashMap<TextView, String>()
    private val titles = WeakHashMap<TextView, String>()

    private fun summary(binding: Any) {
        val page = binding.field("j") ?: return
        val model = page.field("a") ?: return
        val date = binding.field("d") as TextView
        val message = binding.field("i") as TextView
        val stats = selected(model, date.context)?.summary().orEmpty()
        val base = model.value("d") as? String ?: return
        val previous = emptyLabels.remove(message)
        if (previous != null && message.text.toString() == previous) message.text = "无学习记录"
        val old = titles.remove(date)
        if (old != null && date.text.toString() == old) date.text = base
        if (stats.isEmpty()) return
        if (message.visibility == View.VISIBLE && message.text.toString() == "无学习记录") {
            emptyLabels[message] = stats
            message.text = stats
        } else {
            val title = "$base  $stats"
            titles[date] = title
            date.text = SpannableString(title).apply {
                setSpan(RelativeSizeSpan(0.65f), base.length, length, 0)
            }
        }
    }
}
