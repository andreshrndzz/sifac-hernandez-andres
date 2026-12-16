package sifac.comun.entidades;

/**
 * Proforma: cotización con impuesto del 13%, sin descuento ni recargo.
 * Incluye un atributo adicional de días de vigencia.
 * Total = subtotal + 13% impuesto.
 */
public class Proforma extends Documento {

    private static final double IMPUESTO = 0.13;

    private int diasVigencia;

    public Proforma(String numero, Cliente cliente, int diasVigencia) {
        super(numero, cliente);
        this.diasVigencia = diasVigencia;
    }

    @Override
    public double calcularTotal() {
        return getSubtotal() * (1 + IMPUESTO);
    }

    public int getDiasVigencia() {
        return diasVigencia;
    }

    public void setDiasVigencia(int diasVigencia) {
        this.diasVigencia = diasVigencia;
    }

    /**
     * Una cotizacion no compromete mercaderia (material de Semana 1):
     * no toca las existencias. Solo valida que la cantidad sea positiva.
     */
    @Override
    public void aplicarAlInventario(Producto producto, int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException("Cantidad invalida");
        }
    }

    @Override
    public void revertirDelInventario(Producto producto, int cantidad) {
        // Nada que revertir: la proforma nunca desconto existencias.
    }
}
