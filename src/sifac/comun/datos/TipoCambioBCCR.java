// IA: le pedi el cliente REST para la nueva API SDDE del BCCR con Bearer Token
// y ajuste la extraccion de valorDatoPorPeriodo para devolver null cuando el JSON trae null.
package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import sifac.comun.entidades.TipoCambio;

/**
 * Repositorio de tipo de cambio contra el servicio web SDDE del Banco Central
 * de Costa Rica (Semanas 10 y 13).
 *
 * Arma la URL a mano (ruta + parámetros codificados con URLEncoder), la abre
 * con HttpURLConnection enviando el encabezado Authorization: Bearer y lee el
 * cuerpo JSON línea por línea. Indicadores: 317 = compra, 318 = venta.
 *
 * Esta clase NO decide qué hacer cuando el BCCR no responde: lanza
 * ServicioExternoException. La política de degradación (último dato conocido
 * y aviso al usuario) vive en el decorador TipoCambioConRespaldo.
 */
public class TipoCambioBCCR implements RepositorioTipoCambio {

    private static final String BASE_URL
            = "https://apim.bccr.fi.cr/SDDE/api/Bccr.GE.SDDE.Publico.Indicadores.API";
    private static final String IND_COMPRA = "317";
    private static final String IND_VENTA = "318";
    private static final DateTimeFormatter FORMATO_SDDE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final int DIAS_HACIA_ATRAS = 7; // cubre fines de semana y feriados

    private final String token;
    private final int timeoutMs;

    public TipoCambioBCCR(String token) {
        this(token, 5000);
    }

    public TipoCambioBCCR(String token, int timeoutMs) {
        String limpio = token != null ? token.trim() : "";
        if (limpio.toLowerCase().startsWith("bearer ")) {
            limpio = limpio.substring(7).trim();
        }
        this.token = limpio;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public TipoCambio obtenerPorFecha(String fechaIso) {
        String fechaSdde = LocalDate.parse(fechaIso).format(FORMATO_SDDE);
        DatoSerie compra = consultarSerie(IND_COMPRA, fechaSdde, fechaSdde);
        DatoSerie venta = consultarSerie(IND_VENTA, fechaSdde, fechaSdde);
        if (compra == null || venta == null) {
            return null; // el BCCR respondió, pero no publica dato para esa fecha
        }
        return new TipoCambio(fechaIso, compra.valor, venta.valor);
    }

    @Override
    public TipoCambio obtenerMasReciente() {
        LocalDate hoy = LocalDate.now();
        String inicio = hoy.minusDays(DIAS_HACIA_ATRAS).format(FORMATO_SDDE);
        String fin = hoy.format(FORMATO_SDDE);
        DatoSerie compra = consultarSerie(IND_COMPRA, inicio, fin);
        DatoSerie venta = consultarSerie(IND_VENTA, inicio, fin);
        if (compra == null || venta == null) {
            throw new ServicioExternoException("El BCCR no devolvio datos de tipo de cambio en los ultimos "
                    + DIAS_HACIA_ATRAS + " dias");
        }
        return new TipoCambio(venta.fechaIso, compra.valor, venta.valor);
    }

    /**
     * GET /indicadoresEconomicos/{codigo}/series?fechaInicio=..&fechaFin=..&idioma=ES
     */
    private DatoSerie consultarSerie(String codigoIndicador, String fechaInicio, String fechaFin) {
        if (token.isEmpty()) {
            throw new ServicioExternoException("No hay token del BCCR configurado (variable BCCR_TOKEN)");
        }
        String consulta = "fechaInicio=" + URLEncoder.encode(fechaInicio, StandardCharsets.UTF_8)
                + "&fechaFin=" + URLEncoder.encode(fechaFin, StandardCharsets.UTF_8)
                + "&idioma=ES";
        String direccion = BASE_URL + "/indicadoresEconomicos/" + codigoIndicador + "/series?" + consulta;

        HttpURLConnection con = null;
        try {
            URL url = URI.create(direccion).toURL();
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("GET");
            con.setRequestProperty("Authorization", "Bearer " + token);
            con.setRequestProperty("Accept", "application/json");
            con.setConnectTimeout(timeoutMs);
            con.setReadTimeout(timeoutMs);

            int estado = con.getResponseCode();
            if (estado != HttpURLConnection.HTTP_OK) {
                descartar(con.getErrorStream()); // libera la conexión para reutilizarla
                throw new ServicioExternoException("El BCCR respondio HTTP " + estado
                        + " al consultar el indicador " + codigoIndicador);
            }
            return extraerUltimoDato(leerCuerpo(con.getInputStream()));
        } catch (IOException ex) {
            throw new ServicioExternoException("BCCR no disponible: " + ex.getClass().getSimpleName()
                    + " - " + ex.getMessage(), ex);
        } finally {
            if (con != null) {
                con.disconnect();
            }
        }
    }

    private static String leerCuerpo(InputStream flujo) throws IOException {
        StringBuilder cuerpo = new StringBuilder();
        try (BufferedReader lector = new BufferedReader(new InputStreamReader(flujo, StandardCharsets.UTF_8))) {
            String linea;
            while ((linea = lector.readLine()) != null) {
                cuerpo.append(linea);
            }
        }
        return cuerpo.toString();
    }

    private static void descartar(InputStream flujo) {
        if (flujo == null) {
            return;
        }
        try (InputStream f = flujo) {
            f.readAllBytes();
        } catch (IOException ignorada) {
            // solo se intenta liberar el flujo de error
        }
    }

    /**
     * Recorre el arreglo "series" del JSON del SDDE y devuelve el último
     * registro cuyo "valorDatoPorPeriodo" sea numérico (ignora los null).
     * Es estático y de paquete para poder probarlo sin red.
     */
    static DatoSerie extraerUltimoDato(String json) {
        Pattern patron = Pattern.compile(
                "\"fecha\"\\s*:\\s*\"([0-9]{4}-[0-9]{2}-[0-9]{2})[^\"]*\"\\s*,\\s*"
                + "\"valorDatoPorPeriodo\"\\s*:\\s*([0-9]+(?:[.,][0-9]+)?)");
        Matcher m = patron.matcher(json);
        DatoSerie ultimo = null;
        while (m.find()) {
            double valor = Double.parseDouble(m.group(2).replace(",", "."));
            if (valor > 0) {
                ultimo = new DatoSerie(m.group(1), valor);
            }
        }
        return ultimo;
    }

    static final class DatoSerie {

        final String fechaIso;
        final double valor;

        DatoSerie(String fechaIso, double valor) {
            this.fechaIso = fechaIso;
            this.valor = valor;
        }
    }
}
