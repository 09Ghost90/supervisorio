# Teste de carga (etapa 12, RNF02): 10 MUs, cada um na sua conexão com a porta 5300.
# MU 1 em modo evento (99/2 a cada 1 ms); os outros 9 em modo normal (99/1 a cada 100 ms).
# Uso: python3 carga_10mu.py [segundos] [host]
import json, socket, sys, threading, time

DURACAO = float(sys.argv[1]) if len(sys.argv) > 1 else 60
HOST = sys.argv[2] if len(sys.argv) > 2 else "localhost"
enviados = [0] * 11


def mu(id_mu, periodo_s, tipo):
    s = socket.create_connection((HOST, 5300))
    s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    seq = 0
    fim = time.time() + DURACAO
    proximo = time.perf_counter()
    while time.time() < fim:
        seq += 1
        p = {"tipo": tipo, "versao": 1, "modulo": "1", "idOrigem": id_mu, "seq": seq,
             "ts": int(time.time() * 1000), "idMU": id_mu, "idAtivo": "ALIM-%02d" % id_mu,
             "modo": "EVENTO" if tipo == "99/2" else "NORMAL",
             "ia": 10 + (seq % 50), "ib": 12.0, "ic": 11.5}
        s.sendall((json.dumps(p) + "\n").encode())
        enviados[id_mu] += 1
        proximo += periodo_s
        espera = proximo - time.perf_counter()
        if espera > 0:
            time.sleep(espera)
    s.close()


threads = [threading.Thread(target=mu, args=(1, 0.001, "99/2"))]
threads += [threading.Thread(target=mu, args=(i, 0.1, "99/1")) for i in range(2, 11)]
inicio = time.time()
for t in threads:
    t.start()
for t in threads:
    t.join()
dur = time.time() - inicio
total = sum(enviados)
print(f"{total} pacotes em {dur:.1f} s ({total / dur:.0f}/s); MU 1 enviou {enviados[1]}")
