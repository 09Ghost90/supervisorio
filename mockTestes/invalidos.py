#!/usr/bin/env python3
"""Manda pacotes ruins ao supervisório para testar a robustez (RNF04 e contrato, seção 8).

Tudo vai por UMA conexão, como emissor modulo "1" / idOrigem 9 (MU 9), intercalando
pacotes válidos. Se no fim o MU 9 ainda estiver CONECTADO e os contadores baterem com o
resumo impresso, nenhuma linha ruim derrubou a thread de leitura.

Depois, dois testes de conexão: silêncio de 4 s (o M3 deve marcar desconectado e fechar)
e uma linha cortada no meio com a conexão fechada.

Exemplos:
  python3 invalidos.py                 # todos os casos
  python3 invalidos.py --lista         # só lista os casos
  python3 invalidos.py --caso 7 --caso 12
"""
import argparse
import json
import socket
import time

MOD, ORIG = "1", 9


class Teste:
    def __init__(self, host, porta):
        self.host, self.porta = host, porta
        self.seq = 0
        self.ultima_valida = None
        self.sock = None

    def conectar(self):
        self.sock = socket.create_connection((self.host, self.porta), timeout=3)
        self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        print(f"conectado a {self.host}:{self.porta} (porta local {self.sock.getsockname()[1]})")

    def hdr(self, tipo="99/1", seq=None, **extra):
        if seq is None:
            self.seq += 1
            seq = self.seq
        d = {"tipo": tipo, "versao": 1, "modulo": MOD, "idOrigem": ORIG, "seq": seq,
             "ts": int(time.time() * 1000)}
        d.update(extra)
        return d

    def medida(self, **extra):
        d = self.hdr(idMU=ORIG, idAtivo="ALIM-09", modo="NORMAL", janelaMs=100, nPontos=64,
                     ia=12.0, ib=12.1, ic=11.9)
        d.update(extra)
        return d

    @staticmethod
    def js(d):
        return json.dumps(d, ensure_ascii=False, separators=(",", ":"))

    def linha(self, d):
        b = (self.js(d) + "\n").encode("utf-8")
        self.ultima_valida = b
        return b

    def mandar(self, b):
        self.sock.sendall(b)


# Cada caso: (nome, o que o M3 deve fazer,
#             efeito nos contadores (validos, invalidos, ignorados, perdidos, duplicados),
#             função que devolve a lista de envios). Um envio é bytes, ou ("pausa", s).
def casos(t):
    # Pacote com CABEÇALHO ruim é descartado na leitura, antes de o modelo ver o seq.
    # Por isso ele não gasta seq (senão o próximo válido criaria uma lacuna falsa).
    # Pacote com cabeçalho bom e CORPO ruim (99/1 sem ia) passa pelo registro do emissor
    # antes de falhar, então gasta seq, como na etapa 6 do guia.
    def sem(campo):
        d = t.medida()
        t.seq -= 1
        del d[campo]
        return [(t.js(d) + "\n").encode()]

    def dois_na_linha():
        b = (t.js(t.medida()) + t.js(t.medida()) + "\n").encode()
        t.seq -= 2
        return [b]

    return [
        ("99/1 válido (referência)", "aceita; MU 9 aparece conectado", (1, 0, 0, 0, 0),
         lambda: [t.linha(t.medida())]),
        ("JSON cortado: {\"tipo\":\"99/1\",", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [b'{"tipo":"99/1",\n']),
        ("texto que não é JSON", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [b"ola mundo\n"]),
        ("JSON que não é objeto: [1,2,3]", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [b"[1,2,3]\n"]),
        ("linha vazia", "ignora ou conta como inválido; não pode cair", (0, 0, 0, 0, 0),
         lambda: [b"\n"]),
        ("sem o campo tipo", "descarta, inválidos +1", (0, 1, 0, 0, 0), lambda: sem("tipo")),
        ("sem o campo seq", "descarta, inválidos +1", (0, 1, 0, 0, 0), lambda: sem("seq")),
        ("seq com texto: \"seq\":\"abc\"", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [(t.js(t.hdr(seq="abc", idMU=9, ia=1, ib=1, ic=1)) + "\n").encode()]),
        ("99/1 sem ia (campo obrigatório do corpo)", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [(t.js({k: v for k, v in t.medida().items() if k != "ia"}) + "\n").encode()]),
        ("tipo desconhecido 999/9", "ignora (tipo novo não é erro), ignorados +1", (0, 0, 1, 0, 0),
         lambda: [t.linha(t.hdr("999/9", algo=1))]),
        ("campo desconhecido \"novoCampo\":123 e objeto aninhado", "aceita e ignora os campos extras",
         (1, 0, 0, 0, 0), lambda: [t.linha(t.medida(novoCampo=123, extra={"a": 1}))]),
        ("versao 2", "aceita o que conhece e registra aviso no log", (1, 0, 0, 0, 0),
         lambda: [t.linha(dict(t.medida(), versao=2))]),
        ("pacote duplicado (mesmo seq do anterior)", "processa uma vez só; duplicados +1", (0, 0, 0, 0, 1),
         lambda: [t.ultima_valida] if t.ultima_valida else [t.linha(t.medida()), t.ultima_valida]),
        ("lacuna no seq (pula 4 números)", "aceita; perdidos +4 (RNF06)", (1, 0, 0, 4, 0),
         lambda: (setattr(t, "seq", t.seq + 4), [t.linha(t.medida())])[1]),
        ("linha terminada em \\r\\n", "aceita (readLine aceita \\r\\n)", (1, 0, 0, 0, 0),
         lambda: [t.linha(t.medida())[:-1] + b"\r\n"]),
        ("dois JSON na mesma linha {..}{..}", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         dois_na_linha),
        ("um JSON partido em 2 segmentos TCP, 300 ms entre eles", "aceita inteiro", (1, 0, 0, 0, 0),
         lambda: (lambda b: [b[:25], ("pausa", 0.3), b[25:]])(t.linha(t.medida()))),
        ("5 JSON num único segmento TCP", "aceita os 5", (5, 0, 0, 0, 0),
         lambda: [b"".join(t.linha(t.medida()) for _ in range(5))]),
        ("bytes que não são UTF-8 válido", "descarta, inválidos +1", (0, 1, 0, 0, 0),
         lambda: [b'{"tipo":"99/1","x":"\xff\xfe"}\n']),
        ("acentos em UTF-8 válido (idAtivo \"ALIMENTAÇÃO-09\")", "aceita e mostra o texto certo",
         (1, 0, 0, 0, 0), lambda: [t.linha(t.medida(idAtivo="ALIMENTAÇÃO-09"))]),
        ("linha enorme (200 KB, sem fim de JSON)", "descarta sem travar nem estourar memória",
         (0, 1, 0, 0, 0), lambda: [b'{"tipo":"99/1","lixo":"' + b"x" * 200_000 + b'"\n']),
        ("99/1 válido final", "aceita; MU 9 continua conectado", (1, 0, 0, 0, 0),
         lambda: [t.linha(t.medida())]),
    ]


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--porta", type=int, default=5300)
    p.add_argument("--pausa", type=float, default=0.5, help="segundos entre casos (padrão 0,5)")
    p.add_argument("--caso", type=int, action="append", help="roda só este caso (pode repetir)")
    p.add_argument("--lista", action="store_true", help="lista os casos e sai")
    p.add_argument("--sem-conexao", action="store_true", help="pula os testes de silêncio e corte")
    args = p.parse_args()

    t = Teste(args.host, args.porta)
    lista = casos(t)
    if args.lista:
        for i, (nome, esperado, _, _) in enumerate(lista, 1):
            print(f"{i:2d}. {nome}\n      esperado: {esperado}")
        return
    escolhidos = args.caso or list(range(1, len(lista) + 1))

    t.conectar()
    soma = [0, 0, 0, 0, 0]
    for i in escolhidos:
        nome, esperado, efeito, gerar = lista[i - 1]
        print(f"\n[{i:2d}] {nome}\n     esperado: {esperado}")
        for envio in gerar():
            if isinstance(envio, tuple):
                time.sleep(envio[1])
            else:
                t.mandar(envio)
        soma = [a + b for a, b in zip(soma, efeito)]
        time.sleep(args.pausa)

    print("\n=== Resumo para o emissor 1/9 (MU 9) ===")
    print(f"válidos processados: {soma[0]}   inválidos: {soma[1]} (+1 se a linha vazia contar)   "
          f"tipos ignorados: {soma[2]}   perdidos (lacuna no seq): {soma[3]}   duplicados: {soma[4]}")
    print(f"último seq válido enviado: {t.seq}")

    if args.sem_conexao:
        t.sock.close()
        return

    print("\n[conexão 1] silêncio de 4 s: o M3 deve marcar o MU 9 DESCONECTADO e fechar a conexão")
    time.sleep(4)
    try:
        t.sock.settimeout(1)
        fechou = t.sock.recv(1) == b""
        print("     o servidor fechou a conexão: OK" if fechou else "     chegaram dados inesperados")
    except socket.timeout:
        print("     ATENÇÃO: a conexão continua aberta depois de 4 s sem pacotes (devia fechar em 3 s)")
    except OSError as e:
        print(f"     conexão encerrada pelo servidor ({e}): OK")
    t.sock.close()

    print("\n[conexão 2] reconecta, manda um válido (MU 9 volta a CONECTADO) e fecha no meio de uma linha")
    t.conectar()
    t.mandar(t.linha(t.medida()))
    time.sleep(0.3)
    t.mandar(b'{"tipo":"99/1","versao":1,"mod')
    t.sock.close()
    print("     esperado: a linha incompleta é descartada, a thread daquela conexão termina sem stack trace,")
    print("     e o servidor continua aceitando outras conexões.")


if __name__ == "__main__":
    main()
