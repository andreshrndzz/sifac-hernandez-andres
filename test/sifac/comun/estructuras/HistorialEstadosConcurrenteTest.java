package sifac.comun.estructuras;

import static org.junit.Assert.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

/**
 * Verifica la corrección del historial compartido entre hilos (retroalimentación
 * de la Entrega 1): varios escritores y un lector recorren la misma cadena sin
 * perder nodos y sin que el recorrido vea una cadena inconsistente.
 */
public class HistorialEstadosConcurrenteTest {

    @Test
    public void escritoresConcurrentesNoPierdenEstados() throws Exception {
        HistorialEstados historial = new HistorialEstados();
        int hilos = 8;
        int porHilo = 500;
        CountDownLatch salida = new CountDownLatch(1);
        AtomicReference<Throwable> errorLector = new AtomicReference<>();

        Thread[] escritores = new Thread[hilos];
        for (int i = 0; i < hilos; i++) {
            final int id = i;
            escritores[i] = new Thread(() -> {
                try {
                    salida.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int j = 0; j < porHilo; j++) {
                    historial.registrarEstado("H" + id + "-" + j);
                }
            });
            escritores[i].start();
        }
        // Lector que recorre la cadena mientras crece (como el menú de la caja)
        Thread lector = new Thread(() -> {
            try {
                salida.await();
                for (int k = 0; k < 200; k++) {
                    String texto = historial.verHistorial();
                    int nodosVistos = texto.equals("SIN ESTADO") ? 0 : texto.split(" -> ").length;
                    assertTrue(nodosVistos <= historial.getCantidad());
                }
            } catch (Throwable t) {
                errorLector.set(t);
            }
        });
        lector.start();

        salida.countDown();
        for (Thread t : escritores) {
            t.join();
        }
        lector.join();

        assertNull("El lector observo una cadena inconsistente", errorLector.get());
        assertEquals(hilos * porHilo, historial.getCantidad());
        assertEquals(hilos * porHilo, historial.verHistorial().split(" -> ").length);
    }

    @Test
    public void estadoActualEsElUltimoRegistrado() {
        HistorialEstados historial = new HistorialEstados();
        assertEquals("SIN ESTADO", historial.getEstadoActual());
        historial.registrarEstado("ABIERTO");
        historial.registrarEstado("CERRADO");
        assertEquals("CERRADO", historial.getEstadoActual());
        assertTrue(historial.contiene("ABIERTO"));
        assertFalse(historial.contiene("ENVIADO"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void estadoVacioSeRechaza() {
        new HistorialEstados().registrarEstado("  ");
    }
}
