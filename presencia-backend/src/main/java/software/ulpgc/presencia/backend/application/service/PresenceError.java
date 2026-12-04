package software.ulpgc.presencia.backend.application.service;

public final class PresenceError extends RuntimeException {
    public enum Code {
        PERSONA_INEXISTENTE, HORARIO_INEXISTENTE, PERSONA_DUPLICADA,
        PERIODO_SOLAPADO, SIN_HORARIO, FUERA_PERIODO, DIA_LIBRE, EXCEPCION_DUPLICADA,
        JORNADA_CON_FICHAJES, FICHAJE_DUPLICADO, SALIDA_SIN_ENTRADA, SALIDA_DE_OTRA_JORNADA,
        FICHAJE_FUERA_DE_ORDEN
    }

    private final Code code;

    public PresenceError(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
