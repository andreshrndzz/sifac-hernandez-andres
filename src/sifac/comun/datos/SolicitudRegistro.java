package sifac.comun.datos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Datos de un documento tal como viajan por la red hacia el Servidor Central.
 * No es la entidad Documento: el central la reconstruye con SUS productos, para
 * que el inventario que se descuenta sea el del central y no el de la caja.
 */
public final class SolicitudRegistro {

    /** Una línea del documento: solo código y cantidad; el precio lo pone el central. */
    public static final class Linea {

        private final String codigo;
        private final int cantidad;

        public Linea(String codigo, int cantidad) {
            this.codigo = codigo;
            this.cantidad = cantidad;
        }

        public String getCodigo() {
            return codigo;
        }

        public int getCantidad() {
            return cantidad;
        }
    }

    private final String idCaja;
    private final String numeroLocal;
    private final String tipo;
    private final String cedula;
    private final String nombre;
    private final String moneda;
    private final double tipoCambio;
    private final double totalDeclarado;
    private final List<Linea> lineas;

    public SolicitudRegistro(String idCaja, String numeroLocal, String tipo, String cedula, String nombre,
            String moneda, double tipoCambio, double totalDeclarado, List<Linea> lineas) {
        this.idCaja = idCaja;
        this.numeroLocal = numeroLocal;
        this.tipo = tipo;
        this.cedula = cedula;
        this.nombre = nombre;
        this.moneda = moneda;
        this.tipoCambio = tipoCambio;
        this.totalDeclarado = totalDeclarado;
        this.lineas = Collections.unmodifiableList(new ArrayList<>(lineas));
    }

    /** Clave de idempotencia: el mismo documento de la misma caja. */
    public String getClave() {
        return idCaja + "/" + numeroLocal;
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

    public String getNombre() {
        return nombre;
    }

    public String getMoneda() {
        return moneda;
    }

    public double getTipoCambio() {
        return tipoCambio;
    }

    public double getTotalDeclarado() {
        return totalDeclarado;
    }

    public List<Linea> getLineas() {
        return lineas;
    }
}
