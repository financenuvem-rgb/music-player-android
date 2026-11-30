plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.compose)
}

android {
    namespace = "com.musicplayer.core.designsystem"
}

dependencies {
    api(projects.core.model)
    api(platform(libs.compose.bom))
    api(libs.compose.material3)
    api(libs.compose.ui.graphics)
}
