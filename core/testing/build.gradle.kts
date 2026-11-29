plugins {
    alias(libs.plugins.mp.android.library)
}

android {
    namespace = "com.musicplayer.core.testing"
}

dependencies {
    api(projects.core.model)
    api(libs.junit)
    api(libs.kotlinx.coroutines.test)
    api(libs.truth)
}
