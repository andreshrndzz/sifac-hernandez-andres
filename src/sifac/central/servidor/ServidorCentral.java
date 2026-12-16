package sifac.central.servidor;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import sifac.central.datos.RepositorioDocumentosArchivo;
import sifac.central.entidades.RegistroDocumento;
import sifac.central.logica.ServicioCentral;
import sifac.comun.datos.RepositorioProductos;
import sifac.comun.datos.RepositorioProductosMemoria;
import sifac.comun.entidades.Producto;

/**
 * Servidor Central de SIFAC (Entrega 2). Acepta conexiones de varias cajas y
 * atiende cada una en su propio hilo (AtencionCaja).
 *
 * Uso: java sifac.central.servidor.ServidorCentral [puerto] [archivoDocumentos]
 * Por defecto: puerto 5052 y datos/central_documentos.txt
 *
 * Hilos: "central-aceptador" solo hace accept(); cada caja recibe un hilo
 * "caja-conexion-N". El hilo main queda leyendo comandos del operador.
 */
public class ServidorCentral {

    public static final int PUERTO_POR_DEFECTO = 5052;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final int puerto;
    private final ServicioCentral servicio;
    private final Set<Socket> conexionesActivas = ConcurrentHashMap.newKeySet();
    private final AtomicInteger contadorConexiones = new AtomicInteger();
    private volatile ServerSocket servidor;
    private Thread aceptador;

    public ServidorCentral(int puerto, ServicioCentral servicio) {
        this.puerto = puerto;
        this.servicio = servicio;
    }

    /** Abre el puerto y arranca el hilo que acepta conexiones. Devuelve el puerto real. */
    public synchronized int iniciar() throws IOException {
        servidor = new ServerSocket(puerto);
        aceptador = new Thread(this::aceptarConexiones, "central-aceptador");
        aceptador.start();
        return servidor.getLocalPort();
    }

    private void aceptarConexiones() {
        // El ServerSocket se cierra al salir de este bloque (o desde detener()).
        try (ServerSocket ss = servidor) {
            log("central", "escuchando en el puerto " + ss.getLocalPort());
            while (!ss.isClosed()) {
                Socket cliente = ss.accept();
                conexionesActivas.add(cliente);
                Thread hilo = new Thread(
                        new AtencionCaja(cliente, servicio, () -> conexionesActivas.remove(cliente)),
                        "caja-conexion-" + contadorConexiones.incrementAndGet());
                hilo.start();
            }
        } catch (SocketException ex) {
            log("central", "puerto cerrado, ya no se aceptan conexiones");
        } catch (IOException ex) {
            log("central", "error aceptando conexiones: " + ex.getMessage());
        }
    }

    /**
     * Apagado ordenado: cierra el ServerSocket (accept() termina con
     * SocketException), cierra las conexiones abiertas (cada hilo sale de
     * readLine) y espera al hilo aceptador.
     */
    public void detener() {
        try {
            ServerSocket ss = servidor;
            if (ss != null) {
                ss.close();
            }
        } catch (IOException ignorada) {
            // ya estaba cerrado
        }
        for (Socket s : conexionesActivas) {
            try {
                s.close();
            } catch (IOException ignorada) {
                // la conexión ya estaba cerrada
            }
        }
        Thread t;
        synchronized (this) {
            t = aceptador;
        }
        if (t != null) {
            try {
                t.join(2000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Bloquea hasta que el hilo aceptador termine. */
    public void esperarFin() {
        Thread t;
        synchronized (this) {
            t = aceptador;
        }
        try {
            if (t != null) {
                t.join();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public int getConexionesActivas() {
        return conexionesActivas.size();
    }

    static void log(String quien, String mensaje) {
        System.out.println("[" + LocalTime.now().format(HORA) + "][" + quien + "] " + mensaje);
    }

    public static void main(String[] args) throws IOException {
        int puerto = args.length >= 1 ? Integer.parseInt(args[0]) : PUERTO_POR_DEFECTO;
        Path archivo = Path.of(args.length >= 2 ? args[1] : "datos/central_documentos.txt");

        RepositorioProductos inventario = new RepositorioProductosMemoria();
        RepositorioDocumentosArchivo documentos = new RepositorioDocumentosArchivo(archivo);
        ServicioCentral servicio = new ServicioCentral(inventario, documentos);
        ServidorCentral central = new ServidorCentral(puerto, servicio);

        System.out.println("==================== SIFAC - SERVIDOR CENTRAL ====================");
        System.out.println("Documentos previos cargados de " + archivo.toAbsolutePath() + ": "
                + documentos.listar().size() + " (ultimo consecutivo " + documentos.ultimoConsecutivo() + ")");
        central.iniciar();
        Runtime.getRuntime().addShutdownHook(new Thread(central::detener, "central-apagado"));

        System.out.println("Comandos: [D] documentos  [I] inventario  [E] estado  [S] salir");
        boolean salirPedido = false;
        try (Scanner sc = new Scanner(System.in)) {
            while (!salirPedido && sc.hasNextLine()) {
                String cmd = sc.nextLine().trim().toUpperCase();
                if (cmd.equals("S")) {
                    salirPedido = true;
                } else if (cmd.equals("D")) {
                    for (RegistroDocumento r : servicio.listarRegistrados()) {
                        System.out.println("   " + r);
                    }
                } else if (cmd.equals("I")) {
                    for (Producto p : inventario.listar()) {
                        System.out.printf("   %-8s %-30s stock %5d%n", p.getCodigo(), p.getDescripcion(),
                                p.getExistencias());
                    }
                } else if (cmd.equals("E")) {
                    System.out.println("   registrados=" + servicio.cantidadRegistrados()
                            + " rechazados=" + servicio.getRechazados()
                            + " reintentos reconocidos=" + servicio.getReintentosReconocidos()
                            + " conexiones activas=" + central.getConexionesActivas());
                }
            }
        }
        if (!salirPedido) {
            // Sin consola (por ejemplo, lanzado en segundo plano): sigue atendiendo
            // hasta que el proceso reciba Ctrl+C; el shutdown hook lo apaga en orden.
            central.esperarFin();
        }
        central.detener();
        log("central", "servidor detenido");
    }
}
