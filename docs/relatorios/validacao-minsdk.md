# Validação do minSdk (F1)

**Data da coleta:** 29/11/2026 · **Decisão em avaliação:** minSdk 26 (Android 8.0), provisório no documento mestre.

## 1. Dados de mercado (verificáveis)

### 1.1 Google — distribuição de versões (Android Studio)
Fonte: `https://dl.google.com/android/studio/metadata/distributions.json` (dados exibidos no assistente "New Project" do Android Studio, coletados pelo Google a partir de aparelhos com acesso à Play). Baixado no CI em 29/11/2026 (job `probe/minsdk`).

| API | Versão | Participação |
|---|---|---|
| 22–25 | 5.1 a 7.1 | 0,9% |
| 26 | 8.0 | 0,5% |
| 27 | 8.1 | 1,5% |
| 28 | 9 | 3,1% |
| 29 | 10 | 5,7% |
| 30 | 11 | 10,5% |
| 31–32 | 12 | 9,6% |
| 33 | 13 | 11,8% |
| 34 | 14 | 15,3% |
| 35 | 15 | 14,7% |
| 36 | 16 | 25,4% |
| 37 | 17 | 0,9% |

Alcance por minSdk (soma das versões ≥ minSdk): **26 → 99,1%** · 28 → 97,1% · 29 → 94,0% · 31 → 77,8%.

### 1.2 StatCounter — Brasil, celulares (tráfego web)
Fonte: `gs.statcounter.com`, "Android Version Market Share Brazil", mensal, exportação CSV, nov/2025 a nov/2026.

Novembro/2026: Android 16 30,5% · 15 20,6% · 14 11,6% · 13 10,8% · 17 8,2% · 12 5,7% (+12L 2,5%) · 11 5,0% · 10 2,3% · 9 1,2% · **8.0/8.1 0,9%** · **< 8.0 0,6%** · outros 0,05%.

Alcance no Brasil por minSdk: **26 → ~99,3%** · 28 → ~98,4% · 29 → ~97,2%.

> Ressalva: StatCounter mede tráfego web, não instalações; a série tem anomalias (ex.: maio–junho/2026 com Oreo acima de 9%, que some no mês seguinte). Use como tendência, não como número exato.

### 1.3 StatCounter — mundo (novembro/2026)
< Android 8.0: ~0,7% · 8.0/8.1: ~1,0% · 9: 1,3%.

## 2. Viabilidade técnica com as versões atuais

| Item | Resultado |
|---|---|
| Dependências (AGP 9.5.3, Compose BOM 2026.11.01, Media3 1.11.1, Room 2.8.5, DataStore 1.2.1, Hilt 2.60.1) | Build com minSdk 26 aceita pelo verificador de metadados AAR e pela mesclagem de manifesto: nenhuma dependência exige minSdk acima de 26 (CI, job "Build") |
| Execução real no Android 8.0 | Testes instrumentados no emulador **API 26** no CI (banco, migração, indexação MediaStore, serviço de mídia, EQ) |
| Requisito da Play para targetSdk | A partir de 31/08/2026, apps novos e atualizações precisam de targetSdk 36. Projeto: targetSdk 36, compileSdk 37.1 |
| Diferenças que o código já trata | Android 8–9: caminho relativo derivado da coluna DATA; Android 11+: colunas extras (artista do álbum, gênero, disco, bitrate) e geração do MediaStore para indexação incremental; Android 13+: READ_MEDIA_AUDIO |

## 3. Custo de manter o 26
- Ramificações de código pequenas e já cobertas por teste (seção 2).
- Testes em aparelho de entrada (R4: Android 8–10, até 3 GB) continuam obrigatórios pela seção 36; **R4 ainda não definido**.
- Subir para 28 ou 29 eliminaria só a derivação de caminho do Android 8–9 e cortaria 1–3% do público brasileiro.

## 4. Recomendação
**Manter minSdk 26 como definitivo**, com uma condição: confirmar estabilidade no R4 (Android 8–10) quando o aparelho estiver disponível. Se o R4 revelar falha estrutural do Android 8 (ex.: serviço de mídia morto pelo sistema de forma recorrente), reavaliar para 28 com novos dados.

Pendente: nenhum dado de aparelho físico com Android 8–10 (R4 indisponível).
