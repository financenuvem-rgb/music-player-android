plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.hilt)
}

android {
    namespace = "com.musicplayer.core.playback"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.data)
    implementation(projects.core.datastore)
    implementation(projects.core.mediastore)
    implementation(projects.core.audio)
    api(libs.media3.exoplayer)
    api(libs.media3.session)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:${libs.versions.coroutines.get()}")
}
