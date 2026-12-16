package sifac.comun.datos;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import sifac.comun.entidades.TipoCambio;
import sifac.comun.logica.ServicioTipoCambio;

/**
 * Degradación con gracia del tipo de cambio (requisito 15) sin depender de
 * internet: la fuente es un doble de prueba que se puede "apagar".
 */
public class TipoCambioConRespaldoTest {

    /** Fuente controlable: responde o falla según el indicador "caida". */
    private static class FuenteFalsa implements RepositorioTipoCambio {

        boolean caida = false;
        int consultas = 0;
        TipoCambio dato = new TipoCambio("2026-12-15", 439.50, 445.11);

        @Override
        public TipoCambio obtenerPorFecha(String fecha) {
            consultas++;
            if (caida) {
                throw new ServicioExternoException("sin conexion");
            }
            return dato.getFecha().equals(fecha) ? dato : null;
        }

        @Override
        public TipoCambio obtenerMasReciente() {
            consultas++;
            if (caida) {
                throw new ServicioExternoException("sin conexion");
            }
            return dato;
        }
    }

    @Test
    public void conFuenteDisponibleDevuelveElDatoFrescoSinAvisos() {
        FuenteFalsa fuente = new FuenteFalsa();
        List<String> avisos = new ArrayList<>();
        TipoCambioConRespaldo repo = new TipoCambioConRespaldo(fuente, null, 0, avisos::add);

        assertEquals(445.11, repo.obtenerMasReciente().getVenta(), 0.001);
        assertTrue(avisos.isEmpty());
    }

    @Test
    public void siLaFuenteCaeUsaElUltimoConocidoYAvisa() {
        FuenteFalsa fuente = new FuenteFalsa();
        List<String> avisos = new ArrayList<>();
        TipoCambioConRespaldo repo = new TipoCambioConRespaldo(fuente, null, 0, avisos::add);
        repo.obtenerMasReciente();

        fuente.caida = true;
        TipoCambio respaldo = repo.obtenerMasReciente();

        assertEquals(445.11, respaldo.getVenta(), 0.001);
        assertEquals(1, avisos.size());
        assertTrue(avisos.get(0).contains("ultimo tipo de cambio conocido"));
    }

    @Test(expected = ServicioExternoException.class)
    public void sinFuenteNiDatoConocidoLanzaExcepcion() {
        FuenteFalsa fuente = new FuenteFalsa();
        fuente.caida = true;
        new TipoCambioConRespaldo(fuente, null, 0, AvisoDegradacion.SILENCIOSO).obtenerMasReciente();
    }

    @Test
    public void dentroDeLaVigenciaNoVuelveAConsultarLaFuente() {
        FuenteFalsa fuente = new FuenteFalsa();
        TipoCambioConRespaldo repo = new TipoCambioConRespaldo(fuente, null, 60_000, AvisoDegradacion.SILENCIOSO);
        repo.obtenerMasReciente();
        repo.obtenerMasReciente();
        repo.obtenerMasReciente();
        assertEquals(1, fuente.consultas);
    }

    @Test
    public void elCacheEnArchivoSobreviveAUnReinicio() throws Exception {
        Path archivo = Files.createTempFile("tc-cache", ".txt");
        Files.delete(archivo);
        try {
            FuenteFalsa fuente = new FuenteFalsa();
            new TipoCambioConRespaldo(fuente, archivo, 0, AvisoDegradacion.SILENCIOSO).obtenerMasReciente();
            assertTrue(Files.exists(archivo));

            // "Reinicio": nueva instancia con la fuente caída desde el principio
            FuenteFalsa caida = new FuenteFalsa();
            caida.caida = true;
            List<String> avisos = new ArrayList<>();
            TipoCambioConRespaldo repo = new TipoCambioConRespaldo(caida, archivo, 0, avisos::add);
            TipoCambio tc = repo.obtenerMasReciente();

            assertEquals("2026-12-15", tc.getFecha());
            assertEquals(439.50, tc.getCompra(), 0.001);
            assertEquals(1, avisos.size());
        } finally {
            Files.deleteIfExists(archivo);
        }
    }

    @Test
    public void servicioConvierteConLaTasaDeVenta() {
        ServicioTipoCambio servicio = new ServicioTipoCambio(
                new TipoCambioConRespaldo(new FuenteFalsa(), null, 0, AvisoDegradacion.SILENCIOSO));
        assertEquals(4451.10, servicio.convertirAColonesParaPagar(10), 0.001);
        assertEquals(10.00, servicio.convertirADolaresParaPagar(4451.10), 0.001);
    }

    @Test
    public void extraeElUltimoDatoNumericoDelJsonDelBccr() {
        String json = "{\"estado\":true,\"datos\":[{\"codigoIndicador\":\"318\",\"series\":["
                + "{\"fecha\":\"2026-12-14\",\"valorDatoPorPeriodo\":445.67000000},"
                + "{\"fecha\":\"2026-12-15\",\"valorDatoPorPeriodo\":445.11000000},"
                + "{\"fecha\":\"2026-12-16\",\"valorDatoPorPeriodo\":null}]}]}";
        TipoCambioBCCR.DatoSerie dato = TipoCambioBCCR.extraerUltimoDato(json);
        assertEquals("2026-12-15", dato.fechaIso);
        assertEquals(445.11, dato.valor, 0.0001);
    }

    @Test(expected = ServicioExternoException.class)
    public void bccrSinTokenFallaConExcepcionControlada() {
        new TipoCambioBCCR("").obtenerMasReciente();
    }
}
