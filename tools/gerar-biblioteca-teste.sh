#!/usr/bin/env bash
# Gera a biblioteca padronizada de teste (seção 36): N faixas MP3 de 31 s com tags distintas.
# Uso: tools/gerar-biblioteca-teste.sh 10000 ./biblioteca-10k
# Requer ffmpeg. Tamanho aproximado: 125 KB por faixa (10 mil ≈ 1,2 GB).
# Os arquivos são sintéticos (tom baixo); nunca use a biblioteca pessoal para medir.
set -euo pipefail
N=${1:?quantidade}; OUT=${2:?pasta de saída}
mkdir -p "$OUT"
BASE="$OUT/.base.mp3"
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=220:duration=31" -ac 1 -ar 22050 -b:a 32k "$BASE"
GENEROS=(MPB Samba Rock Pop Forró Sertanejo Jazz Clássica Eletrônica Reggae)
for i in $(seq 1 "$N"); do
  art=$(( i % 300 )); alb=$(( i % 1500 )); gen=${GENEROS[$(( i % 10 ))]}
  dir="$OUT/Artista $art/Álbum $alb"; mkdir -p "$dir"
  ffmpeg -loglevel error -y -i "$BASE" -c copy \
    -metadata title="Faixa $i Canção" -metadata artist="Artista $art" -metadata album_artist="Artista $art" \
    -metadata album="Álbum $alb" -metadata genre="$gen" -metadata track="$(( i % 20 + 1 ))" -metadata date="$(( 1970 + i % 55 ))" \
    "$dir/$(printf '%05d' "$i") Faixa $i.mp3"
done
rm -f "$BASE"
echo "Gerado: $N faixas em $OUT"
