# Makefile do supervisório (Módulo 3 SCTR)
#
# Uso rápido:
#   make run                                   -> tudo em localhost
#   make run HOST_MU=192.168.43.20 HOST_CHAVES=192.168.43.31
#   make iniciar HOST_MU=... HOST_CHAVES=...   -> já abre monitorando
#   make ip                                    -> mostra o IP deste PC no Wi-Fi
#
# O supervisório escuta na porta 5300 e é cliente do Módulo 1 (porta 5100)
# e do Módulo 6 (porta 5600). Os hosts entram como propriedades -D.

MAIN        ?= br.ufu.sctr.Main
HOST_MU     ?= localhost
HOST_CHAVES ?= localhost
ARGS        ?=
MVN         ?= mvn -q

# exec:java roda dentro da JVM do Maven, então as -D chegam no System.getProperty.
PROPS = -Dsctr.hostMU=$(HOST_MU) -Dsctr.hostChaves=$(HOST_CHAVES)

.PHONY: help build run iniciar clean ip config verificar teste teste-roteiro teste-comandos teste-carga teste-todos

help:
	@echo "Alvos:"
	@echo "  make build                 compila (mvn compile)"
	@echo "  make run                   compila e abre a janela (estado Parado)"
	@echo "  make iniciar               compila e abre já monitorando (--iniciar)"
	@echo "  make clean                 apaga target/"
	@echo "  make ip                    mostra o IP deste PC (passe para os colegas)"
	@echo "  make verificar             mostra que a 5300 está aberta em todas as interfaces"
	@echo "  make config                mostra os hosts que serão usados"
	@echo "  make teste                 lista os testes com módulos falsos (mockTestes)"
	@echo ""
	@echo "Variáveis (padrão localhost):"
	@echo "  HOST_MU=<ip do Módulo 1, porta 5100>"
	@echo "  HOST_CHAVES=<ip do Módulo 6, porta 5600>"
	@echo ""
	@echo "Exemplo: make run HOST_MU=192.168.43.20 HOST_CHAVES=192.168.43.31"

build:
	$(MVN) compile

run: build config
	$(MVN) $(PROPS) exec:java -Dexec.mainClass=$(MAIN) -Dexec.args="$(ARGS)"

iniciar:
	$(MAKE) run ARGS="--iniciar $(ARGS)"

clean:
	$(MVN) clean

config:
	@echo "Módulo 1 (MU, 5100):     $(HOST_MU)"
	@echo "Módulo 6 (chaves, 5600): $(HOST_CHAVES)"
	@echo "Escutando na porta 5300"

ip:
	@echo "IPs deste PC (os colegas mandam para <ip>:5300):"
	@if command -v ip >/dev/null; then \
		ip -4 -o addr show scope global | awk '{split($$4,a,"/"); print "  " $$2 ": " a[1]}'; \
	else hostname -I; fi

# Testes com módulos falsos: repassa para mockTestes/Makefile.
# Ex.: make teste, make teste-roteiro, make teste-carga DUR=10
teste teste-roteiro teste-comandos teste-carga teste-todos:
	$(MAKE) -C mockTestes $@

# Mostra que a 5300 está aberta em todas as interfaces e testa pelo IP de cada uma.
verificar:
	@echo "Sockets escutando na 5300 (* ou 0.0.0.0 = todas as interfaces):"
	@ss -ltn | awk 'NR==1 || /:5300 /'
	@echo ""
	@echo "Conectando na 5300 por cada IP deste PC:"
	@for a in 127.0.0.1 $$(ip -4 -o addr show scope global | awk '{split($$4,x,"/"); print x[1]}'); do \
		if python3 -c "import socket,sys; s=socket.socket(); s.settimeout(1); sys.exit(s.connect_ex(('$$a',5300)))"; \
		then echo "  $$a:5300  OK"; else echo "  $$a:5300  FALHOU"; fi; \
	done
	@echo ""
	@echo "Firewall: rode 'sudo ufw status' (inactive = desligado)."
