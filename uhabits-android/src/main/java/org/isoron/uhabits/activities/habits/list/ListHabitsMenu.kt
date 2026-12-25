/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.activities.habits.list

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.widget.PopupMenu
import androidx.preference.PreferenceManager
import androidx.core.view.MenuItemCompat
import android.content.Intent
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.settings.FeatureShortcutCatalog
import org.isoron.uhabits.activities.timerecords.TimeRecordsActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsMenuBehavior
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope
import org.isoron.uhabits.utils.StyledResources

const val MAIN_LIST_CHECKIN_LOCK_KEY = "main_list_checkin_locked"

@Inject
@ActivityScope
class ListHabitsMenu(
    @ActivityContext context: Context,
    private val preferences: Preferences,
    private val themeSwitcher: ThemeSwitcher,
    val behavior: ListHabitsMenuBehavior
) {
    val activity = context as AppCompatActivity
    private var menu: Menu? = null
    private var isSearchActive = false

    fun onCreate(inflater: MenuInflater, menu: Menu) {
        this.menu = menu
        menu.clear()
        inflater.inflate(R.menu.list_habits, menu)
        createSearchBar(menu)
        createMenuItems(menu)
        updateArrows(menu)
    }

    private fun createMenuItems(menu: Menu) {
        val nightModeItem = menu.findItem(R.id.actionToggleNightMode)
        val hideArchivedItem = menu.findItem(R.id.actionHideArchived)
        val hideCompletedItem = menu.findItem(R.id.actionHideCompleted)
        // Bind the shortcut action directly to the menu item. This keeps the
        // toolbar shortcut responsive even when the activity's options-menu
        // callback is rebuilt during invalidateOptionsMenu().
        menu.findItem(R.id.actionShortcuts)?.setOnMenuItemClickListener {
            showShortcutsMenu()
            true
        }
        bindMainCheckinLock(menu)
        nightModeItem.isChecked = themeSwitcher.isNightMode
        hideArchivedItem.isChecked = !preferences.showArchived
        hideCompletedItem.isChecked = !preferences.showCompleted
        if (preferences.areQuestionMarksEnabled || preferences.isSkipEnabled) {
            hideCompletedItem.title = activity.resources.getString(R.string.hide_entered)
        } else {
            hideCompletedItem.title = activity.resources.getString(R.string.hide_completed)
        }
    }

    private fun bindMainCheckinLock(menu: Menu) {
        val item = menu.findItem(R.id.actionToggleMainCheckinLock) ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)

        fun render(locked: Boolean) {
            item.setIcon(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
            MenuItemCompat.setIconTintList(
                item,
                if (locked) ColorStateList.valueOf(Color.rgb(229, 57, 53)) else null
            )
            item.title = if (locked) "解除主界面打卡锁" else "锁定主界面打卡"
        }

        render(prefs.getBoolean(MAIN_LIST_CHECKIN_LOCK_KEY, false))
        item.setOnMenuItemClickListener {
            val locked = !prefs.getBoolean(MAIN_LIST_CHECKIN_LOCK_KEY, false)
            prefs.edit().putBoolean(MAIN_LIST_CHECKIN_LOCK_KEY, locked).apply()
            render(locked)
            true
        }
    }

    private fun createSearchBar(menu: Menu) {
        val searchContainer = menu.findItem(R.id.actionSearchContainer)
        searchContainer.isVisible = isSearchActive
        menu.setGroupVisible(R.id.actionItems, !isSearchActive)
        with(searchContainer.actionView as SearchView) {
            queryHint = activity.getString(R.string.search)
            isIconified = false
            setQuery(behavior.searchQuery, false)
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String) = false
                override fun onQueryTextChange(newText: String): Boolean {
                    behavior.onSearchQueryChanged(newText)
                    return true
                }
            })
            setOnCloseListener {
                isSearchActive = false
                menu.setGroupVisible(R.id.actionItems, true)
                activity.invalidateOptionsMenu()
                true
            }
        }
    }

    private fun updateArrows(menu: Menu) {
        val styledResources = StyledResources(activity)
        val sortManual = menu.findItem(R.id.actionSortManual)
        val sortName = menu.findItem(R.id.actionSortName)
        val sortColor = menu.findItem(R.id.actionSortColor)
        val sortScore = menu.findItem(R.id.actionSortScore)
        val sortStatus = menu.findItem(R.id.actionSortStatus)
        val arrowUp = styledResources.getDrawable(R.attr.iconArrowUp)
        val arrowDown = styledResources.getDrawable(R.attr.iconArrowDown)
        when (preferences.defaultPrimaryOrder) {
            HabitList.Order.BY_NAME_ASC -> sortName.icon = arrowDown
            HabitList.Order.BY_NAME_DESC -> sortName.icon = arrowUp
            HabitList.Order.BY_COLOR_ASC -> sortColor.icon = arrowDown
            HabitList.Order.BY_COLOR_DESC -> sortColor.icon = arrowUp
            HabitList.Order.BY_SCORE_ASC -> sortScore.icon = arrowDown
            HabitList.Order.BY_SCORE_DESC -> sortScore.icon = arrowUp
            HabitList.Order.BY_STATUS_ASC -> sortStatus.icon = arrowDown
            HabitList.Order.BY_STATUS_DESC -> sortStatus.icon = arrowUp
            HabitList.Order.BY_POSITION -> sortManual.icon = arrowUp
        }
    }

    private fun showShortcutsMenu() {
        // Keep the menu anchored to the toolbar shortcut icon, as in the original
        // interaction. PopupMenu also supports scrolling when the list is taller
        // than the available screen area.
        val actionView = activity.findViewById<android.view.View>(R.id.actionShortcuts)
        val toolbar = activity.findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        val anchor = actionView ?: toolbar ?: activity.window.decorView
        val popup = PopupMenu(activity, anchor)
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        val savedOrder = prefs.getString("feature_shortcuts_order", null)
            ?.split("|")?.filter { it.isNotBlank() }
        val selected = savedOrder?.takeIf { it.isNotEmpty() }
            ?: prefs.getStringSet("feature_shortcuts", emptySet())?.toList().orEmpty()
        val hidden = prefs.getStringSet("feature_shortcuts_hidden", emptySet()).orEmpty()
        val maxCount = prefs.getInt("feature_shortcuts_max_count", 4).coerceIn(1, 30)
        val entriesByKey = FeatureShortcutCatalog.getCachedEntries(activity).associateBy { it.key }
        val iconResources = listOf(
            0,
            android.R.drawable.ic_menu_view,
            android.R.drawable.ic_menu_manage,
            android.R.drawable.ic_menu_my_calendar,
            android.R.drawable.ic_menu_sort_by_size,
            android.R.drawable.ic_media_play,
            android.R.drawable.ic_menu_edit,
            android.R.drawable.ic_menu_recent_history,
            0
        )
        val available = selected.asSequence().filter { it !in hidden }.mapNotNull { key ->
            entriesByKey[key]?.let { entry ->
                val customTitle = prefs.getString("feature_shortcut_title_$key", "")?.trim().orEmpty()
                val displayTitle: CharSequence = FeatureShortcutCatalog.styledTitle("【${entry.category}】 " + customTitle.ifBlank { entry.name })
                val iconIndex = prefs.getInt("feature_shortcut_icon_$key", 0)
                Triple(key, displayTitle, iconIndex)
            }
        }.take(maxCount).toList()
        // PopupMenu hides icons by default on some Android versions; request icon display
        // when the launcher/app theme supports it. Text-only entries remain supported.
        runCatching {
            val field = popup.javaClass.getDeclaredField("mPopup")
            field.isAccessible = true
            val helper = field.get(popup)
            helper.javaClass.getMethod("setForceShowIcon", Boolean::class.javaPrimitiveType)
                .invoke(helper, true)
        }

        // Fixed destinations are outside the user-managed list and never consume its count.
        // WebDAV must always be the first row; shortcut configuration follows it.
        val webDavTitle = android.text.SpannableString("Web网络备份").apply {
            setSpan(
                android.text.style.ForegroundColorSpan(android.graphics.Color.parseColor("#1565C0")),
                0,
                length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        popup.menu.add(webDavTitle).setOnMenuItemClickListener {
            activity.startActivity(
                Intent(activity, SettingsActivity::class.java)
                    .putExtra("open_preference_key", "webDavSync")
                    .putExtra(SettingsActivity.EXTRA_RETURN_TO_CALLER, true)
            )
            true
        }
        popup.menu.add("设置快捷入口").setOnMenuItemClickListener {
            // Launch from the current Activity so Back returns to the exact page
            // from which this popup was opened (normally the app's main page).
            activity.startActivity(
                Intent(activity, org.isoron.uhabits.activities.settings.FeatureShortcutMenuManagementActivity::class.java)
            )
            true
        }
        if (available.isEmpty()) {
            popup.menu.add(activity.getString(R.string.no_shortcuts_configured)).isEnabled = false
        } else {
            available.forEachIndexed { index, entry ->
                val item = popup.menu.add(0, index + 1, index, entry.second)
                if (entry.third == 8) {
                    val photoUri = prefs.getString("feature_shortcut_photo_${entry.first}", null)
                    val photoDrawable = photoUri?.let { value ->
                        runCatching {
                            val uri = android.net.Uri.parse(value)
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            activity.contentResolver.openInputStream(uri)?.use {
                                BitmapFactory.decodeStream(it, null, bounds)
                            }
                            var sample = 1
                            while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) {
                                sample *= 2
                            }
                            val options = BitmapFactory.Options().apply { inSampleSize = sample }
                            val bitmap = activity.contentResolver.openInputStream(uri)?.use {
                                BitmapFactory.decodeStream(it, null, options)
                            }
                            bitmap?.let { BitmapDrawable(activity.resources, it) }
                        }.getOrNull()
                    }
                    if (photoDrawable != null) item.icon = photoDrawable
                } else {
                    val resource = iconResources.getOrElse(entry.third) { 0 }
                    if (resource != 0) item.setIcon(resource)
                }
                item.setOnMenuItemClickListener {
                    when {
                        entry.first.startsWith("habit:") -> {
                            val habitId = entry.first.removePrefix("habit:").toLongOrNull()
                            val habitExists = habitId?.let {
                                (activity.application as org.isoron.uhabits.HabitsApplication)
                                    .component.habitList.getById(it) != null
                            } ?: false
                            if (habitId != null && habitExists) {
                                activity.startActivity(
                                    Intent(activity, org.isoron.uhabits.activities.habits.show.ShowHabitActivity::class.java)
                                        .setData(android.net.Uri.parse("content://org.isoron.uhabits/habit/$habitId"))
                                )
                            } else {
                                android.widget.Toast.makeText(activity, "这个习惯可能已删除，请重新设置快捷方式", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                        entry.first == "timeRecords" ->
                            activity.startActivity(Intent(activity, TimeRecordsActivity::class.java))
                        entry.first == "__feature_center" ->
                            activity.startActivity(
                                Intent(activity, SettingsActivity::class.java)
                                    .putExtra("open_feature_center", true)
                            )
                        entry.first == "__settings" ->
                            activity.startActivity(Intent(activity, SettingsActivity::class.java))
                        entry.first == "system:settings" ->
                            activity.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                        entry.first.startsWith("app:") -> {
                            val component = android.content.ComponentName.unflattenFromString(entry.first.removePrefix("app:"))
                            if (component != null) runCatching {
                                activity.startActivity(
                                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                android.widget.Toast.makeText(activity, "该应用当前无法打开，可能已卸载", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                        else -> activity.startActivity(
                            Intent(activity, SettingsActivity::class.java)
                                .putExtra("open_preference_key", entry.first)
                        )
                    }
                    true
                }
            }
        }
        popup.show()
        compactPopupMenu(popup)
    }

    /**
     * Slightly tightens shortcut rows without shrinking their touch target below 44dp.
     * The hierarchy listener also applies the same height to rows created while scrolling.
     */
    private fun compactPopupMenu(popup: PopupMenu) {
        runCatching {
            val field = popup.javaClass.getDeclaredField("mPopup").apply { isAccessible = true }
            val helper = field.get(popup)
            val listView = helper.javaClass.getMethod("getListView").invoke(helper) as? android.widget.ListView
                ?: return
            fun compact(view: android.view.View, rootItem: Boolean = false) {
                if (rootItem) {
                    // Keep a comfortable touch target while trimming the oversized
                    // vertical padding that made the popup feel too loose.
                    view.minimumHeight = dp(46)
                    view.setPadding(view.paddingLeft, dp(2), view.paddingRight, dp(2))
                    view.layoutParams?.let { params ->
                        params.height = dp(46)
                        view.layoutParams = params
                    }
                }
                if (view is android.widget.TextView) {
                    view.maxLines = 1
                    view.ellipsize = android.text.TextUtils.TruncateAt.END
                }
                if (view is android.view.ViewGroup) {
                    for (i in 0 until view.childCount) compact(view.getChildAt(i))
                }
            }
            listView.dividerHeight = 0
            listView.setPadding(
                listView.paddingLeft,
                dp(2),
                listView.paddingRight,
                dp(2)
            )
            listView.clipToPadding = false
            listView.setOnHierarchyChangeListener(object : android.view.ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: android.view.View?, child: android.view.View?) {
                    if (child != null) compact(child, true)
                }
                override fun onChildViewRemoved(parent: android.view.View?, child: android.view.View?) {}
            })
            for (i in 0 until listView.childCount) compact(listView.getChildAt(i), true)
        }
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun shortcutTitle(key: String): String? =
        FeatureShortcutCatalog.getCachedEntry(activity, key)?.title

    fun onItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.actionToggleNightMode -> {
                behavior.onToggleNightMode()
                return true
            }

            R.id.actionCreateHabit -> {
                behavior.onCreateHabit()
                return true
            }

            R.id.actionFAQ -> {
                behavior.onViewFAQ()
                return true
            }

            R.id.actionAbout -> {
                behavior.onViewAbout()
                return true
            }

            R.id.actionSettings -> {
                behavior.onViewSettings()
                return true
            }

            R.id.actionHideArchived -> {
                behavior.onToggleShowArchived()
                activity.invalidateOptionsMenu()
                return true
            }

            R.id.actionHideCompleted -> {
                behavior.onToggleShowCompleted()
                activity.invalidateOptionsMenu()
                return true
            }

            R.id.actionSortColor -> {
                behavior.onSortByColor()
                return true
            }

            R.id.actionSortManual -> {
                behavior.onSortByManually()
                return true
            }

            R.id.actionSortName -> {
                behavior.onSortByName()
                return true
            }

            R.id.actionSortScore -> {
                behavior.onSortByScore()
                return true
            }

            R.id.actionSortStatus -> {
                behavior.onSortByStatus()
                return true
            }

            R.id.actionShortcuts -> {
                showShortcutsMenu()
                return true
            }

            R.id.actionSearch -> {
                isSearchActive = true
                activity.invalidateOptionsMenu()
                return true
            }

            else -> return false
        }
    }
}
