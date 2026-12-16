package sifac.central.logica;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;
import sifac.central.datos.RepositorioDocumentosArchivo;
import sifac.central.datos.RepositorioDocumentosMemoria;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.datos.SolicitudRegistro;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaContado;
import sifac.comun.entidades.NotaCredito;
import sifac.comun.entidades.Proforma;

/**
 * Reglas del Servidor Central (requisitos 12 y 13) probadas sin sockets.
 * Catálogo inicial (RepositorioProductosMemoria): PVC-050 = 100 u a 1000.
 */
public class ServicioCentralTest {

    private RepositorioProductosMemoria inventario;
    private ServicioCentral central;
    private final Cliente cliente = new Cliente("104560789", "MARTA FLORES ORTIZ");

    @Before
    public void preparar() {
        inventario = new RepositorioProductosMemoria();
        central = new ServicioCentral(inventario, new RepositorioDocumentosMemoria());
    }

    /** Arma la solicitud igual que lo haría la caja: con el codificador del protocolo. */
    private SolicitudRegistro solicitud(String caja, Documento d) {
        return ProtocoloCentral.decodificarDocumento(ProtocoloCentral.codificarDocumento(caja, d));
    }

    private Documento factura(String numero, String codigo, int cantidad) {
        Documento d = new FacturaContado(numero, cliente);
        d.agregarLinea(new RepositorioProductosMemoria().buscarPorCodigo(codigo), cantidad);
        return d;
    }

    private int stock(String codigo) {
        return inventario.buscarPorCodigo(codigo).getExistencias();
    }

    @Test
    public void registraAsignaConsecutivoYDescuentaInventario() {
        ConfirmacionEnvio c = central.registrar(solicitud("CAJA-01", factura("FC-001", "PVC-050", 10)));

        assertTrue(c.isAceptado());
        assertEquals("CEN-000001", c.getConsecutivo());
        assertEquals(90, stock("PVC-050"));
    }

    @Test
    public void consecutivoEsGlobalEntreCajas() {
        assertEquals("CEN-000001", central.registrar(solicitud("CAJA-01", factura("FC-001", "PVC-050", 1))).getConsecutivo());
        assertEquals("CEN-000002", central.registrar(solicitud("CAJA-02", factura("FC-001", "PVC-050", 1))).getConsecutivo());
        assertEquals("CEN-000003", central.registrar(solicitud("CAJA-01", factura("FC-002", "PVC-050", 1))).getConsecutivo());
    }

    @Test
    public void reintentoDelMismoDocumentoEsIdempotente() {
        SolicitudRegistro s = solicitud("CAJA-01", factura("FC-001", "PVC-050", 10));
        ConfirmacionEnvio primero = central.registrar(s);
        ConfirmacionEnvio reintento = central.registrar(s);

        assertEquals(primero.getConsecutivo(), reintento.getConsecutivo());
        assertEquals(90, stock("PVC-050")); // no descuenta dos veces
        assertEquals(1, central.cantidadRegistrados());
        assertEquals(1, central.getReintentosReconocidos());
    }

    @Test
    public void mismoNumeroConOtroTotalSeRechazaComoConflicto() {
        central.registrar(solicitud("CAJA-01", factura("FC-001", "PVC-050", 10)));
        ConfirmacionEnvio c = central.registrar(solicitud("CAJA-01", factura("FC-001", "PVC-050", 20)));

        assertFalse(c.isAceptado());
        assertEquals(90, stock("PVC-050"));
    }

    @Test
    public void rechazaSiNoAlcanzaElInventarioYNoConsumeConsecutivo() {
        ConfirmacionEnvio c = central.registrar(solicitud("CAJA-01", factura("FC-001", "PNT-03", 81)));

        assertFalse(c.isAceptado());
        assertTrue(c.getMotivo().contains("Existencias insuficientes"));
        assertEquals(80, stock("PNT-03"));
        assertEquals("CEN-000001", central.registrar(solicitud("CAJA-01", factura("FC-002", "PNT-03", 1))).getConsecutivo());
    }

    @Test
    public void inventarioEsTodoONada() {
        Documento d = new FacturaContado("FC-001", cliente);
        RepositorioProductosMemoria catalogoCaja = new RepositorioProductosMemoria();
        d.agregarLinea(catalogoCaja.buscarPorCodigo("PVC-050"), 10);   // alcanza
        d.agregarLinea(catalogoCaja.buscarPorCodigo("PNT-03"), 500);   // no alcanza

        ConfirmacionEnvio c = central.registrar(solicitud("CAJA-01", d));

        assertFalse(c.isAceptado());
        assertEquals("La primera linea se debe revertir", 100, stock("PVC-050"));
        assertEquals(80, stock("PNT-03"));
    }

    @Test
    public void notaCreditoReponeYProformaNoTocaEnElCentral() {
        Documento nota = new NotaCredito("NC-001", cliente);
        nota.agregarLinea(new RepositorioProductosMemoria().buscarPorCodigo("PVC-050"), 5);
        Documento proforma = new Proforma("PRO-001", cliente, 15);
        proforma.agregarLinea(new RepositorioProductosMemoria().buscarPorCodigo("PVC-050"), 500);

        assertTrue(central.registrar(solicitud("CAJA-01", nota)).isAceptado());
        assertTrue(central.registrar(solicitud("CAJA-01", proforma)).isAceptado());
        assertEquals(105, stock("PVC-050"));
    }

    @Test
    public void totalAlteradoSeRechaza() {
        String linea = ProtocoloCentral.codificarDocumento("CAJA-01", factura("FC-001", "PVC-050", 10))
                .replace("|10735.00|", "|1.00|");
        ConfirmacionEnvio c = central.registrar(ProtocoloCentral.decodificarDocumento(linea));
        assertFalse(c.isAceptado());
        assertEquals(100, stock("PVC-050"));
    }

    @Test
    public void productoQueNoExisteEnElCentralSeRechaza() {
        String linea = ProtocoloCentral.codificarDocumento("CAJA-01", factura("FC-001", "PVC-050", 1))
                .replace("PVC-050*1", "XXX-999*1");
        assertFalse(central.registrar(ProtocoloCentral.decodificarDocumento(linea)).isAceptado());
    }

    /**
     * Requisito 13: 8 cajas registran 25 documentos cada una AL MISMO TIEMPO,
     * pidiendo 1 unidad de un producto con 80 unidades. Deben aprobarse
     * exactamente 80, con 80 consecutivos distintos y el stock en 0.
     */
    @Test
    public void peticionesConcurrentesMantienenConsecutivoEInventarioConsistentes() throws Exception {
        int cajas = 8;
        int porCaja = 25;
        CountDownLatch largada = new CountDownLatch(1);
        List<String> consecutivos = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger rechazos = new AtomicInteger();

        Thread[] hilos = new Thread[cajas];
        for (int i = 0; i < cajas; i++) {
            String idCaja = "CAJA-" + (i + 1);
            hilos[i] = new Thread(() -> {
                try {
                    largada.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int j = 1; j <= porCaja; j++) {
                    ConfirmacionEnvio c = central.registrar(
                            solicitud(idCaja, factura(String.format("FC-%03d", j), "PNT-03", 1)));
                    if (c.isAceptado()) {
                        consecutivos.add(c.getConsecutivo());
                    } else {
                        rechazos.incrementAndGet();
                    }
                }
            });
            hilos[i].start();
        }
        largada.countDown();
        for (Thread h : hilos) {
            h.join();
        }

        Set<String> unicos = new HashSet<>(consecutivos);
        assertEquals(80, consecutivos.size());
        assertEquals("Ningun consecutivo repetido", 80, unicos.size());
        assertTrue(unicos.contains("CEN-000001") && unicos.contains("CEN-000080"));
        assertEquals(cajas * porCaja - 80, rechazos.get());
        assertEquals(0, stock("PNT-03"));
    }

    @Test
    public void elArchivoConservaConsecutivoEIdempotenciaTrasReiniciar() throws Exception {
        Path archivo = Files.createTempFile("central", ".txt");
        try {
            ServicioCentral primero = new ServicioCentral(new RepositorioProductosMemoria(),
                    new RepositorioDocumentosArchivo(archivo));
            SolicitudRegistro s = solicitud("CAJA-01", factura("FC-001", "PVC-050", 2));
            assertEquals("CEN-000001", primero.registrar(s).getConsecutivo());

            // "Reinicio" del central: nuevo servicio leyendo el mismo archivo
            ServicioCentral reiniciado = new ServicioCentral(new RepositorioProductosMemoria(),
                    new RepositorioDocumentosArchivo(archivo));
            assertEquals("CEN-000001", reiniciado.registrar(s).getConsecutivo());
            assertEquals("CEN-000002", reiniciado.registrar(
                    solicitud("CAJA-01", factura("FC-002", "PVC-050", 2))).getConsecutivo());
        } finally {
            Files.deleteIfExists(archivo);
        }
    }
}
