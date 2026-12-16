package sifac.central.logica;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import sifac.central.datos.RepositorioDocumentosCentral;
import sifac.central.entidades.RegistroDocumento;
import sifac.comun.datos.FabricaDocumentos;
import sifac.comun.datos.RepositorioProductos;
import sifac.comun.datos.SolicitudRegistro;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Producto;

/**
 * Reglas de negocio del Servidor Central (requisitos 12 y 13). Sin red ni
 * consola: recibe una SolicitudRegistro ya decodificada y devuelve una
 * ConfirmacionEnvio. Por eso se puede probar con JUnit sin sockets.
 *
 * ¿Qué protege synchronized en registrar()?  Tres cosas que deben cambiar
 * juntas, como una sola operación indivisible:
 *  1. el consecutivo global (leer el último y sumar uno);
 *  2. la tabla de documentos ya registrados (idempotencia de reintentos);
 *  3. el inventario de TODAS las líneas del documento (todo o nada).
 * Si dos cajas registran a la vez, sin el monitor podrían recibir el mismo
 * consecutivo, o vender entre las dos más unidades de las que hay.
 *
 * ¿Por qué no bloquea a las cajas entre sí?  Cada caja se atiende en su propio
 * hilo; la lectura y escritura del socket (lo lento) ocurre FUERA de este
 * método. Dentro solo hay operaciones en memoria y una línea al archivo, que
 * toman microsegundos.
 */
public class ServicioCentral {

    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final double TOLERANCIA_TOTAL = 0.05;

    private final RepositorioProductos inventario;
    private final RepositorioDocumentosCentral documentos;
    private int rechazados;
    private int reintentosReconocidos;

    public ServicioCentral(RepositorioProductos inventario, RepositorioDocumentosCentral documentos) {
        this.inventario = inventario;
        this.documentos = documentos;
    }

    public synchronized ConfirmacionEnvio registrar(SolicitudRegistro s) {
        // 1) Idempotencia: la caja reintenta si no recibió el ACK; no se duplica.
        RegistroDocumento previo = documentos.buscarPorClave(s.getClave());
        if (previo != null) {
            if (Math.abs(previo.getTotal() - s.getTotalDeclarado()) > TOLERANCIA_TOTAL) {
                rechazados++;
                return ConfirmacionEnvio.rechazado("El documento " + s.getClave()
                        + " ya fue registrado con otro total (" + previo.getConsecutivo() + ")");
            }
            reintentosReconocidos++;
            return ConfirmacionEnvio.aceptado(previo.getConsecutivo());
        }

        // 2) Reconstruir el documento con los productos del central
        Documento doc;
        try {
            doc = reconstruir(s);
        } catch (IllegalArgumentException ex) {
            rechazados++;
            return ConfirmacionEnvio.rechazado(ex.getMessage());
        }
        if (Math.abs(doc.calcularTotal() - s.getTotalDeclarado()) > TOLERANCIA_TOTAL) {
            rechazados++;
            return ConfirmacionEnvio.rechazado(String.format(java.util.Locale.US,
                    "El total enviado (%.2f) no coincide con el del central (%.2f)",
                    s.getTotalDeclarado(), doc.calcularTotal()));
        }

        // 3) Inventario todo o nada, con efecto polimórfico según el tipo
        List<LineaDetalle> aplicadas = new ArrayList<>();
        try {
            for (LineaDetalle linea : doc.getLineas()) {
                doc.aplicarAlInventario(linea.getProducto(), linea.getCantidad());
                aplicadas.add(linea);
            }
        } catch (IllegalArgumentException | ArithmeticException ex) {
            revertir(doc, aplicadas);
            rechazados++;
            return ConfirmacionEnvio.rechazado(ex.getMessage());
        }

        // 4) Consecutivo global y almacenamiento
        String consecutivo = String.format("CEN-%06d", documentos.ultimoConsecutivo() + 1);
        RegistroDocumento registro = new RegistroDocumento(consecutivo, s.getIdCaja(), s.getNumeroLocal(),
                s.getTipo(), s.getCedula(), s.getMoneda(), doc.calcularTotal(), LocalDateTime.now().format(FORMATO));
        try {
            documentos.guardar(registro);
        } catch (RuntimeException ex) {
            revertir(doc, aplicadas); // no se pudo guardar: el inventario vuelve como estaba
            throw ex;
        }
        return ConfirmacionEnvio.aceptado(consecutivo);
    }

    private Documento reconstruir(SolicitudRegistro s) {
        Documento doc = FabricaDocumentos.crear(s.getTipo(), s.getNumeroLocal(),
                new Cliente(s.getCedula(), s.getNombre()));
        for (SolicitudRegistro.Linea l : s.getLineas()) {
            Producto p = inventario.buscarPorCodigo(l.getCodigo());
            if (p == null) {
                throw new IllegalArgumentException("Producto no existe en el central: " + l.getCodigo());
            }
            doc.agregarLinea(p, l.getCantidad());
        }
        return doc;
    }

    private static void revertir(Documento doc, List<LineaDetalle> aplicadas) {
        for (LineaDetalle linea : aplicadas) {
            doc.revertirDelInventario(linea.getProducto(), linea.getCantidad());
        }
    }

    /** Existencias actuales de un producto en el central, o -1 si no existe. */
    public int consultarExistencias(String codigo) {
        Producto p = inventario.buscarPorCodigo(codigo);
        return p == null ? -1 : p.getExistencias();
    }

    public synchronized int cantidadRegistrados() {
        return documentos.listar().size();
    }

    public synchronized List<RegistroDocumento> listarRegistrados() {
        return documentos.listar();
    }

    public synchronized int getRechazados() {
        return rechazados;
    }

    public synchronized int getReintentosReconocidos() {
        return reintentosReconocidos;
    }
}
