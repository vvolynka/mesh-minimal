package ru.mesh.minimal.data

enum class ThemeMode(val key: String, val label: String) {
    System("system", "Системная"),
    Light("light", "Светлая"),
    Dark("dark", "Тёмная");

    companion object {
        fun fromKey(key: String?): ThemeMode = when (key) {
            Light.key -> Light
            System.key -> System
            else -> Dark
        }
    }
}
