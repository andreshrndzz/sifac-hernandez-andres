package sifac.central.entidades;

import java.util.Locale;

/**
 * Documento ya registrado en el Servidor Central, con su consecutivo global.
 * Inmutable: una vez asignado el consecutivo no cambia.
 */
public final class RegistroDocumento {

    private final String consecutivo;
    private final String idCaja;
    private final String numeroLocal;
    private final String tipo;
    private final String cedula;
    private final String moneda;
    private final double total;
    private final String recibido;

    public RegistroDocumento(String consecutivo, String idCaja, String numeroLocal, String tipo,
            String cedula, String moneda, double total, String recibido) {
        this.consecutivo = consecutivo;
        this.idCaja = idCaja;
        this.numeroLocal = numeroLocal;
        this.tipo = tipo;
        this.cedula = cedula;
        this.moneda = moneda;
        this.total = total;
        this.recibido = recibido;
    }

    public String getClave() {
        return idCaja + "/" + numeroLocal;
    }

    public String getConsecutivo() {
        return consecutivo;
    }

    public String getIdCaja() {
        return idCaja;
    }

    public String getNumeroLocal() {
        return numeroLocal;
    }

    public String getTipo() {
        return tipo;
    }

    public String getCedula() {
        return cedula;
    }

    public String getMoneda() {
        return moneda;
    }

    public double getTotal() {
        return total;
    }

    public String getRecibido() {
        return recibido;
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s  %-8s %-9s %-15s %-10s %12.2f %s",
                consecutivo, idCaja, numeroLocal, tipo, cedula, total, moneda);
    }
}
