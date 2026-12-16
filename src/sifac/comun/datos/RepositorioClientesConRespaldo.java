package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import sifac.comun.entidades.Cliente;

/**
 * Decorador de RepositorioClientes con caché del último dato conocido
 * (requisitos 10 y 15). Es el "archivo nuevo" de la Entrega 2: se conecta en
 * ConsolaCaja.main con UNA línea, sin tocar ServicioFacturacion.
 *
 * Comportamiento definido:
 * - Padrón responde con el cliente: se devuelve y se recuerda (memoria + archivo).
 * - Padrón responde NOTFOUND: se devuelve null (el cliente no existe; no se
 *   usa el caché, porque el padrón sí contestó).
 * - Padrón no responde y la cédula está en caché: se devuelve el último nombre
 *   conocido y se avisa al usuario.
 * - Padrón no responde y la cédula no está en caché: se devuelve el cliente con
 *   el nombre pendiente y se avisa; la venta no se pierde por la caída.
 */
public class RepositorioClientesConRespaldo implements RepositorioClientes {

    public static final String NOMBRE_PENDIENTE = "(NOMBRE PENDIENTE - PADRON NO DISPONIBLE)";

    private final RepositorioClientes fuente;
    private final Path archivoCache;
    private final AvisoDegradacion aviso;
    private final Map<String, String> nombresConocidos = new HashMap<>();

    public RepositorioClientesConRespaldo(RepositorioClientes fuente, Path archivoCache, AvisoDegradacion aviso) {
        this.fuente = fuente;
        this.archivoCache = archivoCache;
        this.aviso = aviso != null ? aviso : AvisoDegradacion.SILENCIOSO;
        cargarCache();
    }

    @Override
    public Cliente buscarPorCedula(String cedula) {
        Cliente cliente;
        try {
            cliente = fuente.buscarPorCedula(cedula);
        } catch (ServicioExternoException ex) {
            return respaldo(cedula.trim(), ex);
        }
        if (cliente != null) {
            recordar(cliente);
        }
        return cliente;
    }

    private Cliente respaldo(String cedula, ServicioExternoException causa) {
        String nombre;
        synchronized (nombresConocidos) {
            nombre = nombresConocidos.get(cedula);
        }
        if (nombre != null) {
            aviso.avisar("Padron no disponible (" + causa.getMessage()
                    + "). Se usa el ultimo nombre conocido para " + cedula + ".");
            return new Cliente(cedula, nombre);
        }
        aviso.avisar("Padron no disponible (" + causa.getMessage() + ") y la cedula " + cedula
                + " no esta en el cache. Se continua con el nombre pendiente.");
        return new Cliente(cedula, NOMBRE_PENDIENTE);
    }

    private void recordar(Cliente c) {
        boolean nuevo;
        synchronized (nombresConocidos) {
            nuevo = !c.getNombre().equals(nombresConocidos.put(c.getCedula(), c.getNombre()));
        }
        if (nuevo && archivoCache != null) {
            agregarAlArchivo(c);
        }
    }

    public int cantidadEnCache() {
        synchronized (nombresConocidos) {
            return nombresConocidos.size();
        }
    }

    // ------------------------- persistencia del caché -------------------------

    private void cargarCache() {
        if (archivoCache == null || !Files.exists(archivoCache)) {
            return;
        }
        try (BufferedReader lector = Files.newBufferedReader(archivoCache, StandardCharsets.UTF_8)) {
            String linea;
            while ((linea = lector.readLine()) != null) {
                int i = linea.indexOf('|');
                if (i > 0) {
                    nombresConocidos.put(linea.substring(0, i), linea.substring(i + 1)); // la última línea gana
                }
            }
        } catch (IOException ex) {
            aviso.avisar("No se pudo leer el cache de clientes (" + ex.getMessage() + ")");
        }
    }

    private void agregarAlArchivo(Cliente c) {
        try {
            Path carpeta = archivoCache.toAbsolutePath().getParent();
            if (carpeta != null) {
                Files.createDirectories(carpeta);
            }
            try (BufferedWriter escritor = Files.newBufferedWriter(archivoCache, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                escritor.write(c.getCedula() + "|" + c.getNombre());
                escritor.newLine();
            }
        } catch (IOException ex) {
            aviso.avisar("No se pudo guardar el cache de clientes (" + ex.getMessage() + ")");
        }
    }
}
