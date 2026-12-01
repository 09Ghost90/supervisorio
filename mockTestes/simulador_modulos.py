#!/usr/bin/env python3
"""Simula os Módulos 1, 2, 4, 5a e 6 enviando pacotes ao supervisório (Módulo 3).

Dados mockados no formato do Contrato de Pacotes v1.2: NDJSON por TCP na porta 5300,
uma conexão por MU e uma por chave, heartbeat 1/1 a cada 1 s.

Uso:  python3 simulador_modulos.py [--host 127.0.0.1] [--porta 5300]

Roteiro (cerca de 22 s; depois todos desconectam):
   0 s  MUs 1 a 3 enviam 99/1 a cada 100 ms; chaves 1 a 3 FECHADA; heartbeats
   3 s  MU 1: pula 2 seq (perdidos), repete 1 seq (duplicado), manda um 99/1 sem "ia"
        e uma linha que não é JSON (2 inválidos)
   5 s  Curto no MU 3: rajada de 99/2, 101/1 (F50), chave 3 abre (102/11 + 102/1)
   0 s  Módulo 4 manda o relatório 104/2 a cada 500 ms (contadores acumulados)
   6 s  Módulo 4 manda um 104/1 e um tipo 999/9 (1 tipo ignorado)
   7 s  CEP abre o alarme 5a-41 com 3 casas
   9 s  Fim do evento do MU 3 (101/2)
  10 s  Alarme 5a-41 cresce (mais 1 casa); chave 3 fecha
  12 s  101/1 (F51) no MU 2, que fica ATIVO até o fim
  14 s  Chave 2 entra em FALHA
  16 s  Chave 1 aberta pelo operador: modo MANUTENCAO
  18 s  CEP encerra o alarme 5a-41 (regra R2)
  22 s  Fim: as conexões fecham e, 3 s depois, a tela mostra DESCONECTADO
"""
import argparse
import json
import random
import socket
import threading
import time

DURACAO_S = 22


def agora_ms():
    return int(time.time() * 1000)


class Emissor:
    """Uma conexão TCP com seq próprio, como pede o contrato (modulo + idOrigem)."""

    def __init__(self, host, porta, modulo, id_origem):
        self.modulo = modulo
        self.id_origem = id_origem
        self.seq = 0
        self.feitos = set()
        self.sock = socket.create_connection((host, porta))
        self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)

    def montar(self, tipo, **campos):
        self.seq += 1
        return {"tipo": tipo, "versao": 1, "modulo": self.modulo, "idOrigem": self.id_origem,
                "seq": self.seq, "ts": agora_ms(), **campos}

    def enviar_pacote(self, pacote):
        self.enviar_linha(json.dumps(pacote, separators=(",", ":")))

    def enviar_linha(self, linha):
        self.sock.sendall((linha + "\n").encode("utf-8"))

    def enviar(self, tipo, **campos):
        pacote = self.montar(tipo, **campos)
        self.enviar_pacote(pacote)
        return pacote

    def heartbeat(self):
        self.enviar("1/1", intervaloMs=1000)

    def uma_vez(self, nome, condicao):
        """True só na primeira vez em que a condição vale."""
        if condicao and nome not in self.feitos:
            self.feitos.add(nome)
            return True
        return False


def ativo(n):
    return "ALIM-%02d" % n


def rodar(passo_s, funcao):
    """Chama funcao(t, i) a cada passo até o fim do roteiro; t = segundos desde o início."""
    inicio = time.time()
    i = 0
    while True:
        t = time.time() - inicio
        if t >= DURACAO_S:
            return
        funcao(t, i)
        i += 1
        time.sleep(max(0.0, inicio + i * passo_s - time.time()))


def corrente(base):
    return round(base + random.uniform(-0.4, 0.4), 1)


# ---------------------------------------------------------------- Módulo 1: MUs
def mu(host, porta, n):
    e = Emissor(host, porta, "1", n)
    base = 10.0 + 2 * n

    def medida_normal():
        return dict(idMU=n, idAtivo=ativo(n), modo="NORMAL", janelaMs=100, nPontos=64,
                    ia=corrente(base), ib=corrente(base - 1.5), ic=corrente(base + 1.5))

    def passo(t, i):
        if i % 10 == 0:
            e.heartbeat()

        if n == 3 and 5.0 <= t < 5.3:
            # Modo evento: 99/2 a cada 1 ms durante 300 ms (curto na fase A).
            deteccao = agora_ms()
            fim = time.time() + 0.1
            while time.time() < fim:
                e.enviar("99/2", idMU=n, idAtivo=ativo(n), modo="EVENTO", janelaMs=17, nPontos=32,
                         ia=corrente(180.0), ib=corrente(base - 1.5), ic=corrente(base + 1.5),
                         fasesDiscrepantes=["A"], tsDeteccao=deteccao)
                time.sleep(0.001)
            return

        if n == 1 and e.uma_vez("erros", t >= 3.0):
            e.seq += 2                                  # lacuna: 2 pacotes perdidos
            repetido = e.enviar("99/1", **medida_normal())
            e.enviar_pacote(repetido)                   # mesmo seq: 1 duplicado
            sem_ia = e.montar("99/1", **medida_normal())
            del sem_ia["ia"]
            e.enviar_pacote(sem_ia)                     # campo obrigatório faltando: inválido
            e.enviar_linha("isto nao e um JSON")        # JSON inválido
            return

        e.enviar("99/1", **medida_normal())

    rodar(0.1, passo)
    e.sock.close()


# ------------------------------------------------------------ Módulo 2: proteção
def protecao(host, porta):
    e = Emissor(host, porta, "2", 1)

    def passo(t, i):
        if i % 10 == 0:
            e.heartbeat()
        if e.uma_vez("atuou-mu3", t >= 5.0):
            e.enviar("101/1", idEvento="M2-000123", idMU=3, idAtivo=ativo(3), funcao="50",
                     fases=["A"], correnteA=180.2, pickupA=100, tsMedida=agora_ms() - 6)
        if e.uma_vez("fim-mu3", t >= 9.0):
            e.enviar("101/2", idEvento="M2-000123", idMU=3, idAtivo=ativo(3))
        if e.uma_vez("atuou-mu2", t >= 12.0):
            e.enviar("101/1", idEvento="M2-000124", idMU=2, idAtivo=ativo(2), funcao="51",
                     fases=["B", "C"], correnteA=34.7, pickupA=30, tsMedida=agora_ms() - 6)

    rodar(0.1, passo)
    e.sock.close()


# -------------------------------------------------------------- Módulo 6: chaves
def chave(host, porta, n):
    e = Emissor(host, porta, "6", n)
    situacao = {"estado": "FECHADA", "modo": "NORMAL"}

    def estado_periodico():
        e.enviar("102/1", idChave=n, idAtivo=ativo(n), idMU=n, **situacao)

    def confirmar(id_comando, resultado, estado, modo="NORMAL"):
        situacao.update(estado=estado, modo=modo)
        e.enviar("102/11", idComando=id_comando, idChave=n, resultado=resultado,
                 estado=estado, modo=modo, tsExecucao=agora_ms())
        estado_periodico()                              # 102/1 a cada mudança

    def passo(t, i):
        if i % 10 == 0:
            e.heartbeat()
            estado_periodico()
        if n == 3 and e.uma_vez("abre", t >= 5.0):
            confirmar("2-79", "EXECUTADO", "ABERTA")
        if n == 3 and e.uma_vez("fecha", t >= 10.0):
            confirmar("2-80", "EXECUTADO", "FECHADA")
        if n == 2 and e.uma_vez("falha", t >= 14.0):
            situacao.update(estado="FALHA")
            estado_periodico()
        if n == 1 and e.uma_vez("manutencao", t >= 16.0):
            confirmar("3-1", "EXECUTADO", "ABERTA", modo="MANUTENCAO")

    rodar(0.1, passo)
    e.sock.close()


# ----------------------------------------------------------------- Módulo 5a: CEP
def cep(host, porta):
    e = Emissor(host, porta, "5a", 1)
    inicio = agora_ms()
    area = dict(quadra="Q-112", latCentro=-18.9186, lonCentro=-48.2772)

    def passo(t, i):
        if i % 10 == 0:
            e.heartbeat()
        if e.uma_vez("abre", t >= 7.0):
            e.enviar("103/2", idAlarme="5a-41", regra="R1_CONCENTRACAO", codigoEvento=1,
                     quantidadeEventos=37, casasAfetadas=[40512, 40513, 40518], raioM=120,
                     tsInicio=inicio, tsFim=agora_ms(), **area)
        if e.uma_vez("cresce", t >= 10.0):
            e.enviar("103/2", idAlarme="5a-41", regra="R1_CONCENTRACAO", codigoEvento=1,
                     quantidadeEventos=52, casasAfetadas=[40518, 40520], raioM=150,
                     tsInicio=inicio, tsFim=agora_ms(), **area)
        if e.uma_vez("fim", t >= 18.0):
            e.enviar("103/2", idAlarme="5a-57", regra="R2_RESTABELECIMENTO", idAlarmeOrigem="5a-41",
                     codigoEvento=0, quantidadeEventos=52,
                     casasAfetadas=[40512, 40513, 40518, 40520], raioM=150,
                     tsInicio=inicio, tsFim=agora_ms(), **area)

    rodar(0.1, passo)
    e.sock.close()


# -------------------------------------------------------------- Módulo 4: filtros
def filtros(host, porta):
    e = Emissor(host, porta, "4", 1)
    conds = {7: ["ia > 15 && idMU == 3", {}], 8: ["ia > 12", {}]}  # id -> [descricao, {chaveIED: n}]
    por_mu = {}

    def contar(cond, mu):
        conds[cond][1][str(mu)] = conds[cond][1].get(str(mu), 0) + 1
        por_mu[str(mu)] = por_mu.get(str(mu), 0) + 1

    def passo(t, i):
        if i % 10 == 0:
            e.heartbeat()
        # Ocorrências que o M4 "viu": MU 3 passa de 15 A no curto (5 s a 9 s); MUs 2 e 3 passam de 12 A.
        if 5.0 <= t < 9.0:
            contar(7, 3)
        if i % 3 == 0:
            contar(8, random.choice((2, 3)))
        if e.uma_vez("condicao", t >= 6.0):
            e.enviar("104/1", idCondicao=7, descricao="ia > 15 && idMU == 3", tipoDisparo="99/2",
                     moduloDisparo="1", idOrigemDisparo=3, seqDisparo=60)
            e.enviar("999/9", observacao="tipo que o supervisorio nao conhece")
        if i % 5 == 0:  # 104/2 a cada 500 ms (v1.2): fotografia completa, contadores acumulados
            def lista(d):
                return [{"chaveIED": k, "ocorrencias": v} for k, v in sorted(d.items())]
            e.enviar("104/2", intervaloMs=500, pacotesRecebidos=int(t * 60), totalOcorrencias=sum(por_mu.values()),
                     emissoresAtivos=9, emissoresPerdidos=0, porIED=lista(por_mu),
                     condicoes=[{"idCondicao": k, "descricao": d, "estado": "ATIVA",
                                 "ocorrencias": sum(m.values()), "porIED": lista(m)}
                                for k, (d, m) in sorted(conds.items())])

    rodar(0.1, passo)
    e.sock.close()


def main():
    p = argparse.ArgumentParser(description="Simula os outros módulos para testar o supervisório.")
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--porta", type=int, default=5300)
    a = p.parse_args()

    try:
        socket.create_connection((a.host, a.porta), timeout=2).close()
    except OSError as erro:
        raise SystemExit(f"Não consegui conectar em {a.host}:{a.porta} ({erro}). O supervisório está rodando?")

    alvos = [(mu, n) for n in (1, 2, 3)] + [(chave, n) for n in (1, 2, 3)]
    def seguro(funcao, *args):
        try:
            funcao(*args)
        except OSError as erro:
            print(f"{funcao.__name__}{args[2:]}: conexão encerrada pelo supervisório ({erro})")

    threads = [threading.Thread(target=seguro, args=(f, a.host, a.porta, n)) for f, n in alvos]
    threads += [threading.Thread(target=seguro, args=(f, a.host, a.porta)) for f in (protecao, cep, filtros)]

    print(f"Enviando para {a.host}:{a.porta} por {DURACAO_S} s (9 conexões)...")
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    print("Fim. Em 3 s a tela deve mostrar todos os emissores como DESCONECTADO.")


if __name__ == "__main__":
    main()
