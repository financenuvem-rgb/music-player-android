plugins {
    alias(libs.plugins.mp.android.library)
}

android {
    namespace = "com.musicplayer.core.billing"
}

dependencies {
    api(projects.core.common)
}
