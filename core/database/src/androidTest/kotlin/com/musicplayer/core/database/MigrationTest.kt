package com.musicplayer.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Testes de migração (seção 29: "DAOs e todas as migrações").
 * Na v1 validam que o esquema exportado é o que o código gera e que a cadeia de migrações
 * abre o banco atual. A cada nova versão, acrescentar um teste N→N+1 com dados reais.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MusicDatabase::class.java,
    )

    @Test
    fun v1_createdFromExportedSchema_matchesEntities() {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO excluded_folder (volume, relativePath, addedAt) VALUES ('external_primary', 'WhatsApp/Media/', 1)")
            close()
        }
        // Valida o esquema do arquivo 1.json contra as entidades atuais (falha se alguém mudar
        // uma entidade sem subir a versão e exportar o esquema).
        helper.runMigrationsAndValidate(dbName, MusicDatabase.VERSION, true, *DatabaseMigrations.ALL).close()
    }

    @Test
    fun allMigrations_openLatestWithRoom_preservingUserData() = runTest {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO excluded_folder (volume, relativePath, addedAt) VALUES ('external_primary', 'Ringtones/', 2)")
            close()
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, MusicDatabase::class.java, dbName)
            .addMigrations(*DatabaseMigrations.ALL)
            .build()
        try {
            val excluded = db.libraryDao().excludedFolders()
            assertThat(excluded.map { it.relativePath }).contains("Ringtones/")
        } finally {
            db.close()
        }
    }
}
