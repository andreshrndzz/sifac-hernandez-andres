package sifac.padron.servidor;

import java.io.*;
import java.net.*;
import sifac.padron.datos.RepositorioPadron;
import sifac.padron.entidades.Elector;

public class ServidorSecuencial {

    public static final int PUERTO = 5050;

    public static void main(String[] args) throws Exception {
        RepositorioPadron repo = new RepositorioPadron();
        repo.cargar("PADRON_SINTETICO.txt", "Distelec.txt");
        System.out.println("[servidor] padron cargado: "
                + repo.cantidad() + " electores");

        try (ServerSocket servidor = new ServerSocket(PUERTO)) {
            System.out.println("[servidor] escuchando en el puerto " + PUERTO);
            while (true) {
                Socket s = servidor.accept(); // AQUI SE BLOQUEA
                System.out.println("[servidor] conectado " + s.getPort());
                atender(s, repo); // y aqui se queda
                System.out.println("[servidor] desconectado " + s.getPort());
            }
        }
    }

    // Auditoria S13: socket y flujos en try-with-resources (antes s.close() no
    // se ejecutaba si readLine lanzaba excepcion) y UTF-8 explicito.
    static void atender(Socket socket, RepositorioPadron repo) throws Exception {
        try (Socket s = socket;
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
                PrintWriter out = new PrintWriter(
                        new OutputStreamWriter(s.getOutputStream(), java.nio.charset.StandardCharsets.UTF_8), true)) {
            atenderConsultas(in, out, repo);
        }
    }

    private static void atenderConsultas(BufferedReader in, PrintWriter out, RepositorioPadron repo) throws Exception {
        String cedula;
        while ((cedula = in.readLine()) != null) {
            if (cedula.equals("SALIR")) break;
            Thread.sleep(1500); // simula consulta pesada
            Elector e = repo.buscarBinaria(cedula.trim());
            out.println(e == null ? "NOTFOUND"
                    : "OK|" + e.getCedula() + "|" + e.getNombreCompleto()
                    + "|" + repo.ubicacionDe(e) + "|junta " + e.getJunta());
        }
    }
}