package sifac.comun.entidades;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import sifac.comun.estructuras.HistorialEstados;

/*
 * Relación Documento - LineaDetalle: COMPOSICIÓN.
 * Justificación: Una línea de detalle no significa nada sin su documento.
 * El documento crea las líneas y, si este se elimina, sus partes mueren con él.
 */
/**
 * Clase abstracta que representa un documento comercial de la ferretería.
 * Define la estructura común y delega en las subclases dos decisiones que
 * dependen del tipo: el cálculo del total y el efecto sobre el inventario.
 *
 * Invariante (corrección de la Entrega 1): un documento cerrado ya no se puede
 * modificar ni volver a cerrar. Las líneas solo cambian mientras está ABIERTO.
 */
public abstract class Documento implements Comparable<Documento> {

    public static final String ESTADO_ABIERTO = "ABIERTO";
    public static final String ESTADO_CERRADO = "CERRADO";

    protected String numero;
    protected LocalDate fecha;
    protected Cliente cliente;
    private final List<LineaDetalle> lineas;
    private final HistorialEstados historial;

    /*
     * volatile: el hilo consumidor de la cola lee este indicador mientras el
     * hilo del menú lo escribe; volatile garantiza que vea el valor más reciente.
     */
    private volatile boolean cerrado;

    // Moneda del documento (requisito 14). Los montos internos siempre están en
    // colones; si se factura en dólares se guarda el tipo de cambio usado.
    public static final String MONEDA_COLONES = "CRC";
    public static final String MONEDA_DOLARES = "USD";
    private String moneda;
    private double tipoCambio;

    // Consecutivo global que asigna el Servidor Central (requisito 13).
    // Lo escribe el hilo consumidor y lo lee el menú: volatile.
    private volatile String consecutivoCentral;

    /**
     * Constructor que recibe el número y el cliente. La fecha se fija
     * automáticamente con la fecha del día y el historial inicia en ABIERTO.
     *
     * @param numero número del documento
     * @param cliente cliente asociado al documento
     */
    public Documento(String numero, Cliente cliente) {
        this.numero = numero;
        this.cliente = cliente;
        this.fecha = LocalDate.now();
        this.lineas = new ArrayList<>();
        this.historial = new HistorialEstados();
        this.historial.registrarEstado(ESTADO_ABIERTO);
        this.cerrado = false;
        this.moneda = MONEDA_COLONES;
        this.tipoCambio = 1.0;
        this.consecutivoCentral = null;
    }

    public String getNumero() {
        return numero;
    }

    public Cliente getCliente() {
        return cliente;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    /**
     * Cambia el estado del documento agregando un nuevo nodo a su historial (Semana 3).
     */
    public void cambiarEstado(String nuevoEstado) {
        this.historial.registrarEstado(nuevoEstado);
    }

    public String getEstadoActual() {
        return this.historial.getEstadoActual();
    }

    public String verHistorialEstados() {
        return this.historial.verHistorial();
    }

    public HistorialEstados getHistorial() {
        return this.historial;
    }

    public boolean estaCerrado() {
        return cerrado;
    }

    /**
     * Cierra el documento: a partir de aquí sus líneas quedan congeladas.
     * Rechaza volver a cerrar un documento cerrado y cerrar uno sin líneas.
     */
    public void cerrar() {
        validarAbierto();
        if (lineas.isEmpty()) {
            throw new IllegalStateException("El documento " + numero + " no tiene lineas: no se puede cerrar");
        }
        cerrado = true;
        cambiarEstado(ESTADO_CERRADO);
    }

    private void validarAbierto() {
        if (cerrado) {
            throw new IllegalStateException("El documento " + numero
                    + " ya esta cerrado (" + getEstadoActual() + ") y no admite cambios");
        }
    }

    /**
     * Marca el documento para facturarse en dólares con el tipo de cambio de
     * venta indicado. Solo se permite mientras el documento está abierto.
     *
     * @param tipoCambioVenta colones por dólar
     */
    public void facturarEnDolares(double tipoCambioVenta) {
        validarAbierto();
        if (tipoCambioVenta <= 0) {
            throw new IllegalArgumentException("El tipo de cambio debe ser mayor que cero");
        }
        this.moneda = MONEDA_DOLARES;
        this.tipoCambio = tipoCambioVenta;
    }

    public String getMoneda() {
        return moneda;
    }

    public double getTipoCambio() {
        return tipoCambio;
    }

    /**
     * Total expresado en la moneda del documento: en colones es el mismo
     * calcularTotal(); en dólares se divide entre el tipo de cambio y se
     * redondea a dos decimales.
     */
    public double getTotalEnMoneda() {
        return Math.round((calcularTotal() / tipoCambio) * 100.0) / 100.0;
    }

    public String getConsecutivoCentral() {
        return consecutivoCentral;
    }

    public void registrarConsecutivoCentral(String consecutivo) {
        this.consecutivoCentral = consecutivo;
    }

    /**
     * Agrega una línea de detalle al documento. La línea se crea internamente
     * (composición): el documento construye sus propias partes.
     *
     * @param p producto a agregar
     * @param cantidad cantidad del producto
     */
    public void agregarLinea(Producto p, int cantidad) {
        validarAbierto();
        lineas.add(new LineaDetalle(p, cantidad));
    }

    /**
     * Elimina la última línea de detalle agregada al documento. Retorna true si
     * se eliminó alguna, false si no había líneas.
     */
    public boolean eliminarUltimaLinea() {
        validarAbierto();
        if (lineas.isEmpty()) {
            return false;
        }
        lineas.remove(lineas.size() - 1);
        return true;
    }

    /**
     * Devuelve la última línea agregada sin eliminarla, o null si no hay líneas.
     */
    public LineaDetalle getUltimaLinea() {
        if (lineas.isEmpty()) {
            return null;
        }
        return lineas.get(lineas.size() - 1);
    }

    /**
     * Devuelve una vista no modificable de la lista de líneas de detalle.
     * Protege la composición: nadie desde fuera puede agregar ni eliminar
     * líneas directamente.
     *
     * @return lista no modificable de líneas de detalle
     */
    public List<LineaDetalle> getLineas() {
        return Collections.unmodifiableList(lineas);
    }

    /**
     * Calcula el subtotal sumando el importe de cada línea de detalle.
     *
     * @return el subtotal del documento
     */
    public double getSubtotal() {
        double subtotal = 0;
        for (LineaDetalle linea : lineas) {
            subtotal += linea.getImporte();
        }
        return subtotal;
    }

    /**
     * Devuelve una descripción del documento con número, fecha y nombre del
     * cliente.
     *
     * @return descripción del documento
     */
    public String describir() {
        return numero + " | " + fecha + " | " + cliente.getNombre();
    }

    /**
     * Método abstracto que cada tipo de documento implementa con su propia
     * fórmula.
     *
     * @return el total calculado según el tipo de documento
     */
    public abstract double calcularTotal();

    /**
     * Efecto de una línea de este documento sobre las existencias.
     * Corrección de la Entrega 1: antes todas las líneas descontaban stock.
     * Ahora cada subclase decide, sin condicionales por tipo:
     * facturas descuentan, la nota de crédito repone y la proforma no toca.
     *
     * @param producto producto de la línea
     * @param cantidad unidades de la línea
     */
    public abstract void aplicarAlInventario(Producto producto, int cantidad);

    /**
     * Operación inversa de aplicarAlInventario: se usa al deshacer una línea
     * o al compensar un documento rechazado.
     */
    public abstract void revertirDelInventario(Producto producto, int cantidad);

    /**
     * Define el orden natural del documento: por su número (código).
     */
    @Override
    public int compareTo(Documento otro) {
        return this.numero.compareTo(otro.numero);
    }

    /**
     * Permite visualizar el documento en las impresiones de consola.
     */
    @Override
    public String toString() {
        return String.format("%-10s %-15s %10.2f  [%s]",
                numero, getClass().getSimpleName(), calcularTotal(), getEstadoActual());
    }
}
