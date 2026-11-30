# Medição de tempo real do Módulo 3 (TR-03): carga + eventos + comandos, por DUR segundos.
#  - 10 MUs, cada um na sua conexão com a 5300: MU 1 em modo evento (99/2 a cada 1 ms),
#    MUs 2 a 10 em modo normal (99/1 a cada 100 ms);
#  - Módulo 2: 101/1 do MU 1 a cada 3 s (com tsMedida = ts da última medida do MU 1) e 101/2 1 s depois;
#  - Módulo 6: chave 3 manda 102/1 a cada 1 s e escuta a 5600; responde cada 102/10 com 102/11
#    (mesmo idComando não é executado duas vezes);
#  - Módulo 5a: um 103/2 no início.
# Abra antes: make iniciar-rt EXTRA=-Dsctr.teste.comandos=1000  (comandos automáticos a cada 1 s)
# Uso: python3 carga_rt.py [segundos] [host]
import json, socket, sys, threading, time

DURACAO = float(sys.argv[1]) if len(sys.argv) > 1 else 60
HOST = sys.argv[2] if len(sys.argv) > 2 else "localhost"
FIM = time.time() + DURACAO
enviados = {}
ultimo_ts_mu1 = [0]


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
    while time.time() < FIM:
        n = e.seq
        p = e.enviar(tipo, idMU=id_mu, idAtivo="ALIM-%02d" % id_mu, modo="EVENTO" if tipo == "99/2" else "NORMAL",
                     janelaMs=17 if tipo == "99/2" else 100, nPontos=64,
                     ia=(180.0 if tipo == "99/2" and n % 2000 < 200 else 10 + n % 50), ib=12.0, ic=11.5)
        if id_mu == 1:
            ultimo_ts_mu1[0] = p["ts"]
        proximo += periodo_s
        espera = proximo - time.perf_counter()
        if espera > 0:
            time.sleep(espera)


def protecao():
    e = Emissor("2", 1)
    n = 0
    while time.time() < FIM:
        time.sleep(1)
        e.enviar("1/1", intervaloMs=1000)
        n += 1
        if n % 3 == 0:
            id_ev = "M2-%06d" % n
            e.enviar("101/1", idEvento=id_ev, idMU=1, idAtivo="ALIM-01", funcao="50", fases=["A"],
                     correnteA=180.2, pickupA=100, tsMedida=ultimo_ts_mu1[0])
            threading.Timer(1.0, lambda i=id_ev: e.enviar("101/2", idEvento=i, idMU=1, idAtivo="ALIM-01")).start()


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
for t in threads:
    t.daemon = True
    t.start()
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
