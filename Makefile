# Makefile do supervisório (Módulo 3 SCTR)
#
# Uso rápido:
#   make run                                   -> tudo em localhost
#   make run HOST_MU=192.168.43.20 HOST_CHAVES=192.168.43.31
#   make iniciar HOST_MU=... HOST_CHAVES=...   -> já abre monitorando
#   make ip                                    -> mostra o IP deste PC no Wi-Fi
#   make iniciar-rt                            -> java direto, com as opções de tempo real da JVM
#
# O supervisório escuta na porta 5300 e é cliente do Módulo 1 (porta 5100)
# e do Módulo 6 (porta 5600). Os hosts entram como propriedades -D.

MAIN        ?= br.ufu.sctr.Main
HOST_MU     ?= localhost
HOST_CHAVES ?= localhost
ARGS        ?=
EXTRA       ?=
MVN         ?= mvn -q

# Opções de tempo real da JVM (make run-rt / iniciar-rt):
#  -Xms = -Xmx       heap de tamanho fixo: a JVM não para para crescer ou encolher a memória
#  -XX:+UseZGC       coletor de lixo com pausas abaixo de 1 ms (o padrão, G1, pausa mais)
#  -XX:+ZGenerational  modo gerencial do ZGC (Java 21); a partir do Java 23 já é o padrão
#  -XX:+AlwaysPreTouch toca toda a memória na partida: sem falta de página durante a execução
#  -Xlog:gc*         registra cada coleta e cada pausa em logs/gc.log (valor exato das pausas)
# PRIO=1 liga -XX:ThreadPriorityPolicy=1 (prioridades Java viram "nice"; precisa de sudo).
PRIO        ?= 0
# -XX:+ZGenerational só existe no Java 21/22 (a partir do 24 dá "Unrecognized VM option"): só entra se a JVM aceitar.
ZGEN        := $(shell java -XX:+UseZGC -XX:+ZGenerational -version >/dev/null 2>&1 && echo -XX:+ZGenerational)
JVM_RT      ?= -Xms512m -Xmx512m -XX:+UseZGC $(ZGEN) -XX:+AlwaysPreTouch \
               -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m
ifeq ($(PRIO),1)
JVM_RT += -XX:ThreadPriorityPolicy=1
endif
CP_ARQ      = target/classpath.txt

# exec:java roda dentro da JVM do Maven, então as -D chegam no System.getProperty.
PROPS = -Dsctr.hostMU=$(HOST_MU) -Dsctr.hostChaves=$(HOST_CHAVES)

.PHONY: help build run iniciar run-rt iniciar-rt classpath clean ip config verificar teste teste-roteiro teste-comandos teste-carga teste-todos teste-rt teste-invalidos teste-m4 evidencias

help:
	@echo "Alvos:"
	@echo "  make build                 compila (mvn compile)"
	@echo "  make run                   compila e abre a janela (estado Parado)"
	@echo "  make iniciar               compila e abre já monitorando (--iniciar)"
	@echo "  make run-rt                java direto com ZGC, heap fixo e log de GC (tempo real)"
	@echo "  make iniciar-rt            o mesmo, já monitorando"
	@echo "                             EXTRA=-Dsctr.teste.comandos=1000 manda comandos de teste"
	@echo "                             PRIO=1 liga as prioridades de thread (rodar com sudo)"
	@echo "  make clean                 apaga target/"
	@echo "  make ip                    mostra o IP deste PC (passe para os colegas)"
	@echo "  make verificar             mostra que a 5300 está aberta em todas as interfaces"
	@echo "  make config                mostra os hosts que serão usados"
	@echo "  make teste                 lista os testes com módulos falsos (mockTestes)"
	@echo "  make evidencias            roda o plano de testes T1-T7 sozinho e guarda prints e logs"
	@echo "                             em evidencias/<data>/RESUMO.md (LONGO=1 inclui T8, 10 min)"
	@echo ""
	@echo "Variáveis (padrão localhost):"
	@echo "  HOST_MU=<ip do Módulo 1, porta 5100>"
	@echo "  HOST_CHAVES=<ip do Módulo 6, porta 5600>"
	@echo ""
	@echo "Exemplo: make run HOST_MU=192.168.43.20 HOST_CHAVES=192.168.43.31"
	@echo "Sem IP (preencher depois no botão Conexões… da tela): make run HOST_MU= HOST_CHAVES="

build:
	$(MVN) compile

run: build config
	$(MVN) $(PROPS) $(EXTRA) exec:java -Dexec.mainClass=$(MAIN) -Dexec.args="$(ARGS)"

iniciar:
	$(MAKE) run ARGS="--iniciar $(ARGS)"

# Lista os .jar das dependências (Jackson) uma vez, para rodar com java direto, fora do Maven.
classpath: build
	@if [ ! -s $(CP_ARQ) ] || [ pom.xml -nt $(CP_ARQ) ]; then \
		$(MVN) dependency:build-classpath -Dmdep.outputFile=$(CP_ARQ); fi

# Fora do Maven: a JVM do programa é só dele, com as opções de tempo real.
run-rt: classpath config
	@mkdir -p logs
	java $(JVM_RT) $(PROPS) $(EXTRA) -cp target/classes:$$(cat $(CP_ARQ)) $(MAIN) $(ARGS)

iniciar-rt:
	$(MAKE) run-rt ARGS="--iniciar $(ARGS)"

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
teste teste-roteiro teste-comandos teste-carga teste-todos teste-rt teste-invalidos teste-m4:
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

# Plano de testes completo e automático (abre e fecha o supervisório sozinho a cada teste).
evidencias: classpath
	LONGO=$(or $(LONGO),0) bash mockTestes/evidencias.sh
