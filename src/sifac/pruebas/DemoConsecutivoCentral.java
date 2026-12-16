package sifac.pruebas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import sifac.central.datos.RepositorioDocumentosMemoria;
import sifac.central.logica.ServicioCentral;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaContado;

/**
 * Evidencia del requisito 13 (Entrega 2), en la misma línea que la evidencia
 * de la Semana 9: primero se PROVOCA el problema y después se muestra corregido.
 *
 * 1) Asignación de consecutivo SIN sincronizar (leer último, pausa, guardar
 *    último + 1): varias cajas leen el mismo valor y reciben números repetidos.
 * 2) El ServicioCentral real (registrar synchronized): consecutivos únicos.
 */
public class DemoConsecutivoCentral {

    private static final int CAJAS = 10;
    private static final int POR_CAJA = 10;

    /** Réplica deliberadamente insegura de la asignación de consecutivo. */
    static class ConsecutivoInseguro {

        private int ultimo = 0;

        String siguiente() {
            int leido = ultimo;          // 1. leer
            try {
                Thread.sleep(1);         // ventana entre leer y escribir (como la E/S del archivo)
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ultimo = leido + 1;          // 2. escribir
            return String.format("CEN-%06d", ultimo);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("==================================================================");
        System.out.println(" EVIDENCIA ENTREGA 2: CONSECUTIVO DEL CENTRAL ANTE CAJAS CONCURRENTES");
        System.out.println("==================================================================");
        System.out.println(CAJAS + " cajas registran " + POR_CAJA + " documentos cada una al mismo tiempo ("
                + (CAJAS * POR_CAJA) + " documentos).\n");

        // ---------------- 1. sin sincronizar ----------------
        ConsecutivoInseguro inseguro = new ConsecutivoInseguro();
        List<String> sinSync = Collections.synchronizedList(new ArrayList<>());
        correr(i -> {
            for (int j = 0; j < POR_CAJA; j++) {
                sinSync.add(inseguro.siguiente());
            }
        });
        int unicosSinSync = new HashSet<>(sinSync).size();
        System.out.println("--- 1. ASIGNACION SIN SINCRONIZAR (condicion de carrera provocada) ---");
        System.out.println("Consecutivos entregados: " + sinSync.size());
        System.out.println("Consecutivos distintos:  " + unicosSinSync
                + "   <-- " + (sinSync.size() - unicosSinSync) + " DOCUMENTOS CON NUMERO REPETIDO");
        System.out.println("Ultimo consecutivo: CEN-" + String.format("%06d", inseguro.ultimo)
                + " (debio ser CEN-" + String.format("%06d", CAJAS * POR_CAJA) + ")\n");

        // ---------------- 2. ServicioCentral real ----------------
        ServicioCentral central = new ServicioCentral(new RepositorioProductosMemoria(),
                new RepositorioDocumentosMemoria());
        RepositorioProductosMemoria catalogoCaja = new RepositorioProductosMemoria();
        List<String> conSync = Collections.synchronizedList(new ArrayList<>());
        correr(i -> {
            for (int j = 1; j <= POR_CAJA; j++) {
                Documento d = new FacturaContado(String.format("FC-%03d", j), new Cliente("1-1111", "Rafael Mora"));
                d.agregarLinea(catalogoCaja.buscarPorCodigo("CLV-02"), 1);
                ConfirmacionEnvio c = central.registrar(ProtocoloCentral.decodificarDocumento(
                        ProtocoloCentral.codificarDocumento("CAJA-" + i, d)));
                conSync.add(c.getConsecutivo());
            }
        });
        int unicosConSync = new HashSet<>(conSync).size();
        System.out.println("--- 2. ServicioCentral.registrar() SYNCHRONIZED (corregido) ---");
        System.out.println("Consecutivos entregados: " + conSync.size());
        System.out.println("Consecutivos distintos:  " + unicosConSync + "   <-- SIN REPETIDOS");
        System.out.println("Registrados en el central: " + central.cantidadRegistrados());
        System.out.println("Stock de CLV-02 en el central: 500 -> " + central.consultarExistencias("CLV-02")
                + " (bajo exactamente " + (500 - central.consultarExistencias("CLV-02")) + ")");
    }

    interface TrabajoCaja {

        void ejecutar(int numeroCaja);
    }

    private static void correr(TrabajoCaja trabajo) throws InterruptedException {
        Thread[] hilos = new Thread[CAJAS];
        for (int i = 0; i < CAJAS; i++) {
            final int n = i + 1;
            hilos[i] = new Thread(() -> trabajo.ejecutar(n), "caja-" + n);
        }
        for (Thread h : hilos) {
            h.start();
        }
        for (Thread h : hilos) {
            h.join();
        }
    }
}
