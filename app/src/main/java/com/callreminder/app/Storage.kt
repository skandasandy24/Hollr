package com.callreminder.app

import android.content.Context
import android.os.UserManager
import java.io.File

/**
 * Where Hollr keeps its files: device-protected storage, which Android opens as soon as the phone
 * boots, before the first unlock. That way a reminder still rings after an overnight restart.
 * Files from older versions (normal app storage) are moved here once, the first time the phone is unlocked.
 */
object Storage {
    private const val MARKER = ".moved_to_device_storage"
    @Volatile private var checked = false

    fun dir(c: Context): File {
        val de = c.applicationContext.createDeviceProtectedStorageContext().filesDir.apply { mkdirs() }
        if (!checked) migrate(c.applicationContext, de)
        return de
    }

    @Synchronized
    private fun migrate(c: Context, de: File) {
        if (checked) return
        if (File(de, MARKER).exists()) { checked = true; return }
        // Normal storage can only be read once the phone has been unlocked.
        if (!c.getSystemService(UserManager::class.java).isUserUnlocked) return
        val ce = c.filesDir
        ce.listFiles()?.forEach { f ->
            if (f.name == "profileInstalled") return@forEach
            val to = File(de, f.name)
            if (!to.exists() && !f.renameTo(to)) {
                runCatching { f.copyRecursively(to, overwrite = true); f.deleteRecursively() }
            }
        }
        // Saved photo and recording paths still point at the old folder.
        val oldPrefix = ce.absolutePath + "/"
        val newPrefix = de.absolutePath + "/"
        listOf("reminders.json", "test_reminder.json").map { File(de, it) }.filter { it.exists() }.forEach { f ->
            val text = f.readText()
            val fixed = text.replace(oldPrefix, newPrefix).replace(oldPrefix.replace("/", "\\/"), newPrefix.replace("/", "\\/"))
            if (fixed != text) f.writeText(fixed)
        }
        File(de, MARKER).createNewFile()
        checked = true
    }
}
