package sifac.central.servidor;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import sifac.central.logica.ServicioCentral;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.SolicitudRegistro;
import sifac.comun.entidades.ConfirmacionEnvio;

/**
 * Atiende UNA conexión de caja en su propio hilo (requisito 12): lee peticiones
 * línea por línea hasta SALIR, fin de flujo o inactividad, y contesta cada una.
 * La red vive aquí; las reglas viven en ServicioCentral.
 */
public class AtencionCaja implements Runnable {

    private static final int INACTIVIDAD_MS = 60_000;
    /** Ningún mensaje legítimo se acerca a este tamaño; evita agotar memoria con una línea infinita. */
    static final int LARGO_MAXIMO_LINEA = 8 * 1024;

    private final Socket socket;
    private final ServicioCentral servicio;
    private final Runnable alTerminar;

    public AtencionCaja(Socket socket, ServicioCentral servicio, Runnable alTerminar) {
        this.socket = socket;
        this.servicio = servicio;
        this.alTerminar = alTerminar;
    }

    @Override
    public void run() {
        String yo = Thread.currentThread().getName();
        String origen = String.valueOf(socket.getRemoteSocketAddress());
        ServidorCentral.log(yo, "conexion abierta desde " + origen);
        // try-with-resources: al salir, por la razón que sea, se cierran el
        // lector, el escritor y el socket, en orden inverso al de apertura.
        try (Socket s = socket;
                BufferedReader entrada = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter salida = new BufferedWriter(
                        new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {
            s.setSoTimeout(INACTIVIDAD_MS);
            String linea;
            while ((linea = leerLineaLimitada(entrada)) != null) {
                linea = linea.trim();
                if (linea.equals(ProtocoloCentral.SALIR)) {
                    break;
                }
                String respuesta = responder(linea, yo);
                salida.write(respuesta);
                salida.newLine();
                salida.flush();
            }
        } catch (SocketTimeoutException ex) {
            ServidorCentral.log(yo, "conexion inactiva por " + (INACTIVIDAD_MS / 1000) + " s, se cierra");
        } catch (IOException ex) {
            ServidorCentral.log(yo, "conexion interrumpida: " + ex.getMessage());
        } finally {
            alTerminar.run();
            ServidorCentral.log(yo, "conexion cerrada (" + origen + ")");
        }
    }

    /**
     * Como readLine, pero corta la conexión si la línea supera LARGO_MAXIMO_LINEA
     * caracteres (readLine acumularía sin límite hasta encontrar un salto de línea).
     */
    static String leerLineaLimitada(BufferedReader entrada) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = entrada.read()) != -1) {
            if (c == '\n') {
                return sb.toString();
            }
            if (c != '\r') {
                if (sb.length() >= LARGO_MAXIMO_LINEA) {
                    throw new IOException("linea de mas de " + LARGO_MAXIMO_LINEA + " caracteres");
                }
                sb.append((char) c);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private String responder(String linea, String yo) {
        String comando = linea.contains("|") ? linea.substring(0, linea.indexOf('|')) : linea;
        try {
            switch (comando) {
                case ProtocoloCentral.DOCUMENTO:
                    SolicitudRegistro s = ProtocoloCentral.decodificarDocumento(linea);
                    ConfirmacionEnvio c = servicio.registrar(s);
                    ServidorCentral.log(yo, s.getClave() + " (" + s.getTipo() + ") -> " + c);
                    return c.isAceptado()
                            ? ProtocoloCentral.ack(s.getIdCaja(), s.getNumeroLocal(), c.getConsecutivo())
                            : ProtocoloCentral.rechazo(s.getIdCaja(), s.getNumeroLocal(), c.getMotivo());
                case ProtocoloCentral.PING:
                    return ProtocoloCentral.PONG + "|" + servicio.cantidadRegistrados();
                case ProtocoloCentral.STOCK:
                    String codigo = linea.substring(linea.indexOf('|') + 1).trim();
                    int existencias = servicio.consultarExistencias(codigo);
                    return existencias < 0
                            ? ProtocoloCentral.error("Producto no existe: " + codigo)
                            : ProtocoloCentral.STOCK + "|" + codigo + "|" + existencias;
                default:
                    return ProtocoloCentral.error("Comando desconocido: " + comando);
            }
        } catch (IllegalArgumentException ex) {
            ServidorCentral.log(yo, "peticion mal formada: " + ex.getMessage());
            return ProtocoloCentral.error(ex.getMessage());
        } catch (RuntimeException ex) {
            ServidorCentral.log(yo, "falla interna: " + ex.getMessage());
            return ProtocoloCentral.error("Falla interna del central: " + ex.getMessage());
        }
    }
}
