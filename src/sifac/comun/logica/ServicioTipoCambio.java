// IA: le pedi la estructura del metodo convertir y la ajuste
// porque usaba el tipo de cambio de compra y debe ser el de venta.
package sifac.comun.logica;

import sifac.comun.datos.RepositorioTipoCambio;
import sifac.comun.datos.ServicioExternoException;
import sifac.comun.entidades.TipoCambio;

/**
 * Reglas de conversión de moneda. Depende solo de la interfaz
 * RepositorioTipoCambio: no sabe si el dato vino del BCCR, del caché o de
 * memoria.
 */
public class ServicioTipoCambio {

    private final RepositorioTipoCambio repo;

    public ServicioTipoCambio(RepositorioTipoCambio repo) {
        this.repo = repo;
    }

    public double convertirAColonesParaPagar(double usd) {
        return redondear(usd * obtenerActual().getVenta());
    }

    public double convertirAColonesParaRecibir(double usd) {
        return redondear(usd * obtenerActual().getCompra());
    }

    public double convertirADolaresParaPagar(double crc) {
        return redondear(crc / obtenerActual().getVenta());
    }

    public TipoCambio delDia(String fecha) {
        TipoCambio tc = repo.obtenerPorFecha(fecha);
        if (tc == null) {
            throw new IllegalArgumentException("No hay tipo de cambio para " + fecha);
        }
        return tc;
    }

    public double diferencialPorCada100() {
        return redondear(obtenerActual().diferencial() * 100.0);
    }

    /**
     * Tipo de cambio vigente. Nunca devuelve null: si no hay dato posible lanza
     * ServicioExternoException para que quien llama decida (la caja sigue en colones).
     */
    public TipoCambio obtenerActual() {
        TipoCambio tc = repo.obtenerMasReciente();
        if (tc == null) {
            throw new ServicioExternoException("No hay tipo de cambio disponible");
        }
        return tc;
    }

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
