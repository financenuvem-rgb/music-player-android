plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.hilt)
}

android {
    namespace = "com.musicplayer.core.audio"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.datastore)
    api(libs.media3.common)
    implementation(libs.kotlinx.coroutines.android)
}
