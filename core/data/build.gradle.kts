plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.hilt)
}

android {
    namespace = "com.musicplayer.core.data"
}

dependencies {
    api(projects.core.model)
    api(projects.core.common)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.mediastore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.inspector)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:${libs.versions.coroutines.get()}")

    testImplementation(projects.core.testing)
}
