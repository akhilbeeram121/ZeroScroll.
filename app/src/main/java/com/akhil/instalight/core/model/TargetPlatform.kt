package com.akhil.instalight.core.model

enum class TargetPlatform(
    val packageName: String,
    val displayName: String
) {
    INSTAGRAM("com.instagram.android", "Instagram"),
    YOUTUBE("com.google.android.youtube", "YouTube");

    companion object {
        fun fromPackage(packageName: String?): TargetPlatform? =
            entries.firstOrNull { it.packageName == packageName }
    }
}
