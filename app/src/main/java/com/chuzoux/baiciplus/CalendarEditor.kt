package com.chuzoux.baiciplus

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.Calendar

internal fun fitDialogToScreen(
    activity: Activity,
    dialog: AlertDialog,
    widthFraction: Float = 0.94f
) {
    val decorWidth = activity.window?.decorView?.width ?: 0
    val metricsWidth = activity.resources.displayMetrics.widthPixels
    val screenWidth = when {
        decorWidth > 0 && metricsWidth > 0 -> minOf(decorWidth, metricsWidth)
        decorWidth > 0 -> decorWidth
        metricsWidth > 0 -> metricsWidth
        else -> return
    }
    val density = activity.resources.displayMetrics.density.coerceAtLeast(1f)
    val maxWidth = (520 * density).toInt()
    val targetWidth = minOf((screenWidth * widthFraction).toInt(), maxWidth).coerceAtLeast(1)
    dialog.window?.apply {
        setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.CENTER)
    }
}

internal class CalendarEditor(private val host: Activity) {
    private val store = CalendarConfigManager(host)
    private val month = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
    private val selected = linkedSetOf(Calendar.getInstance().dayKey())
    private var anchor: Calendar? = null
    private val body = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val grid = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val title = TextView(host).apply { gravity = Gravity.CENTER }
    private val count = TextView(host)
    private val mode = RadioGroup(host).apply { orientation = RadioGroup.HORIZONTAL }
    private fun dp(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private fun row() = LinearLayout(host).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    private fun LinearLayout.cell(child: View, height: Int = -2) =
        addView(child, LinearLayout.LayoutParams(0, height, 1f))

    private fun button(label: String, click: () -> Unit) = Button(host).apply {
        text = label
        minWidth = 0
        minimumWidth = 0
        setOnClickListener { click() }
    }

    private fun check(label: String) = CheckBox(host).apply { text = label }
    private fun number(unit: String) = EditText(host).apply {
        hint = unit
        inputType = InputType.TYPE_CLASS_NUMBER
        isSingleLine = true
        minWidth = 0
        minimumWidth = 0
    }
    private val status = check("学习计划")
    private val done = Switch(host).apply {
        text = "未完成"
        setOnCheckedChangeListener { _, on -> text = if (on) "已完成" else "未完成" }
    }
    private val learn = check("新学")
    private val review = check("复习")
    private val time = check("时长")
    private val learned = number("词")
    private val reviewed = number("词")
    private val hours = number("小时")
    private val minutes = number("分钟")

    private fun field(toggle: CheckBox, vararg inputs: View) {
        body.addView(row().apply {
            addView(toggle, LinearLayout.LayoutParams(dp(108), ViewGroup.LayoutParams.WRAP_CONTENT))
            inputs.forEach { cell(it) }
        })
        inputs.forEach { it.isEnabled = false }
        toggle.setOnCheckedChangeListener { _, on -> inputs.forEach { it.isEnabled = on } }
    }

    fun show() {
        body.setPadding(dp(12), dp(4), dp(12), dp(8))
        mode.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        listOf("单日", "多选", "范围").forEachIndexed { index, label ->
            mode.addView(
                RadioButton(host).apply { id = index + 1; text = label },
                RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        mode.check(1)
        mode.setOnCheckedChangeListener { _, _ ->
            anchor = null
            selected.clear()
            fill(null)
            render()
        }
        body.addView(mode)
        body.addView(row().apply {
            addView(button("‹") { month.add(Calendar.MONTH, -1); render() }.apply {
                setPadding(0, 0, 0, 0)
            }, dp(44), ViewGroup.LayoutParams.WRAP_CONTENT)
            cell(title)
            addView(button("›") {
                if (month.dayKey().take(7) < Calendar.getInstance().dayKey().take(7)) {
                    month.add(Calendar.MONTH, 1)
                    render()
                }
            }.apply {
                setPadding(0, 0, 0, 0)
            }, dp(44), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        grid.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        body.addView(grid)
        body.addView(TextView(host).apply {
            text = "绿 已完成 · 橙 未完成 · 蓝 仅明细 · 灰 未修改\n蓝框为选中日期，范围模式依次点击起止日"
            textSize = 12f
        })
        body.addView(count)
        field(status, done)
        field(learn, learned)
        field(review, reviewed)
        field(time, hours, minutes)
        body.addView(TextView(host).apply {
            text = "只覆盖勾选项。仅本机显示，重新进入学习日历生效。"
        })
        body.addView(row().apply {
            cell(button("恢复选中") { confirm(null) })
            cell(button("全部恢复") { confirm(null, true) })
        })
        fill(store[selected.first()])
        render()
        val scroll = ScrollView(host).apply {
            isFillViewport = true
            addView(
                body,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = AlertDialog.Builder(host).setTitle("修改我的日历")
            .setView(scroll)
            .setNegativeButton("关闭", null).setPositiveButton("保存", null).show()
        fitDialogToScreen(host, dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save() }
    }

    private fun fill(edit: DayEdit?) {
        status.isChecked = edit?.done != null
        done.isChecked = edit?.done == true
        learn.isChecked = edit?.learned != null
        review.isChecked = edit?.reviewed != null
        time.isChecked = edit?.minutes != null
        learned.setText(edit?.learned?.toString().orEmpty())
        reviewed.setText(edit?.reviewed?.toString().orEmpty())
        hours.setText(edit?.minutes?.div(60)?.toString().orEmpty())
        minutes.setText(edit?.minutes?.rem(60)?.toString().orEmpty())
    }

    private fun choose(date: Calendar) {
        val key = date.dayKey()
        when (mode.checkedRadioButtonId) {
            1 -> { selected.clear(); selected.add(key); fill(store[key]) }
            2 -> if (!selected.add(key)) selected.remove(key)
            3 -> {
                val first = anchor
                selected.clear()
                if (first == null) {
                    anchor = date
                    selected.add(key)
                } else {
                    selected.addAll(inclusiveDays(first, date))
                    anchor = null
                }
            }
        }
        render()
    }

    private fun render() {
        val today = Calendar.getInstance().dayKey()
        title.text = month.dayKey().take(7)
        count.text = if (selected.size == 1) "已选 ${selected.first()}" else "已选 ${selected.size} 天"
        grid.removeAllViews()
        grid.addView(row().apply {
            for (day in "日一二三四五六") cell(TextView(host).apply {
                text = day.toString()
                gravity = Gravity.CENTER
            })
        })
        val offset = month.get(Calendar.DAY_OF_WEEK) - 1
        val days = month.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (week in 0 until (offset + days + 6) / 7) {
            grid.addView(row().apply {
                for (column in 0..6) {
                    val day = week * 7 + column - offset + 1
                    val label = TextView(host)
                    cell(label, dp(38))
                    if (day !in 1..days) continue
                    val date = (month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }
                    val key = date.dayKey()
                    val edit = store[key]
                    label.text = day.toString()
                    label.gravity = Gravity.CENTER
                    label.setTextColor(Color.parseColor(when {
                        key > today -> "#BBBBBB"
                        edit == null -> "#808080"
                        edit.done == true -> "#15945A"
                        edit.done == false -> "#D06312"
                        else -> "#2874CF"
                    }))
                    if (key in selected) label.background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(2), Color.rgb(40, 116, 207))
                    }
                    if (key <= today) label.setOnClickListener { choose(date) }
                }
            })
        }
    }

    private fun toast(message: String) = Toast.makeText(host, message, Toast.LENGTH_SHORT).show()

    private fun save() {
        fun EditText.value() = text.toString().toIntOrNull()?.takeIf { it >= 0 }
        val a = if (learn.isChecked) learned.value() ?: return toast("请输入有效的新学词数") else null
        val b = if (review.isChecked) reviewed.value() ?: return toast("请输入有效的复习词数") else null
        val duration = if (time.isChecked) {
            val h = if (hours.text.isEmpty()) 0 else hours.value()
            val m = if (minutes.text.isEmpty()) 0 else minutes.value()
            if (h == null || m == null || h > 24 || m > 59 || h * 60 + m > 1440 ||
                (hours.text.isEmpty() && minutes.text.isEmpty())) return toast("请输入有效时长，最多 24 小时")
            h * 60 + m
        } else null
        val edit = DayEdit(if (status.isChecked) done.isChecked else null, a, b, duration)
        if (edit == DayEdit()) return toast("请勾选需要修改的项目")
        confirm(edit)
    }

    private fun confirm(edit: DayEdit?, all: Boolean = false) {
        if (!all && selected.isEmpty()) return toast("请先选择日期")
        val prompt = when {
            all -> "清除全部日期的自定义记录？"
            edit == null -> "恢复所选 ${selected.size} 天的原始显示？"
            else -> "保存所选 ${selected.size} 天的修改？"
        }
        val dialog = AlertDialog.Builder(host).setMessage(prompt).setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                if (all) store.clear() else store.update(selected, edit)
                anchor = null
                fill(if (mode.checkedRadioButtonId == 1) selected.firstOrNull()?.let { store[it] } else null)
                render()
                toast("已更新，请重新进入学习日历")
            }.show()
        fitDialogToScreen(host, dialog)
    }
}
