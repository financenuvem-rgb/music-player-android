# Roteiro de medições no R1 — Redmi Note 15 Pro 5G

Objetivo: obter, no aparelho real, os dados da F1 que não podem ser medidos no CI. Todos os resultados vão para `docs/relatorios/resultados-R1.csv` (modelo abaixo). **Nada aqui foi medido ainda: todos os itens estão pendentes.**

Referências: seção 36 do documento mestre (metodologia, critérios e metas) e `docs/relatorios/prova-eq.md`.

## 0. Preparação (uma vez)
1. No PC: Android Platform Tools (`adb`) e `ffmpeg` instalados. No R1: Opções do desenvolvedor → Depuração USB ligada.
2. Baixar o APK de medição: GitHub → Actions → execução verde mais recente → artefato **apks** → `app-play-medicao.apk` (build igual à release, com R8, assinada com chave de teste). Instalar: `adb install -r app-play-medicao.apk`.
3. Registrar o aparelho: `tools/medir-r1.sh info` (modelo, versão do Android/HyperOS, armazenamento, efeitos de áudio ativos).
4. Condições de toda medição (seção 36): bateria > 50%, sem economia de energia, brilho fixo, reiniciar e esperar 5 min, nenhum outro app aberto, temperatura ambiente. Biblioteca no armazenamento interno.

## 1. Biblioteca de teste
1. Gerar no PC: `tools/gerar-biblioteca-teste.sh 10000 ./bib-10k` (repetir com 1000 e 20000 quando for medir essas metas).
2. Copiar: `adb push ./bib-10k /sdcard/Music/MPBench/`.
3. Pedir ao sistema para indexar: `adb shell content call --method scan_volume --uri content://media --arg external_primary` e conferir com `tools/medir-r1.sh contar` até o número estabilizar.

## 2. Indexação e busca (meta: 10 mil faixas em até 15 s; busca p90 ≤ 100 ms)
1. Abrir o app, conceder a permissão de áudio.
2. Tocar **Indexar agora** 10 vezes, esperando terminar cada uma.
3. Tocar **Medir busca (100 consultas)** 3 vezes.
4. `tools/medir-r1.sh logs` → linhas `index ... scanMs= writeMs=` (somar os dois = tempo de indexação) e `search_benchmark ... p50= p90=`.
5. Registrar mediana e p90 da indexação e o p90 da busca. Critério obrigatório: 20 mil faixas indexadas e navegáveis **sem ANR nem falha**.
6. Nova música sem reiniciar: com o app aberto, copiar 1 arquivo novo para `/sdcard/Music/MPBench/` e confirmar que o contador aumenta em até ~5 s.

## 3. Serviço de reprodução (critérios obrigatórios do player)
1. Buscar "Faixa", tocar um resultado; conferir **notificação de mídia** e **controles na tela bloqueada** (título, play/pause, próxima/anterior).
2. Fechar o app pela lista de recentes com a música tocando: deve continuar.
3. Desconectar fone com fio / Bluetooth: deve pausar.
4. Receber uma ligação: deve pausar e voltar depois.
5. **2 h com a tela apagada e Bluetooth conectado**, EQ desligado: `tools/medir-r1.sh bateria-ini` antes; no fim `tools/medir-r1.sh bateria-fim` e `tools/medir-r1.sh logs`. Critério: nenhuma linha `audio_underrun` e nenhuma interrupção.
6. Repetir o item 5 com o player do sistema (mesma playlist, mesmo volume) para a comparação de bateria (meta: até 20% acima).

## 4. Prova do equalizador (decide audiofx × EQ próprio)
Em cada passo, anotar no CSV.
1. **Efeitos do aparelho:** anotar a linha "Efeitos declarados pelo aparelho" da tela e se os efeitos de áudio do HyperOS (Dolby/“Efeitos de som”) estão ligados.
2. **Opção A (audiofx):** selecionar *A · audiofx*. Anotar número de bandas, frequências e faixa em dB. Para cada preset, conferir se "Aplicado" = "Lido do efeito".
3. **Opção B (EQ próprio):** selecionar *B · EQ próprio*. Anotar o % de CPU exibido durante a reprodução. Tocar **Medir custo do EQ próprio** 10 vezes e registrar o fator de tempo real (linha `eq_benchmark`).
4. **Escuta (fone com fio e fone Bluetooth):** com música real, trocar de preset 10 vezes em cada opção e ligar/desligar 10 vezes. Registrar se houve estalo, falha ou pausa (critério: nenhum perceptível). Conferir se "Graves" e "Vocal" soam diferentes de "Plano" nas duas opções.
5. **Conflito com efeitos do fabricante:** repetir o passo 4 com os efeitos do HyperOS ligados e desligados. Registrar se a opção A deixa de ter efeito ou se algo soma em excesso (distorção).
6. **Bateria:** repetir o item 3.5 (2 h) com EQ A ligado e com EQ B ligado (preset Rock).
7. **Carro (Kwid, Media Evolution 3.031.01) via Bluetooth:** tocar com EQ A e depois B, trocar presets e registrar se a mudança é audível e se há cortes. (Android Auto ainda não está habilitado no app; fica para a F4.)

## 5. Registro (modelo de `resultados-R1.csv`)
```
data,aparelho,android,hyperos,versao_app,item,execucao,valor,unidade,observacao
2026-12-01,Redmi Note 15 Pro 5G,16,OS3.x,0.1.0-f1,indexacao_10k,1,,ms,
```

## Pendências fora do R1
- R2 a R5: aparelhos não disponíveis. Não há medição nem modelo definido.
- Kwid via Android Auto: depende da F4.
