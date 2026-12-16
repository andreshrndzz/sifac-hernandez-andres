package sifac.comun.datos;

import static org.junit.Assert.*;

import org.junit.Test;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaCredito;
import sifac.comun.entidades.Producto;

/**
 * Codificación y decodificación del protocolo Caja <-> Central, incluidos
 * los casos de rechazo por mensajes mal formados.
 */
public class ProtocoloCentralTest {

    private Documento facturaDePrueba() {
        Documento d = new FacturaCredito("FCR-007", new Cliente("104560789", "MARTA | FLORES; ORTIZ"));
        d.agregarLinea(new Producto("PVC-050", "Tubo", 1000, 100), 10);
        d.agregarLinea(new Producto("CEM-01", "Cemento", 7500, 100), 2);
        return d;
    }

    @Test
    public void idaYVueltaConservaLosDatos() {
        String linea = ProtocoloCentral.codificarDocumento("CAJA-01", facturaDePrueba());
        SolicitudRegistro s = ProtocoloCentral.decodificarDocumento(linea);

        assertEquals("CAJA-01", s.getIdCaja());
        assertEquals("FCR-007", s.getNumeroLocal());
        assertEquals("FacturaCredito", s.getTipo());
        assertEquals("CAJA-01/FCR-007", s.getClave());
        assertEquals(2, s.getLineas().size());
        assertEquals("CEM-01", s.getLineas().get(1).getCodigo());
        assertEquals(2, s.getLineas().get(1).getCantidad());
        assertEquals(28815.00, s.getTotalDeclarado(), 0.01);
    }

    @Test
    public void losSeparadoresEnElNombreNoRompenElMensaje() {
        String linea = ProtocoloCentral.codificarDocumento("CAJA-01", facturaDePrueba());
        assertEquals(10, linea.split("\\|", -1).length);
        assertEquals("MARTA   FLORES  ORTIZ", ProtocoloCentral.decodificarDocumento(linea).getNombre());
    }

    @Test
    public void documentoEnDolaresViajaConSuTipoDeCambio() {
        Documento d = facturaDePrueba();
        d.facturarEnDolares(445.11);
        SolicitudRegistro s = ProtocoloCentral.decodificarDocumento(ProtocoloCentral.codificarDocumento("C1", d));
        assertEquals("USD", s.getMoneda());
        assertEquals(445.11, s.getTipoCambio(), 0.0001);
    }

    @Test(expected = IllegalArgumentException.class)
    public void faltanCamposSeRechaza() {
        ProtocoloCentral.decodificarDocumento("DOCUMENTO|CAJA-01|FC-001");
    }

    @Test(expected = IllegalArgumentException.class)
    public void cantidadNoNumericaSeRechaza() {
        ProtocoloCentral.decodificarDocumento(
                "DOCUMENTO|C1|FC-001|FacturaContado|1|A|CRC|1.0|100.00|PVC-050*diez");
    }

    @Test(expected = IllegalArgumentException.class)
    public void cantidadCeroSeRechaza() {
        ProtocoloCentral.decodificarDocumento(
                "DOCUMENTO|C1|FC-001|FacturaContado|1|A|CRC|1.0|100.00|PVC-050*0");
    }

    @Test
    public void interpretaAckYRechazo() {
        ConfirmacionEnvio ok = ProtocoloCentral.interpretarRespuesta("ACK|C1|FC-001|CEN-000009", "C1", "FC-001");
        ConfirmacionEnvio no = ProtocoloCentral.interpretarRespuesta("RECHAZO|C1|FC-001|sin stock", "C1", "FC-001");
        assertTrue(ok.isAceptado());
        assertEquals("CEN-000009", ok.getConsecutivo());
        assertFalse(no.isAceptado());
        assertEquals("sin stock", no.getMotivo());
    }

    @Test(expected = ServicioExternoException.class)
    public void ackDeOtroDocumentoEsFallaDeComunicacion() {
        ProtocoloCentral.interpretarRespuesta("ACK|C1|FC-999|CEN-000009", "C1", "FC-001");
    }

    @Test(expected = ServicioExternoException.class)
    public void sinRespuestaEsFallaDeComunicacion() {
        ProtocoloCentral.interpretarRespuesta(null, "C1", "FC-001");
    }

    @Test(expected = IllegalArgumentException.class)
    public void tipoDesconocidoEnLaFabricaSeRechaza() {
        FabricaDocumentos.crear("Recibo", "R-1", new Cliente("1", "X"));
    }
}
