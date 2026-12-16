package sifac.central.datos;

import java.util.List;
import sifac.central.entidades.RegistroDocumento;

/**
 * Contrato de almacenamiento de los documentos recibidos por el central.
 * La lógica (ServicioCentral) solo conoce esta interfaz.
 */
public interface RepositorioDocumentosCentral {

    /** Busca por la clave idCaja/numeroLocal, o null si no existe. */
    RegistroDocumento buscarPorClave(String clave);

    void guardar(RegistroDocumento registro);

    /** Último número de consecutivo asignado (0 si no hay documentos). */
    int ultimoConsecutivo();

    List<RegistroDocumento> listar();
}
