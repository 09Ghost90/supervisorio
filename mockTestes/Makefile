# Makefile dos testes com módulos falsos (mockTestes)
#
# Antes de qualquer teste, em outro terminal na raiz do projeto:
#   make iniciar          (abre o supervisório já monitorando, porta 5300)
#
# Depois, aqui ou na raiz:
#   make teste-roteiro    roteiro completo de ~22 s (M1, M2, M4, M5a, M6)
#   make teste-comandos   falsos M6/M1/M4 que respondem comandos (Ctrl+C sai)
#   make teste-carga      10 MUs na 5300 por 60 s (DUR=10 para encurtar)
#   make teste-todos      roteiro e depois carga, em sequência
#   make teste-rt         carga + proteção + chave respondendo (medição de tempo real)
#   make teste-m4         falso Módulo 4: 104/2 a cada 500 ms, condições pausada/falha/removida,
#                         silêncio, 104/2 inválido e reinício (RAJADA=1: ~1.000 104/1 por segundo)

PY    ?= python3
HOST  ?= localhost
PORTA ?= 5300
DUR   ?= 60

.PHONY: teste help checar teste-roteiro teste-comandos teste-carga teste-todos teste-rt teste-invalidos teste-m4

teste help:
	@echo "Testes (rode antes 'make iniciar' na raiz, em outro terminal):"
	@echo "  make teste-roteiro    roteiro de ~22 s: medidas, seq perdido/duplicado, pacotes"
	@echo "                        inválidos, curto no MU 3 (99/2, 101/1), CEP 5a-41,"
	@echo "                        chave em FALHA e em MANUTENCAO, DESCONECTADO no fim"
	@echo "  make teste-comandos   falsos M6 (chaves 3 e 4), M1 (MU 1) e M4 para as etapas 9-14:"
	@echo "                        chave 3 responde 102/11, chave 4 nunca responde (3 envios,"
	@echo "                        INDEFINIDA), MU 1 aceita 100/11. Ctrl+C para sair."
	@echo "                        Use com HOST_MU=localhost HOST_CHAVES=localhost (padrão)."
	@echo "  make teste-carga      RNF02: 10 MUs, MU 1 em evento a cada 1 ms, por DUR s"
	@echo "  make teste-todos      teste-roteiro e depois teste-carga"
	@echo "  make teste-rt         medição de tempo real por DUR s: 10 MUs (MU 1 a 1 ms), 101/1 a cada"
	@echo "                        3 s, chave 3 respondendo 102/11. Abra o supervisório antes com"
	@echo "                        make iniciar-rt EXTRA=-Dsctr.teste.comandos=1000"
	@echo "                        No fim, o relatório fica em logs/tempo-real.md"
	@echo "  make teste-invalidos  RNF04: 22 pacotes ruins, silêncio de 4 s e linha cortada (MU 9)"
	@echo "  make teste-m4         falso Módulo 4 (~30 s): relatório 104/2 a cada 500 ms, condição"
	@echo "                        pausada, em falha e removida, silêncio de 2,5 s, 104/2 inválido e"
	@echo "                        reinício do M4. RAJADA=1 manda ~1.000 104/1/s entre 3 s e 8 s"
	@echo ""
	@echo "Variáveis: HOST=$(HOST) PORTA=$(PORTA) DUR=$(DUR) PY=$(PY)"
	@echo "Exemplo: make teste-carga DUR=10"

# Confere se o supervisório está escutando antes de mandar pacotes.
checar:
	@$(PY) -c "import socket,sys; s=socket.socket(); s.settimeout(2); sys.exit(s.connect_ex(('$(HOST)',$(PORTA))))" \
	  || { echo "ERRO: nada escutando em $(HOST):$(PORTA). Rode 'make iniciar' (ou clique Iniciar) antes."; exit 1; }

teste-roteiro: checar
	$(PY) simulador_modulos.py --host $(HOST) --porta $(PORTA)

# Este espera a porta 5300 abrir sozinho, então não precisa do checar.
teste-comandos:
	$(PY) falso_m6_m1.py

teste-carga: checar
	$(PY) carga_10mu.py $(DUR) $(HOST)

teste-todos: teste-roteiro
	@echo "Aguardando 5 s antes da carga..."
	@sleep 5
	$(MAKE) teste-carga

# Medição de tempo real (TR-03): carga + eventos + comandos. Não precisa do checar: espera a porta.
teste-rt:
	$(PY) carga_rt.py $(DUR) $(HOST)

# Robustez (RNF04): 22 pacotes ruins intercalados com válidos, silêncio de 4 s e linha cortada.
teste-invalidos: checar
	$(PY) invalidos.py --host $(HOST) --porta $(PORTA)

teste-m4: checar
	$(PY) falso_m4.py --host $(HOST) --porta $(PORTA) $(if $(filter 1,$(RAJADA)),--rajada,)
