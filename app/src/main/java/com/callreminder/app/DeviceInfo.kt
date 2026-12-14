package com.callreminder.app

import android.annotation.SuppressLint
import android.os.Build

/** The phone maker's UI family. */
enum class UiFamily(val label: String) {
    ONE_UI("One UI"), HYPEROS("HyperOS"), MIUI("MIUI"), COLOROS("ColorOS"), OXYGENOS("OxygenOS"),
    REALME_UI("realme UI"), ORIGINOS("OriginOS"), FUNTOUCH("Funtouch OS"), PIXEL("Pixel UI"), STOCK("Android")
}

data class DeviceProfile(
    val brand: String,
    val model: String,
    val android: String,
    val sdk: Int,
    val family: UiFamily,
    /** Skin version as major.minor, e.g. 9.0 for One UI 9. 0.0 when unknown. */
    val major: Int,
    val minor: Int,
) {
    val uiName: String get() = if (major > 0) "${family.label} $major${if (minor > 0) ".$minor" else ""}" else family.label
    val summary: String get() = "$brand $model · Android $android · $uiName"
}

/** Detects the brand, model, Android version and the maker's UI and its version. */
object DeviceInfo {
    val current: DeviceProfile by lazy { detect() }

    @SuppressLint("PrivateApi")
    private fun prop(key: String): String = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, key) as String
    }.getOrNull().orEmpty().ifBlank {
        runCatching {
            val p = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText().trim().also { p.waitFor() }
        }.getOrDefault("")
    }

    /** Pulls the first "major.minor" number out of strings like "V14", "OS2.0.5", "V15.0", "5.0". */
    private fun version(s: String): Pair<Int, Int> {
        val m = Regex("""(\d+)(?:\.(\d+))?""").find(s) ?: return 0 to 0
        return m.groupValues[1].toInt() to (m.groupValues[2].toIntOrNull() ?: 0)
    }

    private fun detect(): DeviceProfile {
        val maker = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        var family = UiFamily.STOCK
        var ver = 0 to 0

        when {
            maker == "samsung" -> {
                family = UiFamily.ONE_UI
                // ro.build.version.oneui is e.g. 90000 for 9.0, 60100 for 6.1
                val code = prop("ro.build.version.oneui").toIntOrNull()
                ver = if (code != null && code > 0) (code / 10000) to (code / 100 % 100) else oneUiFromAndroid()
            }
            prop("ro.mi.os.version.name").isNotBlank() -> {
                family = UiFamily.HYPEROS; ver = version(prop("ro.mi.os.version.name"))
            }
            prop("ro.miui.ui.version.name").isNotBlank() -> {
                family = UiFamily.MIUI; ver = version(prop("ro.miui.ui.version.name"))
            }
            maker in setOf("oneplus") || brand == "oneplus" -> {
                family = UiFamily.OXYGENOS; ver = version(prop("ro.build.version.oplusrom").ifBlank { prop("ro.oxygen.version") })
            }
            maker == "realme" || brand == "realme" -> {
                family = UiFamily.REALME_UI; ver = version(prop("ro.build.version.realmeui").ifBlank { prop("ro.build.version.oplusrom") })
            }
            maker == "oppo" || prop("ro.build.version.oplusrom").isNotBlank() || prop("ro.build.version.opporom").isNotBlank() -> {
                family = UiFamily.COLOROS; ver = version(prop("ro.build.version.oplusrom").ifBlank { prop("ro.build.version.opporom") })
            }
            maker == "vivo" || maker == "iqoo" -> {
                val name = prop("ro.vivo.os.name").lowercase()
                family = if (name.contains("origin") || prop("ro.vivo.product.overseas") != "yes") UiFamily.ORIGINOS else UiFamily.FUNTOUCH
                ver = version(prop("ro.vivo.os.version"))
            }
            maker == "google" -> { family = UiFamily.PIXEL }
            else -> { family = UiFamily.STOCK; ver = 0 to 0 }
        }
        return DeviceProfile(
            brand = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            android = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            family = family, major = ver.first, minor = ver.second,
        )
    }

    /** Rough One UI version when the property is hidden: One UI major tracks Android major. */
    private fun oneUiFromAndroid(): Pair<Int, Int> = when (val sdk = Build.VERSION.SDK_INT) {
        31, 32 -> 4 to 0
        33 -> 5 to 0
        34 -> 6 to 0
        35 -> 7 to 0
        36 -> 8 to 0
        else -> if (sdk > 36) (sdk - 28) to 0 else 3 to 0
    }
}
