# Falso Módulo 6 (chaves 3 e 4), falso Módulo 1 (MU 1) e falso Módulo 4, para testar as etapas 9 a 14.
# - Chave 3 responde todo 102/10 com 102/11 EXECUTADO. ABRIR do operador -> modo MANUTENCAO.
# - Chave 4 nunca responde (para ver os 3 envios e a chave INDEFINIDA).
# - MU 1 responde todo 100/11 com 100/12 aceito.
# - Manda um 104/1 do Módulo 4 no início.
# Uso: rode o supervisório, clique Iniciar e depois: python3 falso_m6_m1.py  (Ctrl+C para sair)
import json, socket, threading, time

HOST = "localhost"
seqs = {}
trava = threading.Lock()


def pacote(modulo, id_origem, tipo, **corpo):
    with trava:
        seqs[(modulo, id_origem)] = seqs.get((modulo, id_origem), 0) + 1
        seq = seqs[(modulo, id_origem)]
    p = {"tipo": tipo, "versao": 1, "modulo": modulo, "idOrigem": id_origem, "seq": seq,
         "ts": int(time.time() * 1000)}
    p.update(corpo)
    return p


def enviar(sock, p):
    with trava:
        sock.sendall((json.dumps(p) + "\n").encode())


# Conexões com a 5300 (uma por emissor, como no contrato)
para_5300 = {}
for nome in ("chave3", "chave4", "mu1", "m4"):
    while True:  # espera o supervisório abrir a porta (botão Iniciar)
        try:
            s = socket.create_connection((HOST, 5300))
            break
        except ConnectionRefusedError:
            time.sleep(0.5)
    s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    para_5300[nome] = s

estado = {3: ["FECHADA", "NORMAL"], 4: ["FECHADA", "NORMAL"]}


def estado_chaves():
    for ch in (3, 4):
        enviar(para_5300["chave%d" % ch], pacote("6", ch, "102/1", idChave=ch, idAtivo="ALIM-%02d" % ch,
                                                 idMU=ch, estado=estado[ch][0], modo=estado[ch][1]))


def periodico():
    n = 0
    while True:
        estado_chaves()  # 102/1 a cada 1 s (também serve de sinal de vida)
        enviar(para_5300["mu1"], pacote("1", 1, "99/1", idMU=1, ia=10 + n % 5, ib=11.0, ic=12.0))
        enviar(para_5300["m4"], pacote("4", 1, "1/1", intervaloMs=1000))
        n += 1
        time.sleep(1)


def servir(porta, tratar):
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((HOST, porta))
    srv.listen()
    while True:
        c, _ = srv.accept()
        threading.Thread(target=tratar, args=(c,), daemon=True).start()


ja_executados = {}


def tratar_m6(conexao):
    for linha in conexao.makefile(encoding="utf-8"):
        p = json.loads(linha)
        if p["tipo"] != "102/10":
            continue
        ch, id_cmd = p["idChave"], p["idComando"]
        print(f"M6: 102/10 {p['acao']} chave {ch} idComando {id_cmd} seq {p['seq']}", flush=True)
        if ch != 3:
            continue  # chave 4 não responde
        if id_cmd not in ja_executados:  # o mesmo idComando não é executado duas vezes
            novo = "ABERTA" if p["acao"] == "ABRIR" else "FECHADA"
            res = "JA_NO_ESTADO" if estado[3][0] == novo else "EXECUTADO"
            estado[3] = [novo, "MANUTENCAO" if novo == "ABERTA" and p["origemComando"] == "OPERADOR" else "NORMAL"]
            ja_executados[id_cmd] = res
        time.sleep(0.01)
        enviar(para_5300["chave3"], pacote("6", 3, "102/11", idComando=id_cmd, idChave=3,
                                           resultado=ja_executados[id_cmd], estado=estado[3][0],
                                           modo=estado[3][1], tsExecucao=int(time.time() * 1000)))


def tratar_m1(conexao):
    for linha in conexao.makefile(encoding="utf-8"):
        p = json.loads(linha)
        if p["tipo"] == "100/11":
            print(f"M1: 100/11 {p['parametro']}={p['valor']} idRequisicao {p['idRequisicao']}", flush=True)
            enviar(para_5300["mu1"], pacote("1", 1, "100/12", idRequisicao=p["idRequisicao"], idMU=1, aceito=True))


enviar(para_5300["m4"], pacote("4", 1, "104/1", idCondicao=7, descricao="ia > 15 && idMU == 3",
                               tipoDisparo="99/2", moduloDisparo="1", idOrigemDisparo=3, seqDisparo=4530))
threading.Thread(target=servir, args=(5600, tratar_m6), daemon=True).start()
threading.Thread(target=servir, args=(5100, tratar_m1), daemon=True).start()
threading.Thread(target=periodico, daemon=True).start()
print("Falsos M6/M1/M4 rodando. Ctrl+C para sair.", flush=True)
try:
    while True:
        time.sleep(1)
except KeyboardInterrupt:
    pass
