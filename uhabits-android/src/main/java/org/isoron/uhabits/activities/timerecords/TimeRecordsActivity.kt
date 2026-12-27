/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier
 *
 * This file is part of Loop Habit Tracker.
 * Distributed under the GNU General Public License, version 3 or later.
 */
package org.isoron.uhabits.activities.timerecords

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.databinding.TimeRecordsActivityBinding
import org.isoron.uhabits.utils.tracePerformanceSection
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.setupToolbar

class TimeRecordsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_EDIT_RECORD_ID = "org.isoron.uhabits.extra.EDIT_TIME_RECORD_ID"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        supportFragmentManager.findFragmentById(R.id.fragment)
            ?.let { fragment ->
                (fragment as? TimeRecordsFragment)?.openRecordFromIntent()
            }
    }

    override fun onResume() {
        super.onResume()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .edit().putString("startup_page_last", "timeRecords").apply()
    }

    override fun onPause() {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .edit().putString("startup_page_last", "timeRecords").apply()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tracePerformanceSection("TimeRecordsActivity.onCreate") {
        val component = (application as HabitsApplication).component
        val themeSwitcher = AndroidThemeSwitcher(this, component.preferences)
        themeSwitcher.apply()

        val binding = TimeRecordsActivityBinding.inflate(LayoutInflater.from(this))
        binding.root.setupToolbar(
            toolbar = binding.toolbar,
            title = getString(R.string.time_records),
            color = PaletteColor(11),
            theme = themeSwitcher.currentTheme
        )
        binding.root.applyRootViewInsets()
        setContentView(binding.root)
        }
    }
}
