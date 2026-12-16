package sifac.integracion;

import static org.junit.Assert.*;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import sifac.central.datos.RepositorioDocumentosMemoria;
import sifac.central.logica.ServicioCentral;
import sifac.central.servidor.ServidorCentral;
import sifac.comun.datos.CanalEnvioDocumentos;
import sifac.comun.datos.EnvioCentralSocket;
import sifac.comun.datos.RepositorioClientesMemoria;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.datos.ServicioExternoException;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.logica.ServicioFacturacion;

/**
 * Pruebas de integración con sockets reales: un ServidorCentral levantado en
 * un puerto libre y cajas (ServicioFacturacion + EnvioCentralSocket) enviando.
 * Cubren el caso feliz y los casos de falla de red (requisitos 11, 12, 13 y 15).
 */
public class CajaCentralSocketTest {

    private RepositorioProductosMemoria inventarioCentral;
    private ServidorCentral servidor;
    private int puerto;

    @Before
    public void levantarCentral() throws Exception {
        inventarioCentral = new RepositorioProductosMemoria();
        ServicioCentral servicio = new ServicioCentral(inventarioCentral, new RepositorioDocumentosMemoria());
        servidor = new ServidorCentral(0, servicio); // 0 = el sistema elige un puerto libre
        puerto = servidor.iniciar();
    }

    @After
    public void apagarCentral() {
        servidor.detener();
    }

    private ServicioFacturacion caja(String id) {
        return new ServicioFacturacion(new RepositorioClientesMemoria(), new RepositorioProductosMemoria(),
                new EnvioCentralSocket("localhost", puerto, id), null);
    }

    private static void esperarHasta(java.util.function.BooleanSupplier condicion, long maxMs) throws InterruptedException {
        long limite = System.currentTimeMillis() + maxMs;
        while (!condicion.getAsBoolean() && System.currentTimeMillis() < limite) {
            Thread.sleep(20);
        }
    }

    @Test
    public void documentoViajaPorSocketYRegresaConfirmado() {
        ServicioFacturacion caja = caja("CAJA-01");
        Documento d = caja.abrirFactura("1-1111", "CONTADO");
        caja.agregarLinea(d, "PVC-050", 10);
        caja.cerrarDocumento(d);

        Documento procesado = caja.procesarSiguienteEnvio();

        assertSame(d, procesado);
        assertEquals("ENVIADO", d.getEstadoActual());
        assertEquals("CEN-000001", d.getConsecutivoCentral());
        assertEquals(90, inventarioCentral.buscarPorCodigo("PVC-050").getExistencias());
    }

    /**
     * Requisito 12: cuatro cajas con su propio hilo consumidor envían a la vez.
     * Ninguna bloquea a las otras y el central asigna consecutivos únicos.
     */
    @Test
    public void variasCajasSimultaneasRecibenConsecutivosUnicos() throws Exception {
        int cajas = 4;
        int porCaja = 10;
        List<ServicioFacturacion> servicios = new ArrayList<>();
        List<Thread> cajeros = new ArrayList<>();
        for (int i = 1; i <= cajas; i++) {
            ServicioFacturacion s = caja("CAJA-0" + i);
            servicios.add(s);
            s.iniciarProcesadorEnvioSegundoPlano();
            cajeros.add(new Thread(() -> {
                for (int j = 0; j < porCaja; j++) {
                    Documento d = s.abrirFactura("2-2222", "CREDITO");
                    s.agregarLinea(d, "CLV-02", 1);
                    s.cerrarDocumento(d);
                }
            }));
        }
        cajeros.forEach(Thread::start);
        for (Thread t : cajeros) {
            t.join();
        }
        for (ServicioFacturacion s : servicios) {
            s.detenerProcesadorEnvio();
        }

        Set<String> consecutivos = new HashSet<>();
        for (ServicioFacturacion s : servicios) {
            assertEquals(porCaja, s.getDocumentosEnviados());
            for (Documento d : s.getDocumentosDelDia()) {
                consecutivos.add(d.getConsecutivoCentral());
            }
        }
        assertEquals(cajas * porCaja, consecutivos.size());
        assertEquals(500 - cajas * porCaja, inventarioCentral.buscarPorCodigo("CLV-02").getExistencias());
    }

    @Test
    public void rechazoDelCentralRevierteElInventarioLocal() {
        inventarioCentral.buscarPorCodigo("PNT-03").setExistencias(2); // otra caja vendió casi todo
        ServicioFacturacion caja = caja("CAJA-01");
        Documento d = caja.abrirFactura("1-1111", "CONTADO");
        caja.agregarLinea(d, "PNT-03", 5);
        assertEquals(75, caja.consultarProducto("PNT-03").getExistencias());
        caja.cerrarDocumento(d);

        caja.procesarSiguienteEnvio();

        assertTrue(d.getEstadoActual().startsWith(ServicioFacturacion.ESTADO_RECHAZADO));
        assertEquals(80, caja.consultarProducto("PNT-03").getExistencias());
        assertEquals(1, caja.getDocumentosRechazados());
        assertEquals(0.0, caja.cerrarCajaDelDia(), 0.001);
    }

    @Test
    public void centralApagadoNoPierdeElDocumentoYReintentaAlVolver() throws Exception {
        ServicioFacturacion caja = caja("CAJA-01");
        servidor.detener(); // el central se cae

        Documento d = caja.abrirFactura("1-1111", "CONTADO");
        caja.agregarLinea(d, "PVC-050", 1);
        caja.cerrarDocumento(d);
        caja.iniciarProcesadorEnvioSegundoPlano();

        esperarHasta(() -> caja.getIntentosFallidos() >= 1, 5000);
        assertTrue(caja.getIntentosFallidos() >= 1);
        assertNotNull(caja.getUltimoProblemaEnvio());
        assertEquals(1, caja.getColaEnvio().tamano()); // sigue en la cola local
        assertEquals(ServicioFacturacion.ESTADO_SIN_CONEXION, d.getEstadoActual());

        // El central vuelve en el MISMO puerto
        servidor = new ServidorCentral(puerto, new ServicioCentral(inventarioCentral, new RepositorioDocumentosMemoria()));
        servidor.iniciar();

        esperarHasta(() -> "ENVIADO".equals(d.getEstadoActual()), 15000);
        caja.detenerProcesadorEnvio();
        assertEquals("ENVIADO", d.getEstadoActual());
        assertNull(caja.getUltimoProblemaEnvio());
        assertEquals("ABIERTO -> CERRADO -> PENDIENTE_ENVIO -> SIN_CONEXION_CENTRAL -> ENVIADO",
                d.verHistorialEstados());
    }

    @Test
    public void centralQueNoContestaProvocaTiempoDeEsperaControlado() throws Exception {
        try (ServerSocket mudo = new ServerSocket(0)) {
            Thread aceptaYCalla = new Thread(() -> {
                try (Socket s = mudo.accept()) {
                    Thread.sleep(3000); // nunca responde
                } catch (Exception ignorada) {
                    // fin de la prueba
                }
            });
            aceptaYCalla.setDaemon(true);
            aceptaYCalla.start();

            CanalEnvioDocumentos canal = new EnvioCentralSocket("localhost", mudo.getLocalPort(), "CAJA-01", 1000, 500);
            ServicioFacturacion caja = new ServicioFacturacion(new RepositorioClientesMemoria(),
                    new RepositorioProductosMemoria(), canal, null);
            Documento d = caja.abrirFactura("1-1111", "CONTADO");
            caja.agregarLinea(d, "PVC-050", 1);

            long inicio = System.currentTimeMillis();
            try {
                canal.enviar(d);
                fail("Debio agotarse el tiempo de espera");
            } catch (ServicioExternoException esperado) {
                assertTrue(esperado.getMessage().contains("no respondio a tiempo"));
            }
            assertTrue("Debe respetar el timeout de lectura", System.currentTimeMillis() - inicio < 2500);
        }
    }

    @Test
    public void reintentoTrasPerderElAckNoDuplicaElDocumento() {
        CanalEnvioDocumentos canal = new EnvioCentralSocket("localhost", puerto, "CAJA-01");
        ServicioFacturacion caja = new ServicioFacturacion(new RepositorioClientesMemoria(),
                new RepositorioProductosMemoria(), canal, null);
        Documento d = caja.abrirFactura("1-1111", "CONTADO");
        caja.agregarLinea(d, "PVC-050", 4);

        ConfirmacionEnvio primero = canal.enviar(d);
        ConfirmacionEnvio reintento = canal.enviar(d); // como si el ACK se hubiera perdido

        assertEquals(primero.getConsecutivo(), reintento.getConsecutivo());
        assertEquals(96, inventarioCentral.buscarPorCodigo("PVC-050").getExistencias());
    }

    @Test
    public void consultaDeStockYDisponibilidad() {
        EnvioCentralSocket canal = new EnvioCentralSocket("localhost", puerto, "CAJA-01");
        assertTrue(canal.estaDisponible());
        assertEquals(200, canal.consultarStockCentral("CEM-01"));
        servidor.detener();
        assertFalse(canal.estaDisponible());
    }

    @Test
    public void elServidorCierraLasConexionesAlDetenerse() throws Exception {
        AtomicInteger abiertas = new AtomicInteger();
        try (Socket s = new Socket("localhost", puerto)) {
            esperarHasta(() -> servidor.getConexionesActivas() == 1, 2000);
            abiertas.set(servidor.getConexionesActivas());
            servidor.detener();
            s.setSoTimeout(2000);
            assertEquals("El central cerro su lado", -1, s.getInputStream().read());
        }
        esperarHasta(() -> servidor.getConexionesActivas() == 0, 2000); // el hilo de la conexion termina
        assertEquals(1, abiertas.get());
        assertEquals(0, servidor.getConexionesActivas());
    }

    @Test
    public void lineaGiganteCortaLaConexionSinTumbarAlCentral() throws Exception {
        try (Socket s = new Socket("localhost", puerto)) {
            s.setSoTimeout(3000);
            java.io.OutputStream out = s.getOutputStream();
            byte[] basura = new byte[20_000];
            java.util.Arrays.fill(basura, (byte) 'A');
            try {
                out.write(basura);
                out.flush();
            } catch (java.io.IOException cortada) {
                // el central puede cerrar mientras aún se escribe
            }
            int leido;
            try {
                leido = s.getInputStream().read();
            } catch (java.io.IOException reiniciada) {
                leido = -1;
            }
            assertEquals("El central cierra la conexion", -1, leido);
        }
        assertTrue("El central sigue atendiendo", new EnvioCentralSocket("localhost", puerto, "C1").estaDisponible());
    }
}
