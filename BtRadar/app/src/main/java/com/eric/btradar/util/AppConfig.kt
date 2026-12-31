package com.eric.btradar.util

object AppConfig {
    /** 主下载地址（分享给朋友时使用）：GitHub Releases 最新版页面 */
    const val DOWNLOAD_URL = "https://github.com/pekingchanghai/BtRadar/releases/latest"

    /** 国内镜像下载页（GitHub 访问慢时使用） */
    const val MIRROR_URL = "https://btradar-download.app.workbuddy.host/?sharecode=XEQ2BINTOV"

    /** 读取不到 PackageInfo 时的版本号兜底（正常以 build.gradle.kts 的 versionName 为准） */
    const val FALLBACK_VERSION = "1.1.6"
}
