package top.chuzoux.baiciplus.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import top.chuzoux.baiciplus.R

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
        content.addView(createDivider())
        content.addView(createDonateSection())

        content.addView(TextView(this).apply {
            text = "BaiCiPLUS · LSPosed Module"
            textSize = 12f
            gravity = Gravity.CENTER
            alpha = 0.5f
            setPadding(0, dp(32), 0, 0)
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

    private fun createDonateSection(): View {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(20), dp(4), dp(8))
        }

        section.addView(TextView(this).apply {
            text = "捐赠支持"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }, matchWrapParams())

        section.addView(TextView(this).apply {
            text = "如果模块对你有帮助，欢迎扫码支持开发（点击可放大）"
            textSize = 13f
            alpha = 0.65f
            setPadding(0, dp(4), 0, dp(14))
        }, matchWrapParams())

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        row.addView(
            createQrCard("微信支付", Color.parseColor("#07C160"), R.drawable.donate_wechat),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        )
        row.addView(
            createQrCard("支付宝", Color.parseColor("#1677FF"), R.drawable.donate_alipay),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        )

        section.addView(row, matchWrapParams())
        return section
    }

    private fun createQrCard(label: String, accentColor: Int, drawableRes: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#22000000"))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { showQrPreview(label, drawableRes) }

            addView(ImageView(this@MainActivity).apply {
                setImageResource(drawableRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                contentDescription = label
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 14f
                setTextColor(accentColor)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }, matchWrapParams())
        }
    }

    private fun showQrPreview(label: String, drawableRes: Int) {
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(ImageView(this@MainActivity).apply {
                setImageResource(drawableRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                contentDescription = label
            }, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        AlertDialog.Builder(this)
            .setTitle(label)
            .setView(container)
            .setPositiveButton("关闭", null)
            .show()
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
