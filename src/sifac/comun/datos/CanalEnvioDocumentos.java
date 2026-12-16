package sifac.comun.datos;

import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;

/**
 * Contrato para entregar un documento emitido al Servidor Central (requisito 11).
 * La capa lógica solo conoce esta interfaz; el socket vive en EnvioCentralSocket.
 */
public interface CanalEnvioDocumentos {

    /**
     * Envía el documento y espera la confirmación.
     *
     * @return ACEPTADO con el consecutivo global, o RECHAZADO con el motivo
     * @throws ServicioExternoException si no hubo comunicación (el documento
     *         sigue pendiente y se debe reintentar)
     */
    ConfirmacionEnvio enviar(Documento documento);

    /** Descripción corta del destino, para mostrar en pantalla. */
    String describirDestino();
}
