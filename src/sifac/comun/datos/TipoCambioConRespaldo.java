package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import sifac.comun.entidades.TipoCambio;

/**
 * Decorador de RepositorioTipoCambio con caché del último tipo de cambio
 * conocido (requisitos 14 y 15, Semana 13).
 *
 * Comportamiento definido:
 * 1. Si el último dato se obtuvo hace menos de "vigencia", se reutiliza sin
 *    salir a la red (no se consulta al BCCR por cada factura).
 * 2. Si no, consulta la fuente real (TipoCambioBCCR). Si responde, guarda el
 *    dato en memoria y en un archivo, para que sobreviva a un reinicio.
 * 3. Si la fuente falla y hay un dato conocido, lo devuelve y AVISA al usuario
 *    por AvisoDegradacion indicando de qué fecha es.
 * 4. Si la fuente falla y nunca hubo dato, lanza ServicioExternoException:
 *    la caja no puede facturar en dólares, pero sigue facturando en colones.
 *
 * Implementa la misma interfaz que decora, así la capa lógica no cambia.
 */
public class TipoCambioConRespaldo implements RepositorioTipoCambio {

    private final RepositorioTipoCambio fuente;
    private final Path archivoCache;
    private final long vigenciaMs;
    private final AvisoDegradacion aviso;

    private TipoCambio ultimoConocido;
    private long instanteUltimaConsulta; // 0 = nunca se confirmó con la fuente en esta ejecución

    public TipoCambioConRespaldo(RepositorioTipoCambio fuente, Path archivoCache,
            long vigenciaMs, AvisoDegradacion aviso) {
        this.fuente = fuente;
        this.archivoCache = archivoCache;
        this.vigenciaMs = vigenciaMs;
        this.aviso = aviso != null ? aviso : AvisoDegradacion.SILENCIOSO;
        this.ultimoConocido = leerCache();
        this.instanteUltimaConsulta = 0;
    }

    /*
     * synchronized: la caja y una prueba concurrente podrían pedir el tipo de
     * cambio a la vez; el monitor protege ultimoConocido e instanteUltimaConsulta.
     */
    @Override
    public synchronized TipoCambio obtenerMasReciente() {
        long ahora = System.currentTimeMillis();
        if (ultimoConocido != null && instanteUltimaConsulta > 0
                && ahora - instanteUltimaConsulta < vigenciaMs) {
            return ultimoConocido;
        }
        try {
            TipoCambio nuevo = fuente.obtenerMasReciente();
            if (nuevo == null) {
                throw new ServicioExternoException("la fuente no devolvio tipo de cambio");
            }
            ultimoConocido = nuevo;
            instanteUltimaConsulta = ahora;
            guardarCache(nuevo);
            return nuevo;
        } catch (RuntimeException ex) {
            if (ultimoConocido == null) {
                throw new ServicioExternoException("El BCCR no respondio y no hay un tipo de cambio conocido ("
                        + ex.getMessage() + ")", ex);
            }
            aviso.avisar("El BCCR no respondio (" + ex.getMessage()
                    + "). Se usa el ultimo tipo de cambio conocido: " + ultimoConocido);
            return ultimoConocido;
        }
    }

    @Override
    public synchronized TipoCambio obtenerPorFecha(String fecha) {
        try {
            return fuente.obtenerPorFecha(fecha);
        } catch (RuntimeException ex) {
            if (ultimoConocido != null && ultimoConocido.getFecha().equals(fecha)) {
                aviso.avisar("El BCCR no respondio; se usa el dato guardado del " + fecha);
                return ultimoConocido;
            }
            aviso.avisar("El BCCR no respondio y no hay dato guardado del " + fecha);
            return null;
        }
    }

    public synchronized TipoCambio getUltimoConocido() {
        return ultimoConocido;
    }

    // ------------------------- persistencia del caché -------------------------

    private TipoCambio leerCache() {
        if (archivoCache == null || !Files.exists(archivoCache)) {
            return null;
        }
        try (BufferedReader lector = Files.newBufferedReader(archivoCache, StandardCharsets.UTF_8)) {
            String linea = lector.readLine();
            if (linea == null) {
                return null;
            }
            String[] p = linea.trim().split(";");
            return new TipoCambio(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]));
        } catch (IOException | RuntimeException ex) {
            aviso.avisar("No se pudo leer el cache de tipo de cambio (" + ex.getMessage() + ")");
            return null;
        }
    }

    private void guardarCache(TipoCambio tc) {
        if (archivoCache == null) {
            return;
        }
        try {
            Path carpeta = archivoCache.toAbsolutePath().getParent();
            if (carpeta != null) {
                Files.createDirectories(carpeta);
            }
            try (BufferedWriter escritor = Files.newBufferedWriter(archivoCache, StandardCharsets.UTF_8)) {
                escritor.write(String.format(Locale.US, "%s;%.4f;%.4f", tc.getFecha(), tc.getCompra(), tc.getVenta()));
                escritor.newLine();
            }
        } catch (IOException ex) {
            aviso.avisar("No se pudo guardar el cache de tipo de cambio (" + ex.getMessage() + ")");
        }
    }
}
