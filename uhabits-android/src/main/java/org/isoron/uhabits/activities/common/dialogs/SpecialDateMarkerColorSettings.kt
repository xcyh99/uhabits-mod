package org.isoron.uhabits.activities.common.dialogs

import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import org.isoron.uhabits.utils.SpecialDateColorPaletteStore

/** Shared second-level color menu used by date editing and project settings. */
object SpecialDateMarkerColorSettings {
    fun show(
        activity: FragmentActivity,
        fragmentManager: FragmentManager,
        habitColor: Int,
        followJournalColor: Boolean,
        customMarkerColor: Int,
        projectUsesUnifiedColor: Boolean? = null,
        isUnifiedSettingsEntry: Boolean = false,
        focusPaletteIndex: Int? = null,
        onSelected: (Boolean, Int) -> Unit
    ) {
        var colorDialog: AlertDialog? = null
        val context = activity
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val dark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val primaryText = if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        val secondaryText = if (dark) 0xFFB8BEC9.toInt() else 0xFF666666.toInt()
        val surface = if (dark) 0xFF292C32.toInt() else 0xFFF5F6F8.toInt()
        val card = if (dark) 0xFF363A42.toInt() else android.graphics.Color.WHITE
        val accent = if (dark) 0xFFFFC94A.toInt() else 0xFFB77900.toInt()

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            setBackgroundColor(surface)
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }

        fun addSection(title: String, subtitle: String? = null) {
            val heading = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(12), dp(2), dp(8))
            }
            heading.addView(TextView(context).apply {
                text = title
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primaryText)
            })
            if (subtitle != null) {
                heading.addView(TextView(context).apply {
                    text = subtitle
                    textSize = 11f
                    setTextColor(secondaryText)
                    setPadding(0, dp(3), 0, 0)
                })
            }
            content.addView(heading)
        }

        fun addChoice(
            title: String,
            subtitle: String,
            color: Int,
            selected: Boolean,
            onClick: () -> Unit
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(card)
                    setStroke(dp(if (selected) 2 else 1), if (selected) accent else
                        if (dark) 0xFF4A4F59.toInt() else 0xFFE1E4E8.toInt())
                }
                setOnClickListener { onClick() }
            }
            row.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginEnd = dp(12)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(1), if (dark) 0xFF777D88.toInt() else 0xFFB8BDC5.toInt())
                }
            })
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            labels.addView(TextView(context).apply {
                text = title
                textSize = 13f
                setTextColor(primaryText)
            })
            labels.addView(TextView(context).apply {
                text = subtitle
                textSize = 10f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(labels)
            row.addView(TextView(context).apply {
                text = if (selected) "✓" else "›"
                textSize = if (selected) 17f else 22f
                setTextColor(if (selected) accent else secondaryText)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(24), -1))
            content.addView(row, LinearLayout.LayoutParams(-1, dp(58)).apply {
                bottomMargin = dp(7)
            })
        }

        projectUsesUnifiedColor?.let { unified ->
            val gold = 0xFFFFC247.toInt()
            val blue = 0xFF64B5F6.toInt()
            val goldBackground = 0xFF493719.toInt()
            val blueBackground = 0xFF263B55.toInt()

            fun addStatusRow(
                label: String,
                color: Int,
                backgroundColor: Int,
                suffix: String? = null
            ) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(backgroundColor)
                    }
                }
                row.addView(TextView(context).apply {
                    text = label
                    textSize = 12f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(color)
                })
                if (suffix != null) {
                    row.addView(TextView(context).apply {
                        text = suffix
                        textSize = 12f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(gold)
                    })
                }
                content.addView(row, LinearLayout.LayoutParams(-1, dp(32)).apply {
                    bottomMargin = dp(5)
                })
            }

            addStatusRow(
                if (unified) "当前项目模式：统一设置" else "当前项目模式：单独设置",
                if (unified) gold else blue,
                if (unified) goldBackground else blueBackground
            )

            if (isUnifiedSettingsEntry) {
                addStatusRow("当前操作：设置项目统一颜色", gold, goldBackground)
            } else {
                addStatusRow(
                    "当前操作：单独设置日期颜色",
                    blue,
                    blueBackground,
                    if (unified) "（暂不生效）" else null
                )
            }
        }

        addSection("颜色来源", "跟随当天日记小圆点，或为特殊日期单独指定颜色")
        addChoice(
            "跟随日记小圆点颜色",
            "自动匹配当天日记标记的实际颜色",
            habitColor,
            followJournalColor
        ) {
            onSelected(true, customMarkerColor)
            colorDialog?.dismiss()
        }

        val palette = SpecialDateColorPaletteStore.getColors(context)
        if (palette.isNotEmpty()) {
            val paletteHeading = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(12), dp(2), dp(8))
            }
            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(context).apply {
                text = "常用颜色"
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primaryText)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            titleRow.addView(TextView(context).apply {
                text = "恢复默认颜色"
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFFFFC247.toInt())
                setPadding(dp(8), dp(5), dp(2), dp(5))
                isClickable = true
                isFocusable = true
                // Deliberately no background: yellow text only.
                setOnClickListener {
                    AlertDialog.Builder(context)
                        .setTitle("恢复默认颜色")
                        .setMessage("确定将20个常用颜色恢复为默认颜色吗？当前自定义的常用颜色将被重置。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认恢复") { _, _ ->
                            SpecialDateColorPaletteStore.reset(context)
                            colorDialog?.dismiss()
                            activity.window.decorView.post {
                                show(
                                    activity, fragmentManager, habitColor, followJournalColor,
                                    customMarkerColor,
                                    projectUsesUnifiedColor = projectUsesUnifiedColor,
                                    isUnifiedSettingsEntry = isUnifiedSettingsEntry,
                                    onSelected = onSelected
                                )
                            }
                        }
                        .show()
                }
            })
            paletteHeading.addView(titleRow)
            paletteHeading.addView(TextView(context).apply {
                text = "点击色块直接应用；长按色块可修改该位置的颜色"
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            content.addView(paletteHeading)

            val paletteScroll = android.widget.HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
            }
            val paletteRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            var focusedChip: View? = null
            palette.forEachIndexed { index, color ->
                val selected = if (focusPaletteIndex != null) {
                    index == focusPaletteIndex && !followJournalColor && customMarkerColor == color
                } else {
                    !followJournalColor && customMarkerColor == color
                }
                val chip = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(5), dp(7), dp(5), dp(5))
                    isFocusable = true
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(card)
                        setStroke(dp(if (selected) 2 else 1), if (selected) accent else
                            if (dark) 0xFF4A4F59.toInt() else 0xFFE1E4E8.toInt())
                    }
                    setOnClickListener {
                        onSelected(false, color)
                        colorDialog?.dismiss()
                    }
                    setOnLongClickListener {
                        colorDialog?.dismiss()
                        openPaletteSlotColorPicker(activity, fragmentManager, index, color, habitColor, followJournalColor, customMarkerColor, projectUsesUnifiedColor, isUnifiedSettingsEntry, onSelected)
                        true
                    }
                }
                if (index == focusPaletteIndex) focusedChip = chip
                chip.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        setStroke(dp(1), if (dark) 0xFF777D88.toInt() else 0xFFB8BDC5.toInt())
                    }
                })
                chip.addView(TextView(context).apply {
                    text = if (selected) "✓ 已选中" else "色" + (index + 1)
                    textSize = 10f
                    setTextColor(if (selected) accent else secondaryText)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
                paletteRow.addView(chip, LinearLayout.LayoutParams(dp(52), dp(62)).apply {
                    marginEnd = dp(6)
                })
            }
            paletteScroll.addView(paletteRow)
            // Match the existing 7dp spacing used between adjacent choice rows.
            content.addView(paletteScroll, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
            if (focusPaletteIndex != null) {
                paletteScroll.post {
                    focusedChip?.let { chip ->
                        chip.requestFocus()
                        // Preserve the current scroll position when the edited slot
                        // is already fully visible. Only reveal it when it is outside
                        // the viewport; exact centering is not required.
                        val visibleLeft = paletteScroll.scrollX
                        val visibleRight = visibleLeft + paletteScroll.width
                        val chipLeft = chip.left
                        val chipRight = chip.left + chip.width
                        if (chipLeft < visibleLeft || chipRight > visibleRight) {
                            val targetScrollX = when {
                                chipLeft < visibleLeft -> chipLeft
                                else -> chipRight - paletteScroll.width
                            }
                            val maxScrollX = (paletteRow.width - paletteScroll.width).coerceAtLeast(0)
                            paletteScroll.scrollTo(targetScrollX.coerceIn(0, maxScrollX), 0)
                        }
                    }
                }
            }
        }

        addChoice(
            "自定义颜色…",
            "打开调色板，可输入 HEX 色值并直接应用",
            customMarkerColor,
            false
        ) {
            colorDialog?.dismiss()
            openCustomMarkerColorPicker(activity, fragmentManager, customMarkerColor, onSelected)
        }

        colorDialog = AlertDialog.Builder(context)
            .setTitle("特殊日期颜色")
            .setView(scroll)
            .setNegativeButton("关闭", null)
            .create()
        colorDialog?.show()
    }


    private fun openPaletteSlotColorPicker(
        activity: FragmentActivity,
        fragmentManager: FragmentManager,
        index: Int,
        currentColor: Int,
        habitColor: Int,
        followJournalColor: Boolean,
        customMarkerColor: Int,
        projectUsesUnifiedColor: Boolean?,
        isUnifiedSettingsEntry: Boolean,
        onSelected: (Boolean, Int) -> Unit
    ) {
        ColorPickerDialog().apply {
            setInitialColor(currentColor)
            setDialogTitle("修改常用颜色 ${index + 1}")
            setListener { picked ->
                SpecialDateColorPaletteStore.setColor(activity, index, picked.argb)
                // Commit the edited slot as the actual marker color immediately;
                // reopening the menu is only for visible focus/selection feedback.
                onSelected(false, picked.argb)
                activity.window.decorView.post {
                    // Keep the just-edited slot selected when the menu reopens,
                    // so the user can immediately apply that color to the marker.
                    show(
                        activity, fragmentManager, habitColor, false,
                        picked.argb, projectUsesUnifiedColor = projectUsesUnifiedColor,
                        isUnifiedSettingsEntry = isUnifiedSettingsEntry,
                        onSelected = onSelected,
                        focusPaletteIndex = index
                    )
                }
            }
        }.show(fragmentManager, "specialDatePaletteSlot${index}")
    }

    private fun openCustomMarkerColorPicker(
        activity: FragmentActivity,
        fragmentManager: FragmentManager,
        currentColor: Int,
        onSelected: (Boolean, Int) -> Unit
    ) {
        ColorPickerDialog().apply {
            setInitialColor(currentColor)
            setDialogTitle("自选特殊日期颜色")
            setListener { picked -> onSelected(false, picked.argb) }
        }.show(fragmentManager, "specialDateColorPicker")
    }
}