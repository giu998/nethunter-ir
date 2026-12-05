package com.giu998.nethunterir.data

import android.content.Context

class UserDataStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun favoriteDevices(): Set<String> =
        prefs.getStringSet(KEY_FAVORITE_DEVICES, emptySet()).orEmpty().toSet()

    fun isFavoriteDevice(deviceKey: String): Boolean = deviceKey in favoriteDevices()

    fun toggleFavoriteDevice(deviceKey: String): Boolean {
        val favorites = favoriteDevices().toMutableSet()
        val added = favorites.add(deviceKey)
        if (!added) favorites.remove(deviceKey)
        prefs.edit().putStringSet(KEY_FAVORITE_DEVICES, favorites).apply()
        return added
    }

    fun favoriteCommands(): Set<String> =
        prefs.getStringSet(KEY_FAVORITE_COMMANDS, emptySet()).orEmpty().toSet()

    fun isFavoriteCommand(deviceKey: String, commandName: String): Boolean =
        commandKey(deviceKey, commandName) in favoriteCommands()

    fun toggleFavoriteCommand(deviceKey: String, commandName: String): Boolean {
        val favorites = favoriteCommands().toMutableSet()
        val key = commandKey(deviceKey, commandName)
        val added = favorites.add(key)
        if (!added) favorites.remove(key)
        prefs.edit().putStringSet(KEY_FAVORITE_COMMANDS, favorites).apply()
        return added
    }

    fun recentDevices(): List<String> =
        prefs.getString(KEY_RECENT_DEVICES, null)
            .orEmpty()
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()

    fun recordRecentDevice(deviceKey: String) {
        val recents = recentDevices().filterNot { it == deviceKey }.toMutableList()
        recents.add(0, deviceKey)
        prefs.edit()
            .putString(KEY_RECENT_DEVICES, recents.take(MAX_RECENTS).joinToString("\n"))
            .apply()
    }

    private fun commandKey(deviceKey: String, commandName: String): String =
        "$deviceKey$COMMAND_SEPARATOR$commandName"

    companion object {
        private const val PREFS_NAME = "cyberdeck_user"
        private const val KEY_FAVORITE_DEVICES = "favorite_devices"
        private const val KEY_FAVORITE_COMMANDS = "favorite_commands"
        private const val KEY_RECENT_DEVICES = "recent_devices"
        private const val MAX_RECENTS = 20
        private const val COMMAND_SEPARATOR = "\u001F"
    }
}
