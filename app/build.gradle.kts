plugins {
    alias(libs.plugins.mp.android.application)
    alias(libs.plugins.mp.android.compose)
    alias(libs.plugins.mp.android.hilt)
}

android {
    // Nome e marca ainda pendentes (documento mestre): namespace e applicationId provisórios.
    namespace = "com.musicplayer.app"

    defaultConfig {
        applicationId = "com.musicplayer.app"
        versionCode = 20
        versionName = "0.5.0-f4"
        testInstrumentationRunner = "com.musicplayer.app.HiltTestRunner"
    }

    // Variantes de distribuição (seção 24): mesma chave e mesmo applicationId, Premium atrás de interface.
    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"PLAY\"")
        }
        create("apk") {
            dimension = "distribution"
            versionNameSuffix = "-apk"
            buildConfigField("String", "DISTRIBUTION", "\"APK\"")
        }
    }

    // Chave só de teste, pública de propósito: sem ela cada compilação no CI sai com uma chave nova e o APK
    // não instala por cima do anterior. A versão da loja usará uma chave própria, fora do repositório.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Igual à release (R8, sem depuração), assinada com a chave de debug só para instalar no R1 e medir.
        create("medicao") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*.md")
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.data)
    implementation(projects.core.datastore)
    implementation(projects.core.database)
    implementation(projects.core.mediastore)
    implementation(projects.core.audio)
    implementation(projects.core.playback)
    implementation(projects.core.billing)

    implementation(libs.media3.transformer)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:${libs.versions.coroutines.get()}")
}
