package sifac.central.datos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import sifac.central.entidades.RegistroDocumento;

/**
 * Implementación en memoria. No es thread-safe por sí sola: el ServicioCentral
 * la usa siempre dentro de su sección crítica (registrar es synchronized).
 */
public class RepositorioDocumentosMemoria implements RepositorioDocumentosCentral {

    protected final Map<String, RegistroDocumento> porClave = new HashMap<>();
    protected final List<RegistroDocumento> enOrden = new ArrayList<>();
    protected int ultimo = 0;

    @Override
    public RegistroDocumento buscarPorClave(String clave) {
        return porClave.get(clave);
    }

    @Override
    public void guardar(RegistroDocumento registro) {
        porClave.put(registro.getClave(), registro);
        enOrden.add(registro);
        ultimo = Math.max(ultimo, numeroDe(registro.getConsecutivo()));
    }

    @Override
    public int ultimoConsecutivo() {
        return ultimo;
    }

    @Override
    public List<RegistroDocumento> listar() {
        return new ArrayList<>(enOrden);
    }

    /** "CEN-000042" -> 42 */
    static int numeroDe(String consecutivo) {
        return Integer.parseInt(consecutivo.substring(consecutivo.indexOf('-') + 1));
    }
}
