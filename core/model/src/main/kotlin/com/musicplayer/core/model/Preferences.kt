package com.musicplayer.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Layouts do player no MVP (seção 17). */
enum class PlayerLayout { CLASSIC, IMMERSIVE }

enum class SongSort { TITLE, ARTIST, RECENTLY_ADDED, DURATION }

/** O que acontece ao agitar o celular com música tocando. */
enum class ShakeAction { OFF, NEXT, PREVIOUS }

/** Motor de equalização em avaliação na prova técnica da F1 (seção 14). */
enum class EqEngineType { OFF, AUDIOFX, CUSTOM }

enum class Distribution { PLAY, APK }
