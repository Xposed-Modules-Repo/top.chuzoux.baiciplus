package com.chuzoux.baiciplus.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "BaiCiPLUS"
        setContentView(createAboutPage())
    }

    private fun createAboutPage(): View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(32))
        }

        content.addView(TextView(this).apply {
            text = "BaiCiPLUS"
            textSize = 30f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        }, matchWrapParams())

        content.addView(TextView(this).apply {
            text = "关于"
            textSize = 16f
            gravity = Gravity.CENTER
            alpha = 0.65f
            setPadding(0, dp(6), 0, dp(36))
        }, matchWrapParams())

        content.addView(createInfoItem("作者", "chuzouX"))
        content.addView(createDivider())
        content.addView(
            createInfoItem(
                title = "作者主页",
                value = "https://space.chuzoux.top/",
                link = "https://space.chuzoux.top/"
            )
        )
        content.addView(createDivider())
        content.addView(
            createInfoItem(
                title = "作者博客",
                value = "https://chuzoux.top/",
                link = "https://chuzoux.top/"
            )
        )
        content.addView(createDivider())
        content.addView(createInfoItem("软件当前版本", getCurrentVersionName()))

        content.addView(TextView(this).apply {
            text = "BaiCiPLUS · LSPosed Module"
            textSize = 12f
            gravity = Gravity.CENTER
            alpha = 0.5f
            setPadding(0, dp(48), 0, 0)
        }, matchWrapParams())

        return ScrollView(this).apply {
            isFillViewport = true
            addView(
                content,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun createInfoItem(
        title: String,
        value: String,
        link: String? = null
    ): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(18), dp(4), dp(18))

            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 14f
                alpha = 0.65f
            }, matchWrapParams())

            addView(TextView(this@MainActivity).apply {
                text = value
                textSize = 17f
                setPadding(0, dp(6), 0, 0)
                setTypeface(typeface, Typeface.BOLD)
                if (link != null) {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { openUrl(link) }
                }
            }, matchWrapParams())

            if (link != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { openUrl(link) }
            }
        }
    }

    private fun createDivider(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
            alpha = 0.15f
            setBackgroundColor(0xFF808080.toInt())
        }
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    @Suppress("DEPRECATION")
    private fun getCurrentVersionName(): String {
        return runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "未知" }
    }

    private fun matchWrapParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density + 0.5f).toInt()
    }
}
