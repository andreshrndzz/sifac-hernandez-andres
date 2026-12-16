package sifac.central.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import sifac.central.entidades.RegistroDocumento;

/**
 * Implementación en archivo plano: cada documento registrado se agrega como
 * una línea al final del archivo. Al arrancar se vuelve a leer, así el
 * consecutivo continúa donde quedó y un reintento de una caja después de un
 * reinicio del central sigue siendo reconocido (idempotencia).
 *
 * Formato: consecutivo|idCaja|numero|tipo|cedula|moneda|total|recibido
 */
public class RepositorioDocumentosArchivo extends RepositorioDocumentosMemoria {

    private final Path archivo;

    public RepositorioDocumentosArchivo(Path archivo) throws IOException {
        this.archivo = archivo;
        Path carpeta = archivo.toAbsolutePath().getParent();
        if (carpeta != null) {
            Files.createDirectories(carpeta);
        }
        cargar();
    }

    private void cargar() throws IOException {
        if (!Files.exists(archivo)) {
            return;
        }
        try (BufferedReader lector = Files.newBufferedReader(archivo, StandardCharsets.UTF_8)) {
            String linea;
            while ((linea = lector.readLine()) != null) {
                String[] p = linea.split("\\|", -1);
                if (p.length == 8) {
                    super.guardar(new RegistroDocumento(p[0], p[1], p[2], p[3], p[4], p[5],
                            Double.parseDouble(p[6]), p[7]));
                }
            }
        }
    }

    /**
     * Primero escribe en disco y luego en memoria: si la escritura falla, el
     * documento no queda registrado a medias y la caja recibirá un error.
     */
    @Override
    public void guardar(RegistroDocumento r) {
        String linea = String.join("|", r.getConsecutivo(), r.getIdCaja(), r.getNumeroLocal(), r.getTipo(),
                r.getCedula(), r.getMoneda(), String.format(Locale.US, "%.2f", r.getTotal()), r.getRecibido());
        try (BufferedWriter escritor = Files.newBufferedWriter(archivo, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            escritor.write(linea);
            escritor.newLine();
        } catch (IOException ex) {
            throw new UncheckedIOException("No se pudo guardar el documento en " + archivo, ex);
        }
        super.guardar(r);
    }
}
