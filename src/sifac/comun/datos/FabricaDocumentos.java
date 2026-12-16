package sifac.comun.datos;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaContado;
import sifac.comun.entidades.FacturaCredito;
import sifac.comun.entidades.NotaCredito;
import sifac.comun.entidades.Proforma;

/**
 * Reconstruye un Documento a partir del nombre de su tipo, tal como viaja en
 * el protocolo. Es un registro (Map nombre -> constructor), no una cadena de
 * if/switch: agregar un tipo nuevo es agregar una entrada, y a partir de aquí
 * todo el comportamiento (total, inventario) vuelve a ser polimórfico.
 */
public final class FabricaDocumentos {

    private static final Map<String, BiFunction<String, Cliente, Documento>> CONSTRUCTORES = new HashMap<>();

    static {
        CONSTRUCTORES.put(FacturaContado.class.getSimpleName(), FacturaContado::new);
        CONSTRUCTORES.put(FacturaCredito.class.getSimpleName(), FacturaCredito::new);
        CONSTRUCTORES.put(NotaCredito.class.getSimpleName(), NotaCredito::new);
        // La vigencia de la proforma no afecta al central (no toca inventario ni total)
        CONSTRUCTORES.put(Proforma.class.getSimpleName(), (numero, cliente) -> new Proforma(numero, cliente, 0));
    }

    private FabricaDocumentos() {
    }

    public static Documento crear(String tipo, String numero, Cliente cliente) {
        BiFunction<String, Cliente, Documento> constructor = CONSTRUCTORES.get(tipo);
        if (constructor == null) {
            throw new IllegalArgumentException("Tipo de documento desconocido: " + tipo);
        }
        return constructor.apply(numero, cliente);
    }
}
