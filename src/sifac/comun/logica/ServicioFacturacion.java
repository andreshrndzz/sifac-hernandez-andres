package sifac.comun.logica;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import sifac.comun.datos.CanalEnvioDocumentos;
import sifac.comun.datos.EnvioLocalSimulado;
import sifac.comun.datos.RepositorioClientes;
import sifac.comun.datos.RepositorioProductos;
import sifac.comun.datos.ServicioExternoException;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaContado;
import sifac.comun.entidades.FacturaCredito;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.NotaCredito;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.Proforma;
import sifac.comun.entidades.TipoCambio;
import sifac.comun.estructuras.ColaEnvio;
import sifac.comun.estructuras.PilaOperaciones;

/**
 * Capa logica del sistema SIFAC. Coordina las operaciones de facturacion usando
 * los repositorios inyectados y las estructuras propias. RESTRICCION ESTRICTA:
 * esta clase NO contiene salida a consola (System.out).
 *
 * Entrega 2: recibe por constructor el canal de envío al central y el
 * servicio de tipo de cambio. No sabe si detrás hay sockets, el BCCR, un
 * caché o una simulación: solo conoce las interfaces.
 */
public class ServicioFacturacion {

    private final RepositorioClientes repoClientes;
    private final RepositorioProductos repoProductos;
    private int consecutivoContado;
    private int consecutivoCredito;
    private int consecutivoNota;
    private int consecutivoProforma;

    // Estructuras propias (Semana 5)
    private final PilaOperaciones pilaDeshacer;
    private final ColaEnvio colaEnvio;
    private Documento ultimoDocumentoModificado;
    private final List<Documento> documentosDelDia;

    // Hilo consumidor en segundo plano (Semanas 8, 9 y 10)
    private Thread hiloEnvio;
    private volatile boolean procesandoEnvio;
    private int documentosEnviados;

    // Entrega 2: envío al central y tipo de cambio
    public static final String ESTADO_ENVIADO = "ENVIADO";
    public static final String ESTADO_SIN_CONEXION = "SIN_CONEXION_CENTRAL";
    public static final String ESTADO_RECHAZADO = "RECHAZADO_CENTRAL";
    private static final long PAUSA_MINIMA_MS = 1000;
    private static final long PAUSA_MAXIMA_MS = 8000;

    private final CanalEnvioDocumentos canalEnvio;
    private final ServicioTipoCambio servicioTipoCambio;
    private int documentosRechazados;
    private int intentosFallidos;
    private String ultimoProblemaEnvio; // null = el último intento funcionó

    /**
     * Constructor de la Entrega 1: sin red. Envía con EnvioLocalSimulado y no
     * tiene tipo de cambio (facturar en dólares lanza ServicioExternoException).
     */
    public ServicioFacturacion(RepositorioClientes repoClientes, RepositorioProductos repoProductos) {
        this(repoClientes, repoProductos, new EnvioLocalSimulado(), null);
    }

    public ServicioFacturacion(RepositorioClientes repoClientes, RepositorioProductos repoProductos,
            CanalEnvioDocumentos canalEnvio, ServicioTipoCambio servicioTipoCambio) {
        this.repoClientes = repoClientes;
        this.repoProductos = repoProductos;
        this.canalEnvio = canalEnvio;
        this.servicioTipoCambio = servicioTipoCambio;
        this.consecutivoContado = 0;
        this.consecutivoCredito = 0;
        this.consecutivoNota = 0;
        this.consecutivoProforma = 0;
        this.pilaDeshacer = new PilaOperaciones();
        this.colaEnvio = new ColaEnvio();
        this.documentosDelDia = new ArrayList<>();
        this.procesandoEnvio = false;
        this.documentosEnviados = 0;
    }

    public Documento abrirFactura(String cedula, String forma) {
        Cliente cliente = validarCliente(cedula);
        if ("CREDITO".equalsIgnoreCase(forma)) {
            consecutivoCredito++;
            String numero = String.format("FCR-%03d", consecutivoCredito);
            return new FacturaCredito(numero, cliente);
        } else {
            consecutivoContado++;
            String numero = String.format("FC-%03d", consecutivoContado);
            return new FacturaContado(numero, cliente);
        }
    }

    public Documento abrirNotaCredito(String cedula) {
        Cliente cliente = validarCliente(cedula);
        consecutivoNota++;
        String numero = String.format("NC-%03d", consecutivoNota);
        return new NotaCredito(numero, cliente);
    }

    public Documento abrirProforma(String cedula, int diasVigencia) {
        if (diasVigencia <= 0) {
            throw new IllegalArgumentException("Los dias de vigencia deben ser mayores que cero");
        }
        Cliente cliente = validarCliente(cedula);
        consecutivoProforma++;
        String numero = String.format("PRO-%03d", consecutivoProforma);
        return new Proforma(numero, cliente, diasVigencia);
    }

    private Cliente validarCliente(String cedula) {
        Cliente cliente = repoClientes.buscarPorCedula(cedula);
        if (cliente == null) {
            throw new IllegalArgumentException("Cliente no registrado");
        }
        return cliente;
    }

    /**
     * Agrega una línea validando cantidad > 0, que el documento siga abierto y
     * que el producto exista; luego aplica el efecto del documento sobre el
     * inventario y apila la línea en PilaOperaciones (Semanas 2, 5 y 9).
     *
     * Corrección de la Entrega 1: el efecto sobre las existencias lo decide el
     * propio documento (polimorfismo). Una factura descuenta y rechaza si no
     * alcanza, una nota de crédito repone y una proforma no toca el stock.
     */
    public void agregarLinea(Documento d, String codigo, int cantidad) {
        if (d == null) {
            throw new IllegalArgumentException("No hay documento abierto");
        }
        if (d.estaCerrado()) {
            throw new IllegalStateException("El documento " + d.getNumero() + " ya esta cerrado y no admite lineas");
        }
        if (cantidad <= 0) {
            throw new IllegalArgumentException("Cantidad invalida");
        }
        Producto producto = repoProductos.buscarPorCodigo(codigo);
        if (producto == null) {
            throw new IllegalArgumentException("Producto no encontrado");
        }
        // Efecto polimórfico y sincronizado sobre el inventario (rechaza si no alcanza)
        d.aplicarAlInventario(producto, cantidad);

        d.agregarLinea(producto, cantidad);
        LineaDetalle recienAgregada = d.getUltimaLinea();
        pilaDeshacer.apilar(recienAgregada);
        ultimoDocumentoModificado = d;
    }

    /**
     * Deshace la última línea agregada al documento indicado usando
     * PilaOperaciones y revierte su efecto en el inventario.
     * Un documento cerrado no se puede deshacer: devuelve false sin tocar nada.
     */
    public boolean deshacerUltimaLinea(Documento d) {
        if (d == null || d.estaCerrado() || pilaDeshacer.estaVacia()) {
            return false;
        }
        // La cima de la pila debe ser la última línea de ESTE documento
        if (pilaDeshacer.verCima() != d.getUltimaLinea()) {
            return false;
        }
        LineaDetalle desapilada = pilaDeshacer.desapilar();
        boolean eliminada = d.eliminarUltimaLinea();
        if (eliminada) {
            d.revertirDelInventario(desapilada.getProducto(), desapilada.getCantidad());
        }
        return eliminada;
    }

    /**
     * Sobrecarga sin parámetros para mantener compatibilidad con llamadas
     * previas.
     */
    public boolean deshacerUltimaLinea() {
        return deshacerUltimaLinea(ultimoDocumentoModificado);
    }

    /**
     * Cierra el documento, registra los estados CERRADO y PENDIENTE_ENVIO en su
     * historial de nodos, lo agrega a los documentos del día y lo encola en
     * ColaEnvio (Semanas 3, 5 y 10). Rechaza cerrar dos veces el mismo documento.
     */
    public void cerrarDocumento(Documento d) {
        if (d == null) {
            throw new IllegalArgumentException("No hay documento abierto para cerrar");
        }
        d.cerrar(); // lanza IllegalStateException si ya estaba cerrado o vacío
        d.cambiarEstado("PENDIENTE_ENVIO");
        pilaDeshacer.limpiar();
        synchronized (documentosDelDia) {
            documentosDelDia.add(d);
        }
        colaEnvio.encolar(d);
    }

    /**
     * Copia de los documentos cerrados en el día, en orden de emisión.
     */
    public List<Documento> getDocumentosDelDia() {
        synchronized (documentosDelDia) {
            return new ArrayList<>(documentosDelDia);
        }
    }

    /**
     * Requisito 14: pasa el documento abierto a dólares con el tipo de cambio
     * de venta vigente. Si el BCCR no responde, el decorador de la capa de
     * datos entrega el último conocido (y avisa); si no hay ninguno, lanza
     * ServicioExternoException y el documento sigue en colones.
     */
    public TipoCambio facturarEnDolares(Documento d) {
        if (d == null) {
            throw new IllegalArgumentException("No hay documento abierto");
        }
        if (servicioTipoCambio == null) {
            throw new ServicioExternoException("Esta caja no tiene configurado el servicio de tipo de cambio");
        }
        TipoCambio tc = servicioTipoCambio.obtenerActual();
        d.facturarEnDolares(tc.getVenta());
        return tc;
    }

    /** Tipo de cambio vigente (BCCR o último conocido). */
    public TipoCambio consultarTipoCambio() {
        if (servicioTipoCambio == null) {
            throw new ServicioExternoException("Esta caja no tiene configurado el servicio de tipo de cambio");
        }
        return servicioTipoCambio.obtenerActual();
    }

    /**
     * Procesa manualmente el siguiente documento pendiente (un solo intento).
     * Devuelve el documento procesado, o null si la cola estaba vacía o si no
     * hubo comunicación (en ese caso el documento vuelve al frente de la cola).
     */
    public Documento procesarSiguienteEnvio() {
        Documento d = colaEnvio.desencolar();
        if (d == null) {
            return null;
        }
        return intentarEnvio(d) ? d : null;
    }

    /**
     * Un intento de envío. true si el central contestó (aceptado o rechazado);
     * false si no hubo comunicación y el documento quedó otra vez pendiente.
     * Se ejecuta en el hilo consumidor: la red queda FUERA del monitor de la
     * cola, así la caja puede seguir encolando mientras se espera al central.
     */
    private boolean intentarEnvio(Documento d) {
        ConfirmacionEnvio confirmacion;
        try {
            confirmacion = canalEnvio.enviar(d);
        } catch (ServicioExternoException ex) {
            synchronized (this) {
                intentosFallidos++;
                ultimoProblemaEnvio = ex.getMessage();
            }
            if (!ESTADO_SIN_CONEXION.equals(d.getEstadoActual())) {
                d.cambiarEstado(ESTADO_SIN_CONEXION); // se anota una vez, no en cada reintento
            }
            colaEnvio.devolverAlFrente(d);
            return false;
        }
        if (confirmacion.isAceptado()) {
            d.registrarConsecutivoCentral(confirmacion.getConsecutivo());
            d.cambiarEstado(ESTADO_ENVIADO);
            synchronized (this) {
                documentosEnviados++;
                ultimoProblemaEnvio = null;
            }
        } else {
            // El central es la fuente de verdad: si rechaza (p. ej. otra caja
            // vendió las últimas unidades), se revierte el efecto local.
            revertirInventarioLocal(d);
            d.cambiarEstado(ESTADO_RECHAZADO + ": " + confirmacion.getMotivo());
            synchronized (this) {
                documentosRechazados++;
                ultimoProblemaEnvio = null;
            }
        }
        return true;
    }

    private void revertirInventarioLocal(Documento d) {
        for (LineaDetalle l : d.getLineas()) {
            try {
                d.revertirDelInventario(l.getProducto(), l.getCantidad());
            } catch (IllegalArgumentException ex) {
                // p. ej. una nota de crédito cuyo stock repuesto ya se vendió: no se fuerza negativo
            }
        }
    }

    /**
     * Inicia el hilo consumidor en segundo plano que vacía ColaEnvio mientras
     * la caja sigue operando (Semanas 8, 9 y 10). Productor: cerrarDocumento.
     * Si el central no responde, el documento vuelve al frente y el hilo espera
     * con pausa creciente (1 s, 2 s, 4 s, 8 s) antes de reintentar.
     */
    public synchronized void iniciarProcesadorEnvioSegundoPlano() {
        if (procesandoEnvio) {
            return;
        }
        procesandoEnvio = true;
        hiloEnvio = new Thread(() -> {
            long pausa = PAUSA_MINIMA_MS;
            try {
                while (true) {
                    Documento doc = colaEnvio.esperarYDesencolar();
                    if (doc == null) {
                        break; // Cola cerrada y sin elementos pendientes
                    }
                    if (intentarEnvio(doc)) {
                        pausa = PAUSA_MINIMA_MS;
                    } else {
                        if (colaEnvio.isCerrada()) {
                            break; // la caja se está cerrando y el central no responde: quedan pendientes
                        }
                        colaEnvio.esperarAntesDeReintentar(pausa);
                        pausa = Math.min(pausa * 2, PAUSA_MAXIMA_MS);
                    }
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                procesandoEnvio = false;
            }
        }, "consumidor-cola-envio");
        hiloEnvio.start();
    }

    /**
     * Cierre controlado: cierra la cola, despierta al consumidor y espera a
     * que envíe lo pendiente (o a que se rinda si el central no responde).
     */
    public void detenerProcesadorEnvio() {
        colaEnvio.cerrar();
        Thread trabajador;
        synchronized (this) {
            trabajador = hiloEnvio;
        }
        if (trabajador != null) {
            try {
                trabajador.join(15000);
                if (trabajador.isAlive()) {
                    trabajador.interrupt();
                    trabajador.join(2000);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Cierre de caja polimórfico (Semana 1 y 2): suma calcularTotal() sin
     * condicionales.
     */
    public double cerrarCaja(List<Documento> delDia) {
        double total = 0;
        for (Documento d : delDia) {
            total += d.calcularTotal();
        }
        return total;
    }

    /**
     * Cierre de caja del día (Entrega 2): suma polimórfica de los documentos
     * cerrados, sin contar los que el central rechazó.
     */
    public double cerrarCajaDelDia() {
        List<Documento> validos = new ArrayList<>();
        for (Documento d : getDocumentosDelDia()) {
            if (!d.getEstadoActual().startsWith(ESTADO_RECHAZADO)) {
                validos.add(d);
            }
        }
        return cerrarCaja(validos);
    }

    /**
     * Devuelve una nueva lista con los documentos del día ordenados de menor a
     * mayor monto total usando Collections.sort y Comparator (Semana 6).
     */
    public List<Documento> listarOrdenadosPorMonto(List<Documento> delDia) {
        List<Documento> copia = new ArrayList<>(delDia);
        Collections.sort(copia, Comparator.comparingDouble(Documento::calcularTotal));
        return copia;
    }

    /**
     * Busca un documento por su número usando orden natural (Comparable) y
     * Collections.binarySearch (Semana 6).
     */
    public Documento buscarDocumentoPorNumero(List<Documento> delDia, String numero) {
        if (delDia == null || delDia.isEmpty() || numero == null) {
            return null;
        }
        List<Documento> ordenada = new ArrayList<>(delDia);
        Collections.sort(ordenada); // Precondición obligatoria de binarySearch
        Documento clave = new FacturaContado(numero.trim().toUpperCase(), new Cliente("0", "CLAVE"));
        int indice = Collections.binarySearch(ordenada, clave);
        if (indice >= 0) {
            return ordenada.get(indice);
        }
        return null;
    }

    public Producto consultarProducto(String codigo) {
        return repoProductos.buscarPorCodigo(codigo);
    }

    public List<Producto> listarProductos() {
        return repoProductos.listar();
    }

    public ColaEnvio getColaEnvio() {
        return colaEnvio;
    }

    public PilaOperaciones getPilaDeshacer() {
        return pilaDeshacer;
    }

    public synchronized int getDocumentosEnviados() {
        return documentosEnviados;
    }

    public synchronized int getDocumentosRechazados() {
        return documentosRechazados;
    }

    public synchronized int getIntentosFallidos() {
        return intentosFallidos;
    }

    /** Descripción del último problema de comunicación, o null si el último envío funcionó. */
    public synchronized String getUltimoProblemaEnvio() {
        return ultimoProblemaEnvio;
    }

    public String describirDestinoEnvio() {
        return canalEnvio.describirDestino();
    }
}
