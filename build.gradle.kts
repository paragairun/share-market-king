buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-serialization:2.2.20")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
