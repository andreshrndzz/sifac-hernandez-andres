package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;

/**
 * Cliente de sockets hacia el Servidor Central (requisitos 11 y Semana 13).
 *
 * Una conexión corta por documento: conectar (con tiempo máximo), enviar una
 * línea, esperar la respuesta (con tiempo máximo) y cerrar. Así un central
 * reiniciado no deja a la caja con una conexión muerta.
 *
 * Toda falla de red (rechazo de conexión, timeout, conexión cortada,
 * respuesta ilegible) se traduce a ServicioExternoException: para la caja
 * significa "sigue pendiente, reintentar luego".
 */
public class EnvioCentralSocket implements CanalEnvioDocumentos {

    private final String host;
    private final int puerto;
    private final String idCaja;
    private final int conexionMs;
    private final int lecturaMs;

    public EnvioCentralSocket(String host, int puerto, String idCaja) {
        this(host, puerto, idCaja, 2500, 5000);
    }

    public EnvioCentralSocket(String host, int puerto, String idCaja, int conexionMs, int lecturaMs) {
        this.host = host;
        this.puerto = puerto;
        this.idCaja = idCaja;
        this.conexionMs = conexionMs;
        this.lecturaMs = lecturaMs;
    }

    @Override
    public ConfirmacionEnvio enviar(Documento documento) {
        String peticion = ProtocoloCentral.codificarDocumento(idCaja, documento);
        String respuesta = conversar(peticion);
        return ProtocoloCentral.interpretarRespuesta(respuesta, idCaja, documento.getNumero());
    }

    /** Consulta las existencias que tiene el central de un producto. */
    public int consultarStockCentral(String codigo) {
        String respuesta = conversar(ProtocoloCentral.STOCK + "|" + codigo);
        String[] p = respuesta == null ? new String[0] : respuesta.split("\\|", -1);
        if (p.length == 3 && ProtocoloCentral.STOCK.equals(p[0])) {
            return Integer.parseInt(p[2]);
        }
        throw new ServicioExternoException("Respuesta inesperada del central: " + respuesta);
    }

    /** Comprueba si el central responde. */
    public boolean estaDisponible() {
        try {
            String r = conversar(ProtocoloCentral.PING);
            return r != null && r.startsWith(ProtocoloCentral.PONG);
        } catch (ServicioExternoException ex) {
            return false;
        }
    }

    private String conversar(String peticion) {
        // try-with-resources: socket, escritor y lector se cierran siempre,
        // incluso si connect, write o readLine lanzan excepción.
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), conexionMs);
            socket.setSoTimeout(lecturaMs);
            try (BufferedWriter salida = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                    BufferedReader entrada = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                salida.write(peticion);
                salida.newLine();
                salida.flush();
                String respuesta = entrada.readLine();
                salida.write(ProtocoloCentral.SALIR); // despedida cortés; el central cierra su lado
                salida.newLine();
                salida.flush();
                return respuesta;
            }
        } catch (SocketTimeoutException ex) {
            throw new ServicioExternoException("El central no respondio a tiempo (" + host + ":" + puerto + ")", ex);
        } catch (IOException ex) {
            throw new ServicioExternoException("Central no disponible en " + host + ":" + puerto
                    + " (" + ex.getMessage() + ")", ex);
        }
    }

    @Override
    public String describirDestino() {
        return "Central " + host + ":" + puerto + " como " + idCaja;
    }
}
