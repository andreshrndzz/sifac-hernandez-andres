package sifac.comun.datos;

/**
 * Falla de un servicio externo (padrón, BCCR o Servidor Central): no respondió,
 * se agotó el tiempo de espera o contestó algo que no respeta el protocolo.
 * Es una excepción no verificada para que la capa lógica no tenga que conocer
 * los detalles de red; la presentación decide cómo avisar al usuario.
 */
public class ServicioExternoException extends RuntimeException {

    public ServicioExternoException(String mensaje) {
        super(mensaje);
    }

    public ServicioExternoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
