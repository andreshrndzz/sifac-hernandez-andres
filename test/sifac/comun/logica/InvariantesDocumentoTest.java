package sifac.comun.logica;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;
import sifac.comun.datos.RepositorioClientesMemoria;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.entidades.Documento;

/**
 * Pruebas de las correcciones señaladas en la retroalimentación de la Entrega 1:
 * 1) el efecto sobre el inventario depende del tipo de documento;
 * 2) un documento cerrado no se puede modificar ni volver a cerrar.
 */
public class InvariantesDocumentoTest {

    private ServicioFacturacion servicio;

    @Before
    public void preparar() {
        servicio = new ServicioFacturacion(new RepositorioClientesMemoria(), new RepositorioProductosMemoria());
    }

    private int stock(String codigo) {
        return servicio.consultarProducto(codigo).getExistencias();
    }

    // ---------------- Inventario según el tipo de documento ----------------

    @Test
    public void proformaNoDescuentaExistencias() {
        Documento proforma = servicio.abrirProforma("1-1111", 15);
        servicio.agregarLinea(proforma, "PVC-050", 10);

        assertEquals(100, stock("PVC-050"));
        assertEquals(11300.00, proforma.calcularTotal(), 0.01);
    }

    @Test
    public void proformaPuedeCotizarMasDeLoQueHayEnBodega() {
        Documento proforma = servicio.abrirProforma("1-1111", 15);
        servicio.agregarLinea(proforma, "PVC-050", 500);

        assertEquals(100, stock("PVC-050"));
        assertEquals(1, proforma.getLineas().size());
    }

    @Test
    public void deshacerEnProformaNoAlteraExistencias() {
        Documento proforma = servicio.abrirProforma("1-1111", 15);
        servicio.agregarLinea(proforma, "PVC-050", 10);

        assertTrue(servicio.deshacerUltimaLinea(proforma));
        assertEquals(100, stock("PVC-050"));
    }

    @Test
    public void notaCreditoReponeExistencias() {
        Documento nota = servicio.abrirNotaCredito("3-3333");
        servicio.agregarLinea(nota, "PVC-050", 10);

        assertEquals(110, stock("PVC-050"));
        assertEquals(-11300.00, nota.calcularTotal(), 0.01);
    }

    @Test
    public void deshacerEnNotaCreditoRevierteLaReposicion() {
        Documento nota = servicio.abrirNotaCredito("3-3333");
        servicio.agregarLinea(nota, "PVC-050", 10);

        assertTrue(servicio.deshacerUltimaLinea(nota));
        assertEquals(100, stock("PVC-050"));
    }

    @Test
    public void facturaCreditoTambienDescuentaYRechazaSiNoAlcanza() {
        Documento factura = servicio.abrirFactura("2-2222", "CREDITO");
        servicio.agregarLinea(factura, "PNT-03", 80);
        assertEquals(0, stock("PNT-03"));
        try {
            servicio.agregarLinea(factura, "PNT-03", 1);
            fail("Debio rechazar la venta sin existencias");
        } catch (IllegalArgumentException esperado) {
            assertEquals(0, stock("PNT-03"));
            assertEquals(1, factura.getLineas().size());
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void productoInexistenteSeRechaza() {
        Documento factura = servicio.abrirFactura("1-1111", "CONTADO");
        servicio.agregarLinea(factura, "NO-EXISTE", 1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void cantidadNegativaSeRechazaInclusoEnProforma() {
        Documento proforma = servicio.abrirProforma("1-1111", 15);
        servicio.agregarLinea(proforma, "PVC-050", -3);
    }

    // ---------------- Documento cerrado protegido ----------------

    private Documento facturaCerrada() {
        Documento factura = servicio.abrirFactura("1-1111", "CONTADO");
        servicio.agregarLinea(factura, "PVC-050", 5);
        servicio.cerrarDocumento(factura);
        return factura;
    }

    @Test
    public void agregarLineaADocumentoCerradoSeRechazaSinTocarInventario() {
        Documento factura = facturaCerrada();
        int stockAntes = stock("PVC-050");
        try {
            servicio.agregarLinea(factura, "PVC-050", 3);
            fail("Un documento cerrado no debe aceptar lineas");
        } catch (IllegalStateException esperado) {
            assertEquals(stockAntes, stock("PVC-050"));
            assertEquals(1, factura.getLineas().size());
        }
    }

    @Test
    public void cerrarDosVecesSeRechazaYNoSeEncolaDeNuevo() {
        Documento factura = facturaCerrada();
        try {
            servicio.cerrarDocumento(factura);
            fail("No se debe poder cerrar dos veces");
        } catch (IllegalStateException esperado) {
            assertEquals(1, servicio.getColaEnvio().tamano());
            assertEquals(1, servicio.getDocumentosDelDia().size());
            assertEquals("ABIERTO -> CERRADO -> PENDIENTE_ENVIO", factura.verHistorialEstados());
        }
    }

    @Test
    public void deshacerSobreDocumentoCerradoDevuelveFalse() {
        Documento factura = facturaCerrada();
        assertFalse(servicio.deshacerUltimaLinea(factura));
        assertEquals(1, factura.getLineas().size());
        assertEquals(95, stock("PVC-050"));
    }

    @Test(expected = IllegalStateException.class)
    public void laEntidadTambienProtegeSusLineasAlEstarCerrada() {
        Documento factura = facturaCerrada();
        factura.agregarLinea(servicio.consultarProducto("PVC-050"), 1);
    }

    @Test
    public void cerrarDocumentoSinLineasSeRechaza() {
        Documento factura = servicio.abrirFactura("1-1111", "CONTADO");
        try {
            servicio.cerrarDocumento(factura);
            fail("Un documento vacio no se debe cerrar");
        } catch (IllegalStateException esperado) {
            assertFalse(factura.estaCerrado());
            assertEquals(0, servicio.getColaEnvio().tamano());
        }
    }

    @Test
    public void deshacerNoTocaOtroDocumento() {
        Documento f1 = servicio.abrirFactura("1-1111", "CONTADO");
        servicio.agregarLinea(f1, "PVC-050", 5);
        Documento f2 = servicio.abrirFactura("2-2222", "CONTADO");

        assertFalse(servicio.deshacerUltimaLinea(f2));
        assertEquals(1, f1.getLineas().size());
        assertEquals(95, stock("PVC-050"));
    }
}
