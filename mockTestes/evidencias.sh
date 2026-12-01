#!/usr/bin/env bash
# Roda o plano de testes do Módulo 3 (T1 a T7 e T9, e T8 com LONGO=1) e guarda as evidências.
#
# Cada teste abre o supervisório do zero (java direto, com as opções de tempo real), roda um
# cenário com os módulos falsos, tira um print da tela (se houver DISPLAY e o "import" do
# ImageMagick), fecha o supervisório e confere o log. No fim, escreve RESUMO.md.
#
# Uso, na raiz do projeto:   make evidencias            (cerca de 4 min)
#                            make evidencias LONGO=1    (mais 10 min: teste de memória)
# Saída: evidencias/AAAA-MM-DD_HHMM/ (prints, trechos de log, relatórios e RESUMO.md)
set -u
cd "$(dirname "$0")/.."
RAIZ=$(pwd)
PY=${PY:-python3}
LONGO=${LONGO:-0}
SAIDA="$RAIZ/evidencias/$(date +%Y-%m-%d_%H%M)"
mkdir -p "$SAIDA" logs
LOG="$RAIZ/logs/supervisorio-0.log"
RESUMO="$SAIDA/RESUMO.md"
APROVADOS=0
REPROVADOS=0
PID=""

print_tela() {   # print_tela <arquivo>
    if [ -n "${DISPLAY:-}" ] && command -v import >/dev/null; then
        import -window root "$SAIDA/$1" 2>/dev/null && echo "$1" || echo "-"
    else
        echo "-"
    fi
}

abrir() {   # abrir "<opções -D extras>"
    pkill -f br.ufu.sctr.Main 2>/dev/null; sleep 1
    INICIO_LOG=$( [ -f "$LOG" ] && wc -l < "$LOG" || echo 0 )
    make -s iniciar-rt EXTRA="$1" > "$SAIDA/.saida-java.txt" 2>&1 &
    for _ in $(seq 1 60); do
        "$PY" -c "import socket,sys; s=socket.socket(); s.settimeout(0.3); sys.exit(s.connect_ex(('127.0.0.1',5300)))" 2>/dev/null && break
        sleep 0.5
    done
    T0=$(date +%s.%N)
    PID=$(pgrep -f br.ufu.sctr.Main | head -1)
}

esperar_ate() {   # esperar_ate <segundos desde que a porta abriu>
    local resto
    resto=$(echo "$1 - ($(date +%s.%N) - $T0)" | bc)
    if [ "$(echo "$resto > 0" | bc)" = 1 ]; then sleep "$resto"; fi
}

fechar() {   # fechar <nome>: fecha com SIGTERM (grava o relatório final) e separa o log deste teste
    [ -n "$PID" ] && kill "$PID" 2>/dev/null
    for _ in $(seq 1 20); do pgrep -f br.ufu.sctr.Main >/dev/null || break; sleep 0.5; done
    pkill -9 -f br.ufu.sctr.Main 2>/dev/null
    tail -n +"$((INICIO_LOG + 1))" "$LOG" > "$SAIDA/$1-log.txt" 2>/dev/null
    cp logs/tempo-real.md "$SAIDA/$1-tempo-real.md" 2>/dev/null
}

ultima_metrica() {   # ultima_metrica <nome> <campo>: valor do campo na última linha METRICAS do teste
    grep "METRICAS 10s" "$SAIDA/$1-log.txt" | tail -1 | grep -o "$2=[0-9]*" | cut -d= -f2
}

resultado() {   # resultado <id> <requisitos> <descrição> <ok 0/1> <como conferiu> <print>
    if [ "$4" = 0 ]; then st="APROVADO"; APROVADOS=$((APROVADOS + 1)); else st="REPROVADO"; REPROVADOS=$((REPROVADOS + 1)); fi
    echo "| $1 | $2 | $3 | **$st** | $5 | $6 |" >> "$RESUMO"
    echo "$1 $st: $5"
}

{
    echo "# Evidências dos testes do Módulo 3"
    echo
    echo "- Data: $(date '+%d/%m/%Y %H:%M')"
    echo "- Commit: $(git rev-parse --short HEAD 2>/dev/null || echo '?')"
    echo "- Máquina: $(uname -sr), $(nproc) núcleos; $(java -version 2>&1 | grep -v Picked | head -1)"
    echo
    echo "| Teste | Requisitos | O que faz | Resultado | Como foi conferido | Print |"
    echo "|---|---|---|---|---|---|"
} > "$RESUMO"

# T1: roteiro com todos os tipos de pacote e os casos de erro.
abrir ""
"$PY" mockTestes/simulador_modulos.py > "$SAIDA/T1-saida.txt" 2>&1
esperar_ate 24
p=$(print_tela T1-roteiro.png)
esperar_ate 32
fechar T1
inv=$(ultima_metrica T1 invalidos)
erro=$(grep -c "Erro inesperado" "$SAIDA/T1-log.txt")
ok=1; [ "${inv:-0}" -ge 1 ] && [ "$erro" = 0 ] && ok=0
resultado T1 "RF01–RF06, RNF04, RNF06" "Roteiro de 22 s: medidas, seq perdido e duplicado, inválidos, curto, CEP, chave em FALHA e MANUTENCAO" $ok "inválidos contados: ${inv:-0}; erros inesperados: $erro" "$p"

# T2: 22 casos de robustez (10 deles inválidos), silêncio de 4 s e linha cortada.
abrir ""
"$PY" mockTestes/invalidos.py > "$SAIDA/T2-saida.txt" 2>&1
esperar_ate 25
p=$(print_tela T2-invalidos.png)
"$PY" -c "import socket,sys; s=socket.socket(); s.settimeout(1); sys.exit(s.connect_ex(('127.0.0.1',5300)))"; aberta=$?
esperar_ate 33
fechar T2
inv=$(ultima_metrica T2 invalidos)
esperado=$(grep -o "inválidos: [0-9]*" "$SAIDA/T2-saida.txt" | tail -1 | grep -o "[0-9]*$")
erro=$(grep -c "Erro inesperado" "$SAIDA/T2-log.txt")
fechou=$(grep -c "fechou a conexão: OK\|encerrada pelo servidor" "$SAIDA/T2-saida.txt")
ok=1; [ -n "${esperado:-}" ] && [ "${inv:-0}" -ge "$esperado" ] && [ "$erro" = 0 ] && [ "$aberta" = 0 ] && [ "$fechou" -ge 1 ] && ok=0
resultado T2 "RNF04, RF06" "22 casos de robustez numa conexão (10 inválidos), silêncio de 4 s e linha cortada" $ok "inválidos contados pelo M3: ${inv:-0} (o script enviou ${esperado:-?} que devem ser recusados); erros inesperados: $erro; conexão muda fechada: $([ "$fechou" -ge 1 ] && echo sim || echo não); porta 5300 seguiu aberta: $([ $aberta = 0 ] && echo sim || echo não)" "$p"

# T3: comandos de chave (uma responde, outra nunca responde), 104/1 do M4 e 100/11 ao MU 1.
abrir "-Dsctr.teste.comandos=1000 -Dsctr.teste.parametros=1"
timeout 14 "$PY" mockTestes/falso_m6_m1.py > "$SAIDA/T3-saida.txt" 2>&1
p=$(print_tela T3-comandos.png)
fechar T3
aceito=$(grep -c "TESTE 100/11 ao MU 1: ACEITO" "$SAIDA/T3-log.txt")
indef=$(grep -c "sem 102/11 após 3 envios" "$SAIDA/T3-log.txt")
enviados=$(grep -c "Comando .*: ABRIR chave 3\|Comando .*: FECHAR chave 3" "$SAIDA/T3-log.txt")
ok=1; [ "$aceito" -ge 1 ] && [ "$indef" -ge 1 ] && [ "$enviados" -ge 3 ] && ok=0
resultado T3 "RF07, RF08, RF09" "Chave 3 responde, chave 4 nunca responde; 104/1 do M4; 100/11 automático ao MU 1" $ok "comandos à chave 3: $enviados; chave 4 INDEFINIDA após 3 envios: $indef vez(es); 100/11 ACEITO: $aceito" "$p"

# T4: carga de tempo real por 75 s.
abrir "-Dsctr.teste.comandos=1000"
"$PY" mockTestes/carga_rt.py 75 > "$SAIDA/T4-saida.txt" 2>&1
p=$(print_tela T4-carga.png)
fechar T4
acima=$(grep "Chegada no socket" "$SAIDA/T4-tempo-real.md" | awk -F'|' '{gsub(/ /,"",$9); print $9}')
p99=$(grep "Geração (ts)" "$SAIDA/T4-tempo-real.md" | awk -F'|' '{gsub(/ /,"",$6); print $6}')
md=$(ultima_metrica T4 medidasDescartadas); ed=$(ultima_metrica T4 eventosDescartados)
desc=$(( ${md:-0} + ${ed:-0} ))
ok=1; [ "${acima:-1}" = 0 ] && [ "$desc" = 0 ] && ok=0
resultado T4 "RNF01, RNF02" "10 MUs (MU 1 a 1 ms), curto com 101/1 a cada 3 s, comando a cada 1 s, por 75 s" $ok "$(sed -n 2p "$SAIDA/T4-saida.txt" | cut -d. -f1-2); fim a fim p99 ${p99:-?} ms; acima de 200 ms: ${acima:-?}; descartes: $desc" "$p"

# T5: watchdog com o modelo travado por 3 s (aos 15 s).
abrir "-Dsctr.teste.falha=travar"
"$PY" mockTestes/carga_rt.py 22 > "$SAIDA/T5-saida.txt" 2>&1 &
CARGA=$!
esperar_ate 17
p=$(print_tela T5-dados-congelados.png)
wait "$CARGA"   # só a carga: o supervisório também está em segundo plano
fechar T5
cong=$(grep -c "DADOS CONGELADOS" "$SAIDA/T5-log.txt")
volta=$(grep -c "modelo voltou ao normal" "$SAIDA/T5-log.txt")
evd=$(ultima_metrica T5 eventosDescartados)
ok=1; [ "$cong" -ge 1 ] && [ "$volta" -ge 1 ] && [ "${evd:-0}" = 0 ] && ok=0
resultado T5 "RNF07 (watchdog), RNF08 (eventos)" "Modelo travado 3 s sob carga" $ok "faixa DADOS CONGELADOS: $([ "$cong" -ge 1 ] && echo sim || echo não); voltou ao normal: $([ "$volta" -ge 1 ] && echo sim || echo não); medidas descartadas na trava: $(ultima_metrica T5 medidasDescartadas); eventos descartados: ${evd:-0}" "$p"

# T6: watchdog com a thread do modelo morta (aos 15 s).
abrir "-Dsctr.teste.falha=morrer"
"$PY" mockTestes/carga_rt.py 22 > "$SAIDA/T6-saida.txt" 2>&1
p=$(print_tela T6-reinicio.png)
fechar T6
rein=$(grep -c "reiniciando a thread do modelo (1/" "$SAIDA/T6-log.txt")
ok=1; [ "$rein" -ge 1 ] && ok=0
resultado T6 "RNF07 (watchdog)" "Thread do modelo morre com Error" $ok "watchdog reiniciou a thread: $([ "$rein" -ge 1 ] && echo sim || echo não)" "$p"

# T7: queda e volta de todos os emissores.
abrir ""
"$PY" mockTestes/carga_rt.py 8 > "$SAIDA/T7-saida.txt" 2>&1
sleep 5
p1=$(print_tela T7a-desconectados.png)
"$PY" mockTestes/carga_rt.py 8 >> "$SAIDA/T7-saida.txt" 2>&1 &
CARGA=$!
sleep 6
p2=$(print_tela T7b-reconectados.png)
wait "$CARGA"
fechar T7
caiu=$(grep -c "Sem pacotes há 3 s\|Desconectou\|Conexão encerrada" "$SAIDA/T7-log.txt")
erro=$(grep -c "Erro inesperado" "$SAIDA/T7-log.txt")
ok=1; [ "$caiu" -ge 10 ] && [ "$erro" = 0 ] && ok=0
resultado T7 "RF06, RNF04" "13 emissores param por 5 s e voltam" $ok "conexões encerradas e detectadas: $caiu; erros inesperados: $erro" "$p1, $p2"

# T9: relatório 104/2 do Módulo 4 (v1.2), com rajada de 104/1, condição em falha, silêncio,
# 104/2 inválido e reinício do M4.
abrir "-Dsctr.teste.abaM4=true"
"$PY" mockTestes/falso_m4.py --rajada > "$SAIDA/T9-saida.txt" 2>&1 &
CARGA=$!
esperar_ate 18
p1=$(print_tela T9a-modulo4.png)
esperar_ate 22.8
p2=$(print_tela T9b-sem-relatorio.png)
wait "$CARGA"
fechar T9
prim=$(grep -c "Primeiro 104/2 do Módulo 4" "$SAIDA/T9-log.txt")
falha=$(grep -c "ATIVA -> FALHA" "$SAIDA/T9-log.txt")
atraso=$(grep -c "104/2 atrasado" "$SAIDA/T9-log.txt")
invalido=$(grep -c "104/2 de 4:1): campo 'porIED'" "$SAIDA/T9-log.txt")
rein=$(grep -c "Módulo 4 reiniciou" "$SAIDA/T9-log.txt")
incons=$(grep -c "104/2 inconsistente" "$SAIDA/T9-log.txt")
erro=$(grep -c "Erro inesperado" "$SAIDA/T9-log.txt")
evd=$(ultima_metrica T9 eventosDescartados)
ok=1; [ "$prim" -ge 1 ] && [ "$falha" -ge 1 ] && [ "$atraso" -ge 1 ] && [ "$invalido" -ge 1 ] && [ "$rein" -ge 1 ] \
    && [ "$incons" = 0 ] && [ "$erro" = 0 ] && [ "${evd:-0}" = 0 ] && ok=0
resultado T9 "RF07 (v1.2), RNF04, RNF08" "Falso M4: 104/2 a cada 500 ms, ~1.000 104/1/s por 5 s, condição pausada/em falha/removida, silêncio de 2,5 s, 104/2 inválido, reinício" $ok "relatórios aplicados: $([ "$prim" -ge 1 ] && echo sim || echo não); FALHA no log: $falha; atraso detectado: $atraso; 104/2 inválido recusado: $invalido; reinício detectado: $rein; somas inconsistentes: $incons; eventos descartados: ${evd:-0}; erros inesperados: $erro" "$p1, $p2"

# T8 (LONGO=1): memória sob carga por 10 min.
if [ "$LONGO" = 1 ]; then
    abrir ""
    "$PY" mockTestes/carga_rt.py 600 > "$SAIDA/T8-saida.txt" 2>&1
    p=$(print_tela T8-memoria.png)
    fechar T8
    grep "METRICAS 10s" "$SAIDA/T8-log.txt" | grep -o "memoria=[0-9]*" | cut -d= -f2 > "$SAIDA/T8-memoria-MB.txt"
    n=$(wc -l < "$SAIDA/T8-memoria-MB.txt")
    meio=$((n / 2))
    max1=$(head -n "$meio" "$SAIDA/T8-memoria-MB.txt" | sort -n | tail -1)
    max2=$(tail -n +"$((meio + 1))" "$SAIDA/T8-memoria-MB.txt" | sort -n | tail -1)
    ok=1; [ -n "$max2" ] && [ "$max2" -le 512 ] && [ "$max2" -le $(( ${max1:-0} * 12 / 10 + 16 )) ] && ok=0
    resultado T8 "RNF03" "Carga de 10 min; memória usada a cada 10 s" $ok "pico de memória na 1ª metade: ${max1:-?} MB; na 2ª metade: ${max2:-?} MB (heap fixo de 512 MB; $n amostras em T8-memoria-MB.txt)" "$p"
fi

{
    echo
    echo "**$APROVADOS aprovados, $REPROVADOS reprovados.** Os trechos de log de cada teste estão em Tn-log.txt e a saída dos módulos falsos em Tn-saida.txt."
} >> "$RESUMO"
rm -f "$SAIDA/.saida-java.txt"
echo
echo "Resumo: $RESUMO ($APROVADOS aprovados, $REPROVADOS reprovados)"
[ "$REPROVADOS" = 0 ]
