package com.supreme.g2sshopping

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "管理购物服务胶囊"

        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bgColor = if (isNight) Color.parseColor("#FF000000") else Color.parseColor("#FFF6F6F8")
        val cardColor = if (isNight) Color.parseColor("#FF1C1C1E") else Color.parseColor("#FFFFFFFF")
        val titleColor = if (isNight) Color.parseColor("#FFF2F2F7") else Color.parseColor("#FF1C1C1E")
        val subColor = if (isNight) Color.parseColor("#FF8E8E93") else Color.parseColor("#FF6E6E73")
        val dividerColor = if (isNight) Color.parseColor("#FF2C2C2E") else Color.parseColor("#FFE5E5EA")

        val prefs = getSharedPreferences(CropImageProvider.PREFS_NAME, Context.MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }

        val header = TextView(this).apply {
            text = "选择要在 Google 圈定即搜结果上方显示的购物识图服务。未安装或不支持图搜分享的应用会自动隐藏。"
            setTextColor(subColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(8), 0, dp(8), dp(16))
        }
        root.addView(header)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(20).toFloat()
            }
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }

        ShoppingApps.ALL.forEachIndexed { index, spec ->
            val resolved = ShoppingApps.resolveSingleApp(packageManager, spec)
            val isSupported = resolved != null

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(14), dp(4), dp(14))
            }

            val iconView = ImageView(this).apply {
                val iconDrawable = resolved?.icon ?: try {
                    packageManager.getApplicationIcon(spec.packageName)
                } catch (_: Throwable) {
                    getDrawable(android.R.drawable.sym_def_app_icon)
                }
                setImageDrawable(iconDrawable)
                alpha = if (isSupported) 1f else 0.35f
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(14)
                }
            }
            row.addView(iconView)

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameTv = TextView(this).apply {
                text = resolved?.label ?: spec.fallbackLabel
                setTextColor(if (isSupported) titleColor else subColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            val statusTv = TextView(this).apply {
                text = if (isSupported) spec.packageName else "未安装或暂不支持图搜分享"
                setTextColor(subColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            textCol.addView(nameTv)
            textCol.addView(statusTv)
            row.addView(textCol)

            val toggle = Switch(this).apply {
                isChecked = prefs.getBoolean(spec.key, spec.defaultEnabled)
                isEnabled = isSupported
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(spec.key, checked).apply()
                }
            }
            row.addView(toggle)
            card.addView(row)

            if (index < ShoppingApps.ALL.lastIndex) {
                val divider = View(this).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                        marginStart = dp(52)
                    }
                }
                card.addView(divider)
            }
        }

        root.addView(card)

        val tip = TextView(this).apply {
            text = "提示：请在 LSPosed 管理器中启用本模块并勾选「Google」(com.google.android.googlequicksearchbox)，修改开关后立即生效，无需重启。"
            setTextColor(subColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(16), dp(8), 0)
        }
        root.addView(tip)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun dp(v: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
