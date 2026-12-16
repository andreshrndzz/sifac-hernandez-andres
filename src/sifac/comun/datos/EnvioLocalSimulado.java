package sifac.comun.datos;

import sifac.comun.entidades.ConfirmacionEnvio;
import sifac.comun.entidades.Documento;

/**
 * Canal de envío sin red: acepta todo y numera localmente. Permite correr la
 * caja sola (modo Entrega 1) y probar la lógica sin levantar el central.
 */
public class EnvioLocalSimulado implements CanalEnvioDocumentos {

    private final long demoraMs;
    private int consecutivo;

    public EnvioLocalSimulado() {
        this(0);
    }

    public EnvioLocalSimulado(long demoraMs) {
        this.demoraMs = demoraMs;
    }

    @Override
    public synchronized ConfirmacionEnvio enviar(Documento documento) {
        if (demoraMs > 0) {
            try {
                Thread.sleep(demoraMs);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ServicioExternoException("Envio interrumpido");
            }
        }
        consecutivo++;
        return ConfirmacionEnvio.aceptado(String.format("LOCAL-%06d", consecutivo));
    }

    @Override
    public String describirDestino() {
        return "envio local simulado (sin central)";
    }
}
