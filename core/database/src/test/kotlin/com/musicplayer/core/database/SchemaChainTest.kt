package com.musicplayer.core.database

import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * Guarda da cadeia de migrações (roda na JVM, sem aparelho): para cada versão 1..VERSION deve existir
 * um esquema exportado e, para cada passo N→N+1, uma migração registrada.
 */
class SchemaChainTest {
    private val schemaDir = File("schemas/${MusicDatabase::class.java.name}")

    @Test fun everyVersionHasExportedSchema() {
        (1..MusicDatabase.VERSION).forEach { v ->
            assertWithMessage("esquema %s.json ausente em %s", v, schemaDir.absolutePath)
                .that(File(schemaDir, "$v.json").exists()).isTrue()
        }
    }

    @Test fun everyStepHasMigration() {
        val steps = DatabaseMigrations.ALL.map { it.startVersion to it.endVersion }.toSet()
        (1 until MusicDatabase.VERSION).forEach { v ->
            assertWithMessage("migração %s→%s ausente", v, v + 1).that(steps).contains(v to v + 1)
        }
    }
}
