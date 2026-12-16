package sifac.caja.ui;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import sifac.comun.datos.AvisoDegradacion;
import sifac.comun.datos.CanalEnvioDocumentos;
import sifac.comun.datos.EnvioCentralSocket;
import sifac.comun.datos.EnvioLocalSimulado;
import sifac.comun.datos.RepositorioClientes;
import sifac.comun.datos.RepositorioClientesConRespaldo;
import sifac.comun.datos.RepositorioClientesMemoria;
import sifac.comun.datos.RepositorioClientesPadron;
import sifac.comun.datos.RepositorioProductos;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.datos.RepositorioTipoCambio;
import sifac.comun.datos.ServicioExternoException;
import sifac.comun.datos.TipoCambioBCCR;
import sifac.comun.datos.TipoCambioConRespaldo;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.TipoCambio;
import sifac.comun.logica.ServicioFacturacion;
import sifac.comun.logica.ServicioTipoCambio;

/**
 * Capa de presentacion: consola del cajero (Cliente de Caja). RESTRICCION: no
 * calcula impuestos, descuentos ni recargos. Solo pide datos, llama al
 * ServicioFacturacion y muestra resultados. Su metodo main es el punto de
 * composicion: el unico lugar que elige las implementaciones concretas.
 */
public class ConsolaCaja {

    private final ServicioFacturacion servicio;
    private final String idCaja;

    public ConsolaCaja(ServicioFacturacion servicio, String idCaja) {
        this.servicio = servicio;
        this.idCaja = idCaja;
    }

    /**
     * Ejecuta el menu principal de la consola del cajero.
     */
    public void ejecutar(Scanner sc) {
        Documento actual = null;
        boolean salir = false;

        // Consumidor en segundo plano que vacia ColaEnvio hacia el central (Semanas 8-11)
        servicio.iniciarProcesadorEnvioSegundoPlano();

        while (!salir) {
            mostrarEncabezado(actual);
            System.out.println(" 1. Abrir factura (CONTADO / CREDITO)     8. Cierre de caja del dia");
            System.out.println(" 2. Abrir nota de credito                 9. Documentos del dia por monto");
            System.out.println(" 3. Abrir proforma                       10. Buscar documento por numero");
            System.out.println(" 4. Agregar linea                        11. Facturar documento actual en dolares");
            System.out.println(" 5. Deshacer ultima linea                12. Ver tipo de cambio (BCCR)");
            System.out.println(" 6. Ver documento, historial e inventario 13. Estado de la cola de envio");
            System.out.println(" 7. Cerrar documento y enviar al central  0. Salir");
            System.out.print("Opcion: ");
            if (!sc.hasNextLine()) {
                break;
            }
            String opcion = sc.nextLine().trim();
            try {
                switch (opcion) {
                    case "1":
                        actual = abrir(actual, sc, "factura");
                        break;
                    case "2":
                        actual = abrir(actual, sc, "nota");
                        break;
                    case "3":
                        actual = abrir(actual, sc, "proforma");
                        break;
                    case "4":
                        agregarLinea(actual, sc);
                        break;
                    case "5":
                        deshacer(actual);
                        break;
                    case "6":
                        verDocumento(actual);
                        break;
                    case "7":
                        if (cerrar(actual)) {
                            actual = null;
                        }
                        break;
                    case "8":
                        cierreDeCaja();
                        break;
                    case "9":
                        listarPorMonto();
                        break;
                    case "10":
                        buscar(sc);
                        break;
                    case "11":
                        pasarADolares(actual);
                        break;
                    case "12":
                        verTipoCambio();
                        break;
                    case "13":
                        verCola();
                        break;
                    case "0":
                        salir = true;
                        break;
                    default:
                        System.out.println("Opcion no valida.");
                }
            } catch (ServicioExternoException e) {
                System.out.println("SERVICIO NO DISPONIBLE | " + e.getMessage());
            } catch (IllegalArgumentException | IllegalStateException e) {
                System.out.println("AVISO | " + e.getMessage());
            }
        }
        terminar(actual);
    }

    private void mostrarEncabezado(Documento actual) {
        System.out.println();
        System.out.println("==========================================================================");
        System.out.println("  SIFAC - CONSOLA DE CAJA " + idCaja + "   (" + servicio.describirDestinoEnvio() + ")");
        System.out.println("==========================================================================");
        if (actual != null) {
            System.out.printf("Documento en curso: %s | %s | Subtotal: %.2f%n",
                    actual.describir(), actual.getMoneda(), actual.getSubtotal());
        } else {
            System.out.println("Documento en curso: [ninguno]");
        }
        System.out.printf("Envio: %d en cola | %d confirmados | %d rechazados por el central%n",
                servicio.getColaEnvio().tamano(), servicio.getDocumentosEnviados(),
                servicio.getDocumentosRechazados());
        String problema = servicio.getUltimoProblemaEnvio();
        if (problema != null) {
            System.out.println("  >>> CENTRAL SIN RESPUESTA: " + problema);
            System.out.println("  >>> La caja sigue operando; los documentos esperan en la cola local y se reintentan.");
        }
        System.out.println("--------------------------------------------------------------------------");
    }

    private Documento abrir(Documento actual, Scanner sc, String tipo) {
        if (actual != null) {
            System.out.println("AVISO | Ya hay un documento abierto (" + actual.getNumero() + "). Cierrelo primero.");
            return actual;
        }
        System.out.print("Cedula del cliente: ");
        String cedula = sc.nextLine().trim();
        Documento nuevo;
        if (tipo.equals("factura")) {
            System.out.print("Forma de pago (CONTADO/CREDITO): ");
            nuevo = servicio.abrirFactura(cedula, sc.nextLine().trim());
        } else if (tipo.equals("nota")) {
            nuevo = servicio.abrirNotaCredito(cedula);
        } else {
            System.out.print("Dias de vigencia (ej. 15): ");
            int dias;
            try {
                dias = Integer.parseInt(sc.nextLine().trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Los dias de vigencia deben ser un numero entero");
            }
            nuevo = servicio.abrirProforma(cedula, dias);
        }
        System.out.println("CLIENTE | " + nuevo.getCliente().getCedula() + " | " + nuevo.getCliente().getNombre());
        System.out.println("Documento abierto: " + nuevo.getNumero() + " (" + nuevo.getClass().getSimpleName()
                + ") [" + nuevo.getEstadoActual() + "]");
        return nuevo;
    }

    private void agregarLinea(Documento actual, Scanner sc) {
        if (actual == null) {
            System.out.println("No hay documento abierto. Abra uno primero.");
            return;
        }
        mostrarInventario();
        System.out.print("Codigo del producto: ");
        String codigo = sc.nextLine().trim().toUpperCase();
        System.out.print("Cantidad: ");
        int cantidad;
        try {
            cantidad = Integer.parseInt(sc.nextLine().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Ingrese una cantidad numerica valida");
        }
        servicio.agregarLinea(actual, codigo, cantidad);
        Producto p = servicio.consultarProducto(codigo);
        System.out.println("Linea agregada: " + cantidad + " x " + p.getDescripcion()
                + " (stock local: " + p.getExistencias() + ")");
    }

    private void deshacer(Documento actual) {
        if (actual == null) {
            System.out.println("No hay documento abierto.");
        } else if (servicio.deshacerUltimaLinea(actual)) {
            System.out.println("Ultima linea eliminada y su efecto en el inventario revertido.");
        } else {
            System.out.println("Nada que deshacer: la pila de operaciones esta vacia.");
        }
    }

    private void verDocumento(Documento actual) {
        mostrarInventario();
        if (actual == null) {
            return;
        }
        System.out.println("\n--- DOCUMENTO EN CURSO ---");
        imprimirDocumento(actual);
    }

    private void imprimirDocumento(Documento d) {
        System.out.println("Documento: " + d.describir() + " (" + d.getClass().getSimpleName() + ")");
        for (LineaDetalle ld : d.getLineas()) {
            System.out.printf("   - %-8s %-30s %4d x %9.2f = %11.2f%n", ld.getProducto().getCodigo(),
                    ld.getProducto().getDescripcion(), ld.getCantidad(), ld.getProducto().getPrecioUnitario(),
                    ld.getImporte());
        }
        System.out.printf("Subtotal: %.2f | Total: CRC %.2f%n", d.getSubtotal(), d.calcularTotal());
        if (d.getMoneda().equals(Documento.MONEDA_DOLARES)) {
            System.out.printf(Locale.US, "Total en dolares: USD %.2f (tipo de cambio de venta %.2f)%n",
                    d.getTotalEnMoneda(), d.getTipoCambio());
        }
        if (d.getConsecutivoCentral() != null) {
            System.out.println("Consecutivo del central: " + d.getConsecutivoCentral());
        }
        System.out.println("Historial de estados (lista enlazada propia):");
        System.out.print(d.getHistorial().verHistorialDetallado());
    }

    private boolean cerrar(Documento actual) {
        if (actual == null) {
            System.out.println("No hay documento abierto.");
            return false;
        }
        servicio.cerrarDocumento(actual);
        System.out.println("Documento cerrado: " + actual.describir());
        System.out.printf("   Total: CRC %.2f%s%n", actual.calcularTotal(),
                actual.getMoneda().equals(Documento.MONEDA_DOLARES)
                ? String.format(Locale.US, "  (USD %.2f)", actual.getTotalEnMoneda()) : "");
        System.out.println("   Historial: " + actual.verHistorialEstados());
        System.out.println("   Encolado: el hilo en segundo plano lo envia al central y espera su confirmacion.");
        return true;
    }

    private void cierreDeCaja() {
        System.out.println("\n--- CIERRE DE CAJA DEL DIA (" + idCaja + ") ---");
        List<Documento> delDia = servicio.getDocumentosDelDia();
        if (delDia.isEmpty()) {
            System.out.println("No se han cerrado documentos hoy.");
        }
        for (Documento d : delDia) {
            System.out.printf("%-9s %-15s %12.2f | %-11s | %s%n", d.getNumero(), d.getClass().getSimpleName(),
                    d.calcularTotal(), d.getConsecutivoCentral() == null ? "-" : d.getConsecutivoCentral(),
                    d.getEstadoActual());
        }
        System.out.printf("Cierre de caja total (sin rechazados): CRC %.2f%n", servicio.cerrarCajaDelDia());
        verCola();
    }

    private void listarPorMonto() {
        List<Documento> delDia = servicio.getDocumentosDelDia();
        if (delDia.isEmpty()) {
            System.out.println("No hay documentos cerrados para ordenar.");
            return;
        }
        System.out.println("\n--- DOCUMENTOS ORDENADOS POR MONTO (MENOR A MAYOR) ---");
        List<Documento> porMonto = servicio.listarOrdenadosPorMonto(delDia);
        for (int i = 0; i < porMonto.size(); i++) {
            Documento d = porMonto.get(i);
            System.out.printf("   [%d] %-9s %-15s Total: %12.2f | Cliente: %s%n", i, d.getNumero(),
                    d.getClass().getSimpleName(), d.calcularTotal(), d.getCliente().getNombre());
        }
    }

    private void buscar(Scanner sc) {
        List<Documento> delDia = servicio.getDocumentosDelDia();
        if (delDia.isEmpty()) {
            System.out.println("No hay documentos cerrados para buscar.");
            return;
        }
        System.out.print("Numero del documento (ej. FC-001, FCR-001, NC-001, PRO-001): ");
        String numero = sc.nextLine().trim();
        Documento encontrado = servicio.buscarDocumentoPorNumero(delDia, numero);
        if (encontrado == null) {
            System.out.println("No existe ningun documento con el numero: " + numero);
        } else {
            System.out.println("DOCUMENTO ENCONTRADO (busqueda binaria):");
            imprimirDocumento(encontrado);
        }
    }

    private void pasarADolares(Documento actual) {
        if (actual == null) {
            System.out.println("No hay documento abierto.");
            return;
        }
        TipoCambio tc = servicio.facturarEnDolares(actual);
        System.out.printf(Locale.US, "Documento %s facturado en dolares. Tipo de cambio de venta: %.2f (%s)%n",
                actual.getNumero(), tc.getVenta(), tc.getFecha());
        System.out.printf(Locale.US, "Total actual: CRC %.2f = USD %.2f%n", actual.calcularTotal(),
                actual.getTotalEnMoneda());
    }

    private void verTipoCambio() {
        TipoCambio tc = servicio.consultarTipoCambio();
        System.out.printf(Locale.US, "Tipo de cambio del %s: compra %.2f | venta %.2f | diferencial %.2f%n",
                tc.getFecha(), tc.getCompra(), tc.getVenta(), tc.diferencial());
    }

    private void verCola() {
        System.out.printf("Cola de envio (FIFO): %d pendientes -> %s%n", servicio.getColaEnvio().tamano(),
                servicio.getColaEnvio().listarPendientes());
        System.out.printf("Confirmados: %d | Rechazados: %d | Intentos sin conexion: %d%n",
                servicio.getDocumentosEnviados(), servicio.getDocumentosRechazados(),
                servicio.getIntentosFallidos());
    }

    private void mostrarInventario() {
        System.out.println("\n--- INVENTARIO LOCAL DE LA CAJA ---");
        for (Producto p : servicio.listarProductos()) {
            System.out.printf("   %-8s | %-30s | Precio: %9.2f | Stock: %4d%n",
                    p.getCodigo(), p.getDescripcion(), p.getPrecioUnitario(), p.getExistencias());
        }
    }

    private void terminar(Documento actual) {
        if (actual != null) {
            System.out.println("AVISO | El documento " + actual.getNumero() + " quedo abierto y se descarta.");
        }
        System.out.println("Cerrando la caja: se espera a que el hilo envie los documentos pendientes...");
        servicio.detenerProcesadorEnvio();
        System.out.printf("Resumen -> Producidos: %d | Confirmados: %d | Rechazados: %d | Pendientes: %d%n",
                servicio.getColaEnvio().getTotalEncolados(), servicio.getDocumentosEnviados(),
                servicio.getDocumentosRechazados(), servicio.getColaEnvio().tamano());
        if (servicio.getColaEnvio().tamano() > 0) {
            System.out.println("PENDIENTES SIN ENVIAR (central no disponible): "
                    + servicio.getColaEnvio().listarPendientes());
        }
        System.out.println("Sesion finalizada.");
    }

    /**
     * Punto de entrada y de composicion del Cliente de Caja.
     *
     * Uso: ConsolaCaja [idCaja] [hostPadron:puerto] [hostCentral:puerto]
     *      ConsolaCaja --local   (sin red, como en la Entrega 1)
     */
    public static void main(String[] args) {
        ConfiguracionCaja cfg = ConfiguracionCaja.desde(args);
        AvisoDegradacion aviso = mensaje -> System.out.println("  >>> AVISO: " + mensaje);

        RepositorioClientes repoClientes;
        CanalEnvioDocumentos canal;
        if (cfg.modoLocal) {
            repoClientes = new RepositorioClientesMemoria();
            canal = new EnvioLocalSimulado(300);
        } else {
            repoClientes = new RepositorioClientesPadron(cfg.hostPadron, cfg.puertoPadron);
            repoClientes = new RepositorioClientesConRespaldo(repoClientes, cfg.cacheClientes, aviso);
            // El turno (caja + inicio de la sesion) identifica los documentos ante el central:
            // al reiniciar la caja su numeracion local vuelve a FC-001 y no debe confundirse
            // con el FC-001 del turno anterior (la idempotencia es por turno/numero).
            String turno = cfg.idCaja + "@" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            canal = new EnvioCentralSocket(cfg.hostCentral, cfg.puertoCentral, turno);
        }
        RepositorioTipoCambio repoTipoCambio = new TipoCambioConRespaldo(
                new TipoCambioBCCR(cfg.tokenBccr), cfg.cacheTipoCambio, 30 * 60 * 1000L, aviso);
        RepositorioProductos repoProductos = new RepositorioProductosMemoria();

        ServicioFacturacion servicio = new ServicioFacturacion(repoClientes, repoProductos, canal,
                new ServicioTipoCambio(repoTipoCambio));

        if (cfg.tokenBccr.isEmpty()) {
            System.out.println("  >>> AVISO: no hay token del BCCR (BCCR_TOKEN o config/bccr.properties);"
                    + " se usara el ultimo tipo de cambio guardado, si existe.");
        }
        if (!cfg.modoLocal) {
            System.out.println("Padron: " + cfg.hostPadron + ":" + cfg.puertoPadron
                    + " | Central: " + cfg.hostCentral + ":" + cfg.puertoCentral);
        }
        try (Scanner sc = new Scanner(System.in)) {
            new ConsolaCaja(servicio, cfg.idCaja).ejecutar(sc);
        }
    }
}
