package sifac.comun.datos;

/**
 * Falla específica del Servidor de Padrón (Semana 11).
 */
public class ServicioPadronException extends ServicioExternoException {

    public ServicioPadronException(String mensaje) {
        super(mensaje);
    }

    public ServicioPadronException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
