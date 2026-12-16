package sifac.comun.datos;

/**
 * Canal por el que la capa de datos avisa que está operando degradada
 * (requisito 15): un servicio externo no respondió y se usó el último dato
 * conocido. La presentación entrega la implementación (por ejemplo, imprimir
 * en consola) al componer el sistema, así la capa de datos no escribe en
 * pantalla y la capa lógica ni se entera.
 */
@FunctionalInterface
public interface AvisoDegradacion {

    void avisar(String mensaje);

    /** Implementación que descarta los avisos (útil en pruebas). */
    AvisoDegradacion SILENCIOSO = mensaje -> { };
}
