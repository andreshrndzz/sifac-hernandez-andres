package sifac.comun.datos;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import sifac.comun.entidades.Cliente;
import sifac.comun.logica.ServicioFacturacion;
import sifac.comun.entidades.Documento;

/**
 * Requisitos 10 y 15: consulta al padrón por socket y degradación con el
 * último dato conocido cuando el padrón no responde.
 */
public class RepositorioClientesConRespaldoTest {

    /** Padrón de ensayo: atiende UNA consulta y responde con la línea dada. */
    private static int padronDeEnsayo(String respuesta) throws Exception {
        ServerSocket ss = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (ServerSocket servidor = ss;
                    Socket s = servidor.accept();
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    PrintWriter out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {
                String cedula = in.readLine();
                out.println(respuesta.replace("{cedula}", cedula));
            } catch (Exception ignorada) {
                // fin del ensayo
            }
        });
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    private static int puertoCerrado() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            return ss.getLocalPort(); // al cerrarse, nadie escucha en este puerto
        }
    }

    @Test
    public void consultaElPadronPorSocketYRecuerdaElNombre() throws Exception {
        int puerto = padronDeEnsayo("OK|{cedula}|MARIA JOSE JIMENEZ ROJAS|SAN JOSE|junta 1");
        List<String> avisos = new ArrayList<>();
        RepositorioClientesConRespaldo repo = new RepositorioClientesConRespaldo(
                new RepositorioClientesPadron("localhost", puerto), null, avisos::add);

        Cliente c = repo.buscarPorCedula("112340567");

        assertEquals("MARIA JOSE JIMENEZ ROJAS", c.getNombre());
        assertEquals(1, repo.cantidadEnCache());
        assertTrue(avisos.isEmpty());
    }

    @Test
    public void padronCaidoUsaElUltimoNombreConocidoYAvisa() throws Exception {
        Path cache = Files.createTempFile("clientes", ".txt");
        Files.delete(cache);
        try {
            int puerto = padronDeEnsayo("OK|{cedula}|CARLOS MORA VARGAS|ALAJUELA|junta 3");
            new RepositorioClientesConRespaldo(new RepositorioClientesPadron("localhost", puerto), cache,
                    AvisoDegradacion.SILENCIOSO).buscarPorCedula("203450678");

            // Reinicio de la caja con el padrón apagado: el nombre sale del archivo de caché
            List<String> avisos = new ArrayList<>();
            RepositorioClientesConRespaldo repo = new RepositorioClientesConRespaldo(
                    new RepositorioClientesPadron("localhost", puertoCerrado(), 500, 500), cache, avisos::add);
            Cliente c = repo.buscarPorCedula("203450678");

            assertEquals("CARLOS MORA VARGAS", c.getNombre());
            assertEquals(1, avisos.size());
            assertTrue(avisos.get(0).contains("ultimo nombre conocido"));
        } finally {
            Files.deleteIfExists(cache);
        }
    }

    @Test
    public void padronCaidoSinDatoPermiteSeguirConNombrePendiente() throws Exception {
        List<String> avisos = new ArrayList<>();
        RepositorioClientesConRespaldo repo = new RepositorioClientesConRespaldo(
                new RepositorioClientesPadron("localhost", puertoCerrado(), 500, 500), null, avisos::add);

        Cliente c = repo.buscarPorCedula("305670123");

        assertEquals(RepositorioClientesConRespaldo.NOMBRE_PENDIENTE, c.getNombre());
        assertEquals(1, avisos.size());
    }

    @Test
    public void notFoundDelPadronNoUsaElCacheYElServicioRechaza() throws Exception {
        int puerto = padronDeEnsayo("NOTFOUND");
        RepositorioClientesConRespaldo repo = new RepositorioClientesConRespaldo(
                new RepositorioClientesPadron("localhost", puerto), null, AvisoDegradacion.SILENCIOSO);
        ServicioFacturacion servicio = new ServicioFacturacion(repo, new RepositorioProductosMemoria());
        try {
            servicio.abrirFactura("999999999", "CONTADO");
            fail("Una cedula inexistente debe rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertEquals("Cliente no registrado", esperado.getMessage());
        }
    }

    @Test
    public void laLogicaNoCambiaAlUsarElPadron() throws Exception {
        // Mismo ServicioFacturacion de la Entrega 1: solo cambia el repositorio inyectado
        int puerto = padronDeEnsayo("OK|{cedula}|ANA LUCIA SOLANO CHAVES|CARTAGO|junta 4");
        ServicioFacturacion servicio = new ServicioFacturacion(
                new RepositorioClientesConRespaldo(new RepositorioClientesPadron("localhost", puerto), null, null),
                new RepositorioProductosMemoria());
        Documento d = servicio.abrirFactura("305670123", "CONTADO");
        assertEquals("ANA LUCIA SOLANO CHAVES", d.getCliente().getNombre());
    }

    @Test(expected = IllegalArgumentException.class)
    public void cedulaMalFormadaSeRechazaSinSalirALaRed() throws Exception {
        new RepositorioClientesConRespaldo(new RepositorioClientesPadron("localhost", puertoCerrado()), null, null)
                .buscarPorCedula("12-34");
    }
}
