plugins {
    alias(libs.plugins.mp.android.library)
    alias(libs.plugins.mp.android.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.musicplayer.core.database"
    // Esquemas exportados entram como assets dos testes instrumentados (MigrationTestHelper).
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(libs.room.runtime)
    testImplementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    androidTestImplementation(libs.room.testing)
}
