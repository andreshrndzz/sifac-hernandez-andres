package sifac.caja.ui;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Parámetros de arranque de una caja. Se leen de los argumentos de la línea de
 * comandos; el token del BCCR se lee de la variable de entorno BCCR_TOKEN o del
 * archivo config/bccr.properties (excluido del repositorio por .gitignore).
 *
 * Uso: ConsolaCaja [idCaja] [hostPadron:puerto] [hostCentral:puerto]
 *      ConsolaCaja --local            (sin red, modo Entrega 1)
 */
public final class ConfiguracionCaja {

    final boolean modoLocal;
    final String idCaja;
    final String hostPadron;
    final int puertoPadron;
    final String hostCentral;
    final int puertoCentral;
    final String tokenBccr;
    final Path cacheClientes;
    final Path cacheTipoCambio;

    private ConfiguracionCaja(boolean modoLocal, String idCaja, String hostPadron, int puertoPadron,
            String hostCentral, int puertoCentral, String tokenBccr) {
        this.modoLocal = modoLocal;
        this.idCaja = idCaja;
        this.hostPadron = hostPadron;
        this.puertoPadron = puertoPadron;
        this.hostCentral = hostCentral;
        this.puertoCentral = puertoCentral;
        this.tokenBccr = tokenBccr;
        this.cacheClientes = Path.of("datos", "clientes_cache.txt"); // compartido por las cajas de esta maquina
        this.cacheTipoCambio = Path.of("datos", "tipo_cambio_cache.txt");
    }

    static ConfiguracionCaja desde(String[] args) {
        boolean local = args.length >= 1 && args[0].equalsIgnoreCase("--local");
        String id = !local && args.length >= 1 ? args[0].trim().toUpperCase() : "CAJA-01";
        String[] padron = separar(args.length >= 2 ? args[1] : "localhost:5051", 5051);
        String[] central = separar(args.length >= 3 ? args[2] : "localhost:5052", 5052);
        return new ConfiguracionCaja(local, id, padron[0], Integer.parseInt(padron[1]),
                central[0], Integer.parseInt(central[1]), leerToken());
    }

    private static String[] separar(String hostPuerto, int puertoPorDefecto) {
        int i = hostPuerto.lastIndexOf(':');
        if (i < 0) {
            return new String[]{hostPuerto, String.valueOf(puertoPorDefecto)};
        }
        return new String[]{hostPuerto.substring(0, i), hostPuerto.substring(i + 1)};
    }

    private static String leerToken() {
        String deEntorno = System.getenv("BCCR_TOKEN");
        if (deEntorno != null && !deEntorno.isBlank()) {
            return deEntorno.trim();
        }
        Path archivo = Path.of("config", "bccr.properties");
        if (Files.exists(archivo)) {
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(archivo, StandardCharsets.UTF_8)) {
                p.load(r);
                return p.getProperty("token", "").trim();
            } catch (IOException ex) {
                return "";
            }
        }
        return "";
    }
}
