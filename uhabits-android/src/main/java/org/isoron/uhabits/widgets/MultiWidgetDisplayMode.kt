package org.isoron.uhabits.widgets

enum class MultiWidgetDisplayMode(val value: Int) {
    STACK(0),
    FLIPPER(1),
    LIST(2),
    GRID(3);

    companion object {
        fun fromValue(value: Int): MultiWidgetDisplayMode =
            values().firstOrNull { it.value == value } ?: STACK
    }
}
