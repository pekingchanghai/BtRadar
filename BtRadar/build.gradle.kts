// Top-level build file
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.wrapper {
    gradleVersion = "9.6.1"
    distributionType = Wrapper.DistributionType.BIN
    // 本机到 services.gradle.org 的重定向不可达，跳过 URL 校验
    validateDistributionUrl = false
}
