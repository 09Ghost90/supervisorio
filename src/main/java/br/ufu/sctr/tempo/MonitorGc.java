package br.ufu.sctr.tempo;

import com.sun.management.GarbageCollectionNotificationInfo;

import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.logging.Logger;

// Mede as pausas do coletor de lixo (GC) enquanto o programa roda.
//
// O GC é uma fonte de NÃO DETERMINISMO na JVM: numa pausa "stop-the-world" todas as threads
// Java param, inclusive leitura, modelo e tela. Com o ZGC as pausas ficam abaixo de 1 ms;
// com o G1 (padrão) podem passar de 10 ms com 1.000 pacotes/s.
// A JVM avisa cada coleta por notificação JMX; registramos só os coletores que pausam
// (os de nome "Cycles"/"Concurrent" trabalham em paralelo e não param as threads).
// A resolução que o Java informa é 1 ms; o valor exato fica em logs/gc.log (-Xlog:gc).
public final class MonitorGc {

    private static final Logger LOG = Logger.getLogger(MonitorGc.class.getName());

    private MonitorGc() {
    }

    public static void iniciar() {
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            String nome = gc.getName();
            boolean pausa = !nome.contains("Cycles") && !nome.contains("Concurrent");
            LOG.info("Coletor: " + nome + (pausa ? " (pausa, medido)" : " (concorrente, ignorado)"));
            if (!pausa || !(gc instanceof NotificationEmitter emissor)) {
                continue;
            }
            emissor.addNotificationListener((n, h) -> {
                if (GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) {
                    var info = GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData());
                    Latencias.PAUSA_GC.registrarMs(info.getGcInfo().getDuration());
                }
            }, null, null);
        }
    }

    public static String coletores() {
        StringBuilder sb = new StringBuilder();
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            sb.append(sb.isEmpty() ? "" : ", ").append(gc.getName());
        }
        return sb.toString();
    }
}
