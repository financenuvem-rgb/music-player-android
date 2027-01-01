package com.musicplayer.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Serializador JSON versionado. Ao ler: aplica as migrações a partir do `schemaVersion` gravado,
 * ignora chaves desconhecidas (downgrade) e completa campos ausentes com o padrão.
 * Arquivo ilegível vira [CorruptionException], tratado no DataStore com retorno ao padrão.
 */
class UserPreferencesSerializer(
    private val migrations: PreferencesMigrations = PreferencesMigrations.DEFAULT,
) : Serializer<UserPreferences> {

    override val defaultValue: UserPreferences = UserPreferences()

    override suspend fun readFrom(input: InputStream): UserPreferences {
        val text = input.readBytes().decodeToString()
        if (text.isBlank()) return defaultValue
        try {
            val raw = json.parseToJsonElement(text).jsonObject
            val version = raw["schemaVersion"]?.jsonPrimitive?.int ?: 1
            val migrated = migrations.migrate(raw, from = version, to = UserPreferences.CURRENT_SCHEMA)
            return json.decodeFromJsonElement(UserPreferences.serializer(), migrated)
                .copy(schemaVersion = UserPreferences.CURRENT_SCHEMA)
        } catch (e: SerializationException) {
            throw CorruptionException("Preferências ilegíveis", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("Preferências inválidas", e)
        }
    }

    override suspend fun writeTo(t: UserPreferences, output: OutputStream) {
        output.write(json.encodeToString(UserPreferences.serializer(), t).encodeToByteArray())
    }

    companion object {
        internal val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
            explicitNulls = false
        }
    }
}

/** Passos de migração do JSON de preferências: chave = versão de origem. */
class PreferencesMigrations(private val steps: Map<Int, (JsonObject) -> JsonObject>) {
    fun migrate(raw: JsonObject, from: Int, to: Int): JsonObject {
        var current = raw
        for (v in from until to) {
            val step = steps[v] ?: throw IllegalArgumentException("Sem migração de preferências $v→${v + 1}")
            current = step(current)
        }
        return current
    }

    companion object {
        /** 1→2 (F2): só campos novos com padrão (layout do player, ordenação, grade de álbuns). */
        /** 2→3: só o campo novo de agitar para trocar, com padrão desligado. */
        /** 3→4: só o campo novo da busca de letras, com padrão ligado. */
        val DEFAULT = PreferencesMigrations(mapOf(1 to { it }, 2 to { it }, 3 to { it }))
    }
}
