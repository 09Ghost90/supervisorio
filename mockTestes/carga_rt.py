# Medição de tempo real do Módulo 3 (TR-03): carga + eventos + comandos, por DUR segundos.
#  - 10 MUs, cada um na sua conexão com a 5300: MU 1 em modo evento (99/2 a cada 1 ms),
#    MUs 2 a 10 em modo normal (99/1 a cada 100 ms);
#  - MU 1 simula um curto de 180 A por 200 ms a cada 3 s (3.000 amostras), o 1º em t = 1 s; fora dele, dente de serra de 10 a 59 A;
#  - Módulo 2: 101/1 a cada curto, 5 ms depois da primeira amostra acima do pickup (tsMedida = ts dessa amostra),
#    e 101/2 quando a corrente volta para baixo do pickup; heartbeat 1/1 a cada 1 s;
#  - Módulo 6: chave 3 manda 102/1 a cada 1 s e escuta a 5600; responde cada 102/10 com 102/11
#    (mesmo idComando não é executado duas vezes);
#  - Módulo 5a: um 103/2 no início.
# Abra antes: make iniciar-rt EXTRA=-Dsctr.teste.comandos=1000  (comandos automáticos a cada 1 s)
# Uso: python3 carga_rt.py [segundos] [host]
import json, queue, socket, sys, threading, time

DURACAO = float(sys.argv[1]) if len(sys.argv) > 1 else 60
HOST = sys.argv[2] if len(sys.argv) > 2 else "localhost"
FIM = time.time() + DURACAO
enviados = {}
faltas = queue.Queue()   # ("inicio" | "fim", ts) do MU 1 para o falso Módulo 2
PERIODO_FALTA = 3000     # amostras entre o início de dois curtos (3 s a 1 ms)
DURACAO_FALTA = 200      # amostras em curto (200 ms)
PICKUP_A = 100.0
ATRASO_FALTA = 1000      # 1º curto só 1 s depois da partida, com o falso M2 já conectado
DETECCAO_M2_S = 0.005    # tempo que o falso M2 leva para decidir o trip


def agora_ms():
    return int(time.time() * 1000)


def conectar():
    while True:
        try:
            s = socket.create_connection((HOST, 5300))
            s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            return s
        except OSError:
            time.sleep(0.5)


class Emissor:
    def __init__(self, modulo, id_origem):
        self.modulo, self.id_origem, self.seq = modulo, id_origem, 0
        self.sock = conectar()
        self.trava = threading.Lock()

    def enviar(self, tipo, **corpo):
        with self.trava:
            self.seq += 1
            p = {"tipo": tipo, "versao": 1, "modulo": self.modulo, "idOrigem": self.id_origem,
                 "seq": self.seq, "ts": agora_ms()}
            p.update(corpo)
            self.sock.sendall((json.dumps(p) + "\n").encode())
            chave = self.modulo + ":" + str(self.id_origem)
            enviados[chave] = enviados.get(chave, 0) + 1
            return p


def mu(id_mu, periodo_s, tipo):
    e = Emissor("1", id_mu)
    proximo = time.perf_counter()
    em_falta_antes = False
    while time.time() < FIM:
        n = e.seq
        em_falta = tipo == "99/2" and n >= ATRASO_FALTA and (n - ATRASO_FALTA) % PERIODO_FALTA < DURACAO_FALTA
        p = e.enviar(tipo, idMU=id_mu, idAtivo="ALIM-%02d" % id_mu, modo="EVENTO" if tipo == "99/2" else "NORMAL",
                     janelaMs=17 if tipo == "99/2" else 100, nPontos=64,
                     ia=(180.0 if em_falta else 10 + n % 50), ib=12.0, ic=11.5)
        if em_falta != em_falta_antes:
            # 1ª amostra acima do pickup (início) ou 1ª abaixo (fim): é o que o M2 real veria.
            faltas.put(("inicio" if em_falta else "fim", p["ts"]))
            em_falta_antes = em_falta
        proximo += periodo_s
        espera = proximo - time.perf_counter()
        if espera > 0:
            time.sleep(espera)


def protecao():
    e = Emissor("2", 1)

    def batimento():
        while time.time() < FIM:
            time.sleep(1)
            e.enviar("1/1", intervaloMs=1000)

    threading.Thread(target=batimento, daemon=True).start()
    n, ativo = 0, None
    while time.time() < FIM:
        try:
            marco, ts = faltas.get(timeout=0.5)
        except queue.Empty:
            continue
        if marco == "inicio":
            time.sleep(DETECCAO_M2_S)
            n += 1
            ativo = "M2-%06d" % n
            e.enviar("101/1", idEvento=ativo, idMU=1, idAtivo="ALIM-01", funcao="50", fases=["A"],
                     correnteA=180.0, pickupA=PICKUP_A, tsMedida=ts)
        elif ativo is not None:
            e.enviar("101/2", idEvento=ativo, idMU=1, idAtivo="ALIM-01")
            ativo = None


estado = {"estado": "FECHADA", "modo": "NORMAL"}


def chave3():
    e = Emissor("6", 3)
    executados = {}

    def responder(conexao):
        for linha in conexao.makefile(encoding="utf-8"):
            p = json.loads(linha)
            if p.get("tipo") != "102/10":
                continue
            idc = p["idComando"]
            if idc not in executados:
                novo = "ABERTA" if p["acao"] == "ABRIR" else "FECHADA"
                executados[idc] = "JA_NO_ESTADO" if estado["estado"] == novo else "EXECUTADO"
                estado["estado"] = novo
                estado["modo"] = "MANUTENCAO" if novo == "ABERTA" and p["origemComando"] == "OPERADOR" else "NORMAL"
            time.sleep(0.002)  # "aciona o relé"
            e.enviar("102/11", idComando=idc, idChave=3, resultado=executados[idc], estado=estado["estado"],
                     modo=estado["modo"], tsExecucao=agora_ms())

    def servir():
        srv = socket.socket()
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind(("0.0.0.0", 5600))
        srv.listen()
        while True:
            c, _ = srv.accept()
            c.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            threading.Thread(target=responder, args=(c,), daemon=True).start()

    threading.Thread(target=servir, daemon=True).start()
    while time.time() < FIM:
        e.enviar("102/1", idChave=3, idAtivo="ALIM-03", idMU=3, estado=estado["estado"], modo=estado["modo"])
        time.sleep(1)


def cep():
    e = Emissor("5a", 1)
    e.enviar("103/2", idAlarme="5a-1", regra="R1_QUEDA_AGRUPADA", codigoEvento=1, quantidadeEventos=120,
             casasAfetadas=[1, 2, 3], quadra="Q-112", latCentro=-18.9186, lonCentro=-48.2772, raioM=120,
             tsInicio=agora_ms(), tsFim=agora_ms())
    while time.time() < FIM:
        time.sleep(1)
        e.enviar("1/1", intervaloMs=1000)


threads = [threading.Thread(target=mu, args=(1, 0.001, "99/2"))]
threads += [threading.Thread(target=mu, args=(i, 0.1, "99/1")) for i in range(2, 11)]
threads += [threading.Thread(target=f) for f in (protecao, chave3, cep)]
inicio = time.time()
for i, t in enumerate(threads):
    t.daemon = True
    t.start()
    if i == 0:
        time.sleep(0.3)   # MU 1 conecta primeiro, então é o MU que a tela já abre selecionado
print(f"Teste de tempo real por {DURACAO:.0f} s (Ctrl+C para parar antes)...", flush=True)
try:
    while time.time() < FIM:
        time.sleep(1)
except KeyboardInterrupt:
    pass
dur = time.time() - inicio
total = sum(enviados.values())
print(f"{total} pacotes em {dur:.1f} s ({total / dur:.0f}/s). MU 1 enviou {enviados.get('1:1', 0)}.")
print("Relatório do supervisório: logs/tempo-real.md (atualizado a cada 10 s e ao fechar).")
