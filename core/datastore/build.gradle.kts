plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.musicplayer.core.datastore"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(libs.datastore)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.datastore.core)
    testImplementation(libs.turbine)
}
