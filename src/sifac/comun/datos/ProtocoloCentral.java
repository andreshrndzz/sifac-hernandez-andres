package sifac.comun.datos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.LineaDetalle;

/**
 * Protocolo de texto entre el Cliente de Caja y el Servidor Central.
 * Una petición y una respuesta por línea, en UTF-8, terminadas en salto de línea.
 *
 * <pre>
 * Caja    -> Central : DOCUMENTO|idCaja|numero|tipo|cedula|nombre|moneda|tipoCambio|total|COD*cant;COD*cant
 * Central -> Caja    : ACK|idCaja|numero|consecutivo        (registrado, o reintento ya registrado)
 *                      RECHAZO|idCaja|numero|motivo         (regla de negocio: stock, total, producto)
 *                      ERROR|motivo                         (la línea no respeta el protocolo)
 * Caja    -> Central : PING                -> PONG|documentosRegistrados
 * Caja    -> Central : STOCK|codigo        -> STOCK|codigo|existencias   o  ERROR|motivo
 * Caja    -> Central : SALIR               (cierra la conexión)
 * </pre>
 *
 * Los montos viajan siempre en colones con punto decimal (Locale.US), para que
 * la configuración regional de cada máquina no cambie el formato.
 */
public final class ProtocoloCentral {

    public static final String DOCUMENTO = "DOCUMENTO";
    public static final String ACK = "ACK";
    public static final String RECHAZO = "RECHAZO";
    public static final String ERROR = "ERROR";
    public static final String PING = "PING";
    public static final String PONG = "PONG";
    public static final String STOCK = "STOCK";
    public static final String SALIR = "SALIR";

    private static final int CAMPOS_DOCUMENTO = 10;
    /** Límite de negocio por línea: evita cantidades absurdas o desbordes del inventario. */
    public static final int CANTIDAD_MAXIMA_POR_LINEA = 100_000;
    /** Límite de líneas de detalle por documento. */
    public static final int LINEAS_MAXIMAS = 200;

    private ProtocoloCentral() {
    }

    // ------------------------------- caja -------------------------------

    public static String codificarDocumento(String idCaja, Documento d) {
        StringBuilder lineas = new StringBuilder();
        for (LineaDetalle ld : d.getLineas()) {
            if (lineas.length() > 0) {
                lineas.append(';');
            }
            lineas.append(limpiar(ld.getProducto().getCodigo())).append('*').append(ld.getCantidad());
        }
        return String.join("|",
                DOCUMENTO,
                limpiar(idCaja),
                limpiar(d.getNumero()),
                d.getClass().getSimpleName(),
                limpiar(d.getCliente().getCedula()),
                limpiar(d.getCliente().getNombre()),
                d.getMoneda(),
                String.format(Locale.US, "%.4f", d.getTipoCambio()),
                String.format(Locale.US, "%.2f", d.calcularTotal()),
                lineas.toString());
    }

    /**
     * Traduce la respuesta del central. Distingue dos clases de problema:
     * un RECHAZO es una respuesta válida (el documento no se reintenta), mientras
     * que una respuesta ausente o ilegible es una falla de comunicación
     * (ServicioExternoException) y el documento se reintentará.
     */
    public static ConfirmacionEnvio interpretarRespuesta(String respuesta, String idCaja, String numero) {
        if (respuesta == null) {
            throw new ServicioExternoException("El central cerro la conexion sin responder");
        }
        String[] p = respuesta.trim().split("\\|", -1);
        if (p.length == 4 && ACK.equals(p[0]) && idCaja.equals(p[1]) && numero.equals(p[2]) && !p[3].isEmpty()) {
            return ConfirmacionEnvio.aceptado(p[3]);
        }
        if (p.length == 4 && RECHAZO.equals(p[0]) && idCaja.equals(p[1]) && numero.equals(p[2])) {
            return ConfirmacionEnvio.rechazado(p[3]);
        }
        throw new ServicioExternoException("Respuesta inesperada del central: " + respuesta);
    }

    // ------------------------------ central ------------------------------

    /**
     * Interpreta una línea DOCUMENTO. Lanza IllegalArgumentException si no
     * respeta el protocolo; el central contesta entonces ERROR|motivo.
     */
    public static SolicitudRegistro decodificarDocumento(String linea) {
        if (linea == null) {
            throw new IllegalArgumentException("Linea vacia");
        }
        String[] p = linea.trim().split("\\|", -1);
        if (p.length != CAMPOS_DOCUMENTO || !DOCUMENTO.equals(p[0])) {
            throw new IllegalArgumentException("Se esperaban " + CAMPOS_DOCUMENTO + " campos DOCUMENTO y llegaron "
                    + p.length);
        }
        for (int i = 1; i <= 7; i++) {
            if (p[i].trim().isEmpty()) {
                throw new IllegalArgumentException("El campo " + i + " viene vacio");
            }
        }
        double tipoCambio = numero(p[7], "tipo de cambio");
        double total = numero(p[8], "total");
        if (tipoCambio <= 0) {
            throw new IllegalArgumentException("Tipo de cambio invalido");
        }
        List<SolicitudRegistro.Linea> lineas = new ArrayList<>();
        if (p[9].trim().isEmpty()) {
            throw new IllegalArgumentException("El documento no trae lineas");
        }
        String[] partes = p[9].split(";");
        if (partes.length > LINEAS_MAXIMAS) {
            throw new IllegalArgumentException("El documento supera " + LINEAS_MAXIMAS + " lineas");
        }
        for (String parte : partes) {
            String[] cc = parte.split("\\*");
            if (cc.length != 2 || cc[0].trim().isEmpty()) {
                throw new IllegalArgumentException("Linea mal formada: " + parte);
            }
            int cantidad;
            try {
                cantidad = Integer.parseInt(cc[1].trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Cantidad no numerica: " + parte);
            }
            if (cantidad <= 0 || cantidad > CANTIDAD_MAXIMA_POR_LINEA) {
                throw new IllegalArgumentException("Cantidad invalida: " + parte);
            }
            lineas.add(new SolicitudRegistro.Linea(cc[0].trim(), cantidad));
        }
        return new SolicitudRegistro(p[1].trim(), p[2].trim(), p[3].trim(), p[4].trim(), p[5].trim(),
                p[6].trim(), tipoCambio, total, lineas);
    }

    public static String ack(String idCaja, String numero, String consecutivo) {
        return ACK + "|" + idCaja + "|" + numero + "|" + consecutivo;
    }

    public static String rechazo(String idCaja, String numero, String motivo) {
        return RECHAZO + "|" + idCaja + "|" + numero + "|" + limpiar(motivo);
    }

    public static String error(String motivo) {
        return ERROR + "|" + limpiar(motivo);
    }

    // ------------------------------ apoyo ------------------------------

    /** Quita los separadores del protocolo y los saltos de línea de un campo libre. */
    static String limpiar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replaceAll("[|;*\\r\\n]", " ").trim();
    }

    private static double numero(String texto, String campo) {
        try {
            return Double.parseDouble(texto.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("El " + campo + " no es numerico: " + texto);
        }
    }
}
