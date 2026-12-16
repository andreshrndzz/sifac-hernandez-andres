package sifac.pruebas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import sifac.comun.datos.EnvioCentralSocket;
import sifac.comun.datos.RepositorioClientesMemoria;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.entidades.Documento;
import sifac.comun.logica.ServicioFacturacion;

/**
 * Demostración de los requisitos 12 y 13 contra un Servidor Central REAL ya
 * levantado: N cajas (cada una con su ServicioFacturacion, su cola y su hilo
 * consumidor) emiten documentos al mismo tiempo y los envían por socket.
 *
 * Uso: SimuladorCajas [host] [puerto] [cajas] [documentosPorCaja] [codigoProducto]
 * Por defecto: localhost 5052 5 20 PNT-03  (PNT-03 empieza con 80 unidades)
 *
 * Con 5 x 20 = 100 ventas de 1 unidad sobre 80 existencias, el central debe
 * aceptar exactamente las que alcancen, sin repetir consecutivos y sin dejar
 * el inventario negativo; las demás vuelven como RECHAZO.
 */
public class SimuladorCajas {

    public static void main(String[] args) throws Exception {
        String host = args.length >= 1 ? args[0] : "localhost";
        int puerto = args.length >= 2 ? Integer.parseInt(args[1]) : 5052;
        int cajas = args.length >= 3 ? Integer.parseInt(args[2]) : 5;
        int porCaja = args.length >= 4 ? Integer.parseInt(args[3]) : 20;
        String codigo = args.length >= 5 ? args[4] : "PNT-03";

        EnvioCentralSocket sonda = new EnvioCentralSocket(host, puerto, "SIMULADOR");
        if (!sonda.estaDisponible()) {
            System.out.println("El central no responde en " + host + ":" + puerto + ". Levantelo primero.");
            return;
        }
        int stockAntes = sonda.consultarStockCentral(codigo);
        String sesion = String.valueOf(System.currentTimeMillis() % 100000);
        System.out.println("=== SIMULADOR: " + cajas + " cajas x " + porCaja + " documentos de 1 unidad de "
                + codigo + " (stock en el central: " + stockAntes + ") ===");

        List<ServicioFacturacion> servicios = new ArrayList<>();
        List<Thread> cajeros = new ArrayList<>();
        CountDownLatch largada = new CountDownLatch(1);
        for (int i = 1; i <= cajas; i++) {
            String idCaja = "SIM" + i + "@" + sesion;
            // Cada caja tiene su propio inventario local (como cajas en máquinas distintas)
            ServicioFacturacion s = new ServicioFacturacion(new RepositorioClientesMemoria(),
                    new RepositorioProductosMemoria(), new EnvioCentralSocket(host, puerto, idCaja), null);
            servicios.add(s);
            s.iniciarProcesadorEnvioSegundoPlano();
            cajeros.add(new Thread(() -> {
                try {
                    largada.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int j = 0; j < porCaja; j++) {
                    Documento d = s.abrirFactura("1-1111", "CONTADO");
                    try {
                        s.agregarLinea(d, codigo, 1);
                        s.cerrarDocumento(d);
                    } catch (IllegalArgumentException | IllegalStateException sinStockLocal) {
                        // el inventario local de esta caja se agotó: el documento no se emite
                    }
                }
            }, "cajero-" + i));
        }
        long inicio = System.currentTimeMillis();
        cajeros.forEach(Thread::start);
        largada.countDown();
        for (Thread t : cajeros) {
            t.join();
        }
        for (ServicioFacturacion s : servicios) {
            s.detenerProcesadorEnvio();
        }
        long ms = System.currentTimeMillis() - inicio;

        Set<String> consecutivos = new HashSet<>();
        int aceptados = 0;
        int rechazados = 0;
        int pendientes = 0;
        for (int i = 0; i < servicios.size(); i++) {
            ServicioFacturacion s = servicios.get(i);
            aceptados += s.getDocumentosEnviados();
            rechazados += s.getDocumentosRechazados();
            pendientes += s.getColaEnvio().tamano();
            List<String> deEstaCaja = new ArrayList<>();
            for (Documento d : s.getDocumentosDelDia()) {
                if (d.getConsecutivoCentral() != null) {
                    consecutivos.add(d.getConsecutivoCentral());
                    deEstaCaja.add(d.getConsecutivoCentral());
                }
            }
            System.out.printf("Caja SIM%d: aceptados %2d | rechazados %2d | primeros consecutivos %s%n", i + 1,
                    s.getDocumentosEnviados(), s.getDocumentosRechazados(),
                    deEstaCaja.subList(0, Math.min(4, deEstaCaja.size())));
        }
        int stockDespues = sonda.consultarStockCentral(codigo);
        System.out.println("-----------------------------------------------------------------");
        System.out.println("Tiempo total: " + ms + " ms");
        System.out.println("Aceptados: " + aceptados + " | Rechazados por stock: " + rechazados
                + " | Pendientes: " + pendientes);
        System.out.println("Consecutivos distintos: " + consecutivos.size() + " (debe ser igual a aceptados)");
        System.out.println("Stock en el central: " + stockAntes + " -> " + stockDespues
                + " (debe bajar exactamente " + aceptados + ")");
        boolean consistente = consecutivos.size() == aceptados && stockAntes - stockDespues == aceptados
                && stockDespues >= 0;
        System.out.println(consistente ? "RESULTADO: CONSISTENTE" : "RESULTADO: INCONSISTENTE");
    }
}
