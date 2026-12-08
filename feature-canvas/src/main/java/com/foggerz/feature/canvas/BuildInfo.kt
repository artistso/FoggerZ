package com.foggerz.feature.canvas

/**
 * Which APK produced a REPORT. Filled by the app module (which knows its
 * versionName and bakes in the git SHA / branch at build time) before the
 * studio screen is composed. Defaults say "unknown" so unit tests and
 * previews never crash.
 */
data class BuildInfo(
    val versionName: String = "unknown",
    val versionCode: Int = 0,
    val gitSha: String = "unknown",
    val branch: String = "unknown",
    val buildType: String = "unknown",
) {
    fun jsonFields(): String =
        "\"versionName\": \"${esc(versionName)}\", \"versionCode\": $versionCode, " +
            "\"gitSha\": \"${esc(gitSha)}\", \"branch\": \"${esc(branch)}\", \"buildType\": \"${esc(buildType)}\""

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        @Volatile
        var current: BuildInfo = BuildInfo()
    }
}
