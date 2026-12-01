#!/usr/bin/env python3
"""Falso Módulo 4 (filtros): manda 1/1, 104/1 e 104/2 ao supervisório (contrato v1.2).

Segue a especificação do Módulo 4 (José Lucas, TR-04 v1.2): uma conexão TCP na 5300,
modulo "4", idOrigem 1, um seq só para os três tipos, heartbeat a cada 1 s, 104/2 a cada 500 ms
com os contadores ACUMULADOS e 104/1 no máximo 1 a cada 100 ms por (condição, origem).

Roteiro padrão (cerca de 30 s):
   0 s  Condições 1, 2 e 4 ATIVAS; ocorrências no MU 3 (cond. 1), MUs 1 e 7 (cond. 4),
        Módulo 2 e operador do M3 (cond. 2)
   8 s  Condição 2 PAUSADA pelo operador do M4
  12 s  Condição 5 criada (chave 4 do Módulo 6)
  16 s  Condição 4 em FALHA (para de contar)
  19 s  Condição 1 removida (as ocorrências dela continuam no total e no porIED)
  21 s  Silêncio de 2,5 s (sem nenhuma linha): o M3 mostra SEM RELATÓRIO e loga "104/2 atrasado"
  24 s  Um 104/2 sem porIED (inválido: o M3 conta e não muda a tela)
  25 s  Módulo 4 reinicia: nova conexão, seq volta a 1, contadores voltam a zero
  30 s  Fim

Opções:
  --rajada        de 3 s a 8 s, manda ~1.000 104/1 por segundo (pior caso da especificação)
  --continuo N    sem roteiro: só ocorrências e relatórios por N segundos (para carga)

Uso:  python3 falso_m4.py [--host 127.0.0.1] [--porta 5300] [--rajada] [--continuo 60]
"""
import argparse
import json
import random
import socket
import time

PASSO_S = 0.05


def agora_ms():
    return int(time.time() * 1000)


class Modulo4:
    def __init__(self, host, porta):
        self.host, self.porta = host, porta
        self.conectar()
        self.zerar()

    def conectar(self):
        self.sock = socket.create_connection((self.host, self.porta))
        self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)

    def zerar(self):
        self.seq = 0
        self.pacotes_recebidos = 0
        self.total = 0
        self.por_ied = {}
        # idCondicao -> [descricao, estado, ocorrencias, {chaveIED: n}]
        self.condicoes = {}
        self.ultimo_aviso = {}
        self.enviados = {"1/1": 0, "104/1": 0, "104/2": 0, "inválido": 0}

    def enviar(self, tipo, **campos):
        self.seq += 1
        p = {"tipo": tipo, "versao": 1, "modulo": "4", "idOrigem": 1, "seq": self.seq, "ts": agora_ms(), **campos}
        self.sock.sendall((json.dumps(p, separators=(",", ":"), ensure_ascii=False) + "\n").encode("utf-8"))
        self.enviados[tipo if tipo in self.enviados else "inválido"] += 1
        return p

    def criar(self, id_condicao, descricao):
        self.condicoes[id_condicao] = [descricao, "ATIVA", 0, {}]

    def ocorrencia(self, id_condicao, chave_ied, tipo, modulo, id_origem, avisar=True):
        cond = self.condicoes.get(id_condicao)
        if cond is None or cond[1] != "ATIVA":
            return
        cond[2] += 1
        cond[3][chave_ied] = cond[3].get(chave_ied, 0) + 1
        self.total += 1
        self.por_ied[chave_ied] = self.por_ied.get(chave_ied, 0) + 1
        agora = time.monotonic()
        par = (id_condicao, chave_ied)
        if avisar and agora - self.ultimo_aviso.get(par, 0) >= 0.1:  # 1 a cada 100 ms por par
            self.ultimo_aviso[par] = agora
            self.enviar("104/1", idCondicao=id_condicao, descricao=cond[0], tipoDisparo=tipo,
                        moduloDisparo=modulo, idOrigemDisparo=id_origem, seqDisparo=random.randint(1, 10**6))

    def relatorio(self):
        def lista(d):
            return [{"chaveIED": k, "ocorrencias": v} for k, v in sorted(d.items())]
        self.enviar("104/2", intervaloMs=500, pacotesRecebidos=self.pacotes_recebidos,
                    totalOcorrencias=self.total, emissoresAtivos=13, emissoresPerdidos=0,
                    porIED=lista(self.por_ied),
                    condicoes=[{"idCondicao": i, "descricao": c[0], "estado": c[1], "ocorrencias": c[2],
                                "porIED": lista(c[3])} for i, c in sorted(self.condicoes.items())])


def gerar(m4, i, rajada):
    """Um passo de 50 ms de tráfego analisado pelo M4."""
    m4.pacotes_recebidos += 60  # ~1.200 pacotes/s dos outros módulos
    if random.random() < 0.9:
        m4.ocorrencia(1, "3", "99/2", "1", 3)
    if random.random() < 0.15:
        mu = random.choice((1, 7))
        m4.ocorrencia(4, str(mu), "99/1", "1", mu)
    if random.random() < 0.03:
        m4.ocorrencia(2, random.choice(("2#1", "3#1")), "102/10", "2", 1)
    if 5 in m4.condicoes and random.random() < 0.1:
        m4.ocorrencia(5, "6#4", "102/1", "6", 4)
    if 6 in m4.condicoes and random.random() < 0.5:
        m4.ocorrencia(6, "2", "99/1", "1", 2)
    if rajada:
        # Pior caso: 10 condições x 10 MUs, cada par avisado a cada 100 ms -> ~1.000 104/1/s.
        for cond in range(11, 21):
            if cond not in m4.condicoes:
                m4.criar(cond, f"ia > {cond} && idMU > 0")
            for mu in range(1, 11):
                m4.ocorrencia(cond, str(mu), "99/2", "1", mu)


def main():
    p = argparse.ArgumentParser(description="Falso Módulo 4 (1/1, 104/1, 104/2).")
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--porta", type=int, default=5300)
    p.add_argument("--rajada", action="store_true", help="~1.000 104/1 por segundo entre 3 s e 8 s")
    p.add_argument("--continuo", type=float, default=0, help="sem roteiro, por N segundos")
    a = p.parse_args()

    m4 = Modulo4(a.host, a.porta)
    for cond, desc in ((1, "ia > 15 && idMU == 3"), (2, 'acao == "ABRIR"'), (4, "ia > 15 && idMU != 3")):
        m4.criar(cond, desc)

    duracao = a.continuo if a.continuo > 0 else 30
    roteiro = a.continuo <= 0
    feitos = set()

    def uma_vez(nome, cond):
        if cond and nome not in feitos:
            feitos.add(nome)
            return True
        return False

    print(f"Falso M4 -> {a.host}:{a.porta} por {duracao:.0f} s" + (" com rajada de 104/1" if a.rajada else ""))
    inicio = time.time()
    i = 0
    while True:
        t = time.time() - inicio
        if t >= duracao:
            break
        if roteiro:
            if uma_vez("pausa", t >= 8):
                m4.condicoes[2][1] = "PAUSADA"
                print(f"{t:5.1f} s  condição 2 PAUSADA")
            if uma_vez("cria5", t >= 12):
                m4.criar(5, "estado == \"ABERTA\" && idChave == 4")
                print(f"{t:5.1f} s  condição 5 criada")
            if uma_vez("falha", t >= 16):
                m4.condicoes[4][1] = "FALHA"
                print(f"{t:5.1f} s  condição 4 em FALHA")
            if uma_vez("remove", t >= 19):
                del m4.condicoes[1]
                print(f"{t:5.1f} s  condição 1 removida (total segue {m4.total})")
            if uma_vez("silencio", t >= 21):
                print(f"{t:5.1f} s  silêncio de 2,5 s")
                time.sleep(2.5)
                inicio_passo = time.time() - inicio
                i = int(inicio_passo / PASSO_S)
                continue
            if uma_vez("invalido", t >= 24):
                m4.enviar("104/2", intervaloMs=500, pacotesRecebidos=m4.pacotes_recebidos,
                          totalOcorrencias=m4.total, emissoresAtivos=13, emissoresPerdidos=0, condicoes=[])
                print(f"{t:5.1f} s  104/2 sem porIED (inválido)")
            if uma_vez("reinicio", t >= 25):
                antes = dict(m4.enviados)
                m4.sock.close()
                time.sleep(0.2)
                m4.conectar()
                m4.zerar()
                m4.criar(6, "ia > 20")
                print(f"{t:5.1f} s  Módulo 4 reiniciou (antes: {antes})")

        rajada = a.rajada and 3 <= t < 8
        gerar(m4, i, rajada)
        if i % 10 == 0:
            m4.enviar("1/1", intervaloMs=1000)
        if i % 10 == 0 or i % 10 == 5:
            m4.relatorio()
        i += 1
        time.sleep(max(0.0, inicio + i * PASSO_S - time.time()))

    m4.sock.close()
    print(f"Fim. Enviados desde o último início: {m4.enviados}; total de ocorrências {m4.total}")


if __name__ == "__main__":
    main()
