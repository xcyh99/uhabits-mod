package org.isoron.uhabits.widgets

enum class MultiWidgetDisplayMode(val value: Int) {
    STACK(0),
    FLIPPER(1),
    MANUAL(2);

    companion object {
        fun fromValue(value: Int): MultiWidgetDisplayMode =
            values().firstOrNull { it.value == value } ?: STACK
    }
}
