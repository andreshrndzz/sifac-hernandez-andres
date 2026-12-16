package sifac.comun.entidades;

/**
 * Respuesta del Servidor Central a un documento enviado por una caja
 * (requisito 11). Es inmutable: se crea con una de las dos fábricas.
 */
public final class ConfirmacionEnvio {

    private final boolean aceptado;
    private final String consecutivo;
    private final String motivo;

    private ConfirmacionEnvio(boolean aceptado, String consecutivo, String motivo) {
        this.aceptado = aceptado;
        this.consecutivo = consecutivo;
        this.motivo = motivo;
    }

    /** El central registró el documento y le asignó su consecutivo global. */
    public static ConfirmacionEnvio aceptado(String consecutivo) {
        return new ConfirmacionEnvio(true, consecutivo, "");
    }

    /** El central recibió el documento pero lo rechazó por una regla de negocio. */
    public static ConfirmacionEnvio rechazado(String motivo) {
        return new ConfirmacionEnvio(false, "", motivo);
    }

    public boolean isAceptado() {
        return aceptado;
    }

    public String getConsecutivo() {
        return consecutivo;
    }

    public String getMotivo() {
        return motivo;
    }

    @Override
    public String toString() {
        return aceptado ? "ACEPTADO " + consecutivo : "RECHAZADO (" + motivo + ")";
    }
}
