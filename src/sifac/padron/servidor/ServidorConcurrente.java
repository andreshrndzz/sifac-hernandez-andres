package sifac.padron.servidor;

import java.net.ServerSocket;
import java.net.Socket;
import sifac.padron.datos.RepositorioPadron;

/**
 * Servidor de Padron (Semana 11): un hilo por cliente.
 *
 * Uso: ServidorConcurrente [puerto] [archivoPadron] [archivoDistelec]
 * Por defecto: 5051, PADRON_SINTETICO.txt y Distelec.txt en la carpeta de trabajo.
 * Si los archivos no existen, igual arranca con las 5 cedulas sinteticas de la guia.
 *
 * Auditoria de recursos (Semana 13): el ServerSocket ahora se abre en un
 * try-with-resources; antes quedaba abierto si accept() o la carga fallaban.
 */
public class ServidorConcurrente {

    public static final int PUERTO = 5051;

    public static void main(String[] args) throws Exception {
        int puerto = args.length >= 1 ? Integer.parseInt(args[0]) : PUERTO;
        String archivoPadron = args.length >= 2 ? args[1] : "PADRON_SINTETICO.txt";
        String archivoDistelec = args.length >= 3 ? args[2] : "Distelec.txt";

        RepositorioPadron repo = new RepositorioPadron();
        repo.cargar(archivoPadron, archivoDistelec);
        System.out.println("[servidor] padron cargado: " + repo.cantidad() + " electores");

        try (ServerSocket servidor = new ServerSocket(puerto)) {
            System.out.println("[servidor] escuchando en el puerto " + puerto);
            int n = 0;
            while (true) {
                Socket s = servidor.accept();
                n++;
                Thread hilo = new Thread(new AtencionCliente(s, repo), "cliente-" + n);
                System.out.println("[servidor] hilo creado " + hilo.getName()
                        + " estado " + hilo.getState());
                hilo.start();
                System.out.println("[servidor] hilo arrancado " + hilo.getName()
                        + " estado " + hilo.getState());
            }
        }
    }
}