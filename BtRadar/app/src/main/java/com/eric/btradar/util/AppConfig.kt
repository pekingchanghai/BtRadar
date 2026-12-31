package com.eric.btradar.util

object AppConfig {
    /** 应用下载页（分享给朋友时使用） */
    const val DOWNLOAD_URL = "https://btradar-download.app.workbuddy.host/?sharecode=XEQ2BINTOV"

    /** 读取不到 PackageInfo 时的版本号兜底（正常以 build.gradle.kts 的 versionName 为准） */
    const val FALLBACK_VERSION = "1.1.5"
}
