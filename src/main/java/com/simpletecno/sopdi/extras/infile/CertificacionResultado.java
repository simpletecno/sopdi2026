package com.simpletecno.sopdi.extras.infile;

import org.json.JSONObject;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * No confunde una excepción de transporte con un rechazo fiscal.
 */
public final class CertificacionResultado {
    public enum Tipo {CERTIFICADA, RECHAZADA, LOCAL, INDETERMINADA}

    public final Tipo tipo;
    public final String respuesta;

    public CertificacionResultado(Tipo tipo, String respuesta) {
        this.tipo = tipo;
        this.respuesta = respuesta;
    }

    public static void validarDte(JSONObject respuestaJson) {
        if (!Boolean.TRUE.equals(respuestaJson.opt("resultado"))) {
            throw new IllegalArgumentException("El resultado no confirma certificación");
        }
        String uuid = respuestaJson.getString("uuid");
        if (!UUID.fromString(uuid).toString().equalsIgnoreCase(uuid)) {
            throw new IllegalArgumentException("UUID inválido");
        }
        if (respuestaJson.getString("serie").replace("*", "").isBlank()) {
            throw new IllegalArgumentException("Serie vacía");
        }
        BigInteger numero = new BigInteger(respuestaJson.get("numero").toString());
        if (numero.signum() <= 0 || numero.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("Número inválido");
        }
        OffsetDateTime.parse(respuestaJson.getString("fecha"));
    }

    public static CertificacionResultado analizar(String respuestaRemota, int estadoHttp, boolean enviado) {
        if (!enviado) {
            return new CertificacionResultado(Tipo.LOCAL, respuestaRemota);
        }
        try {
            JSONObject respuestaJson = new JSONObject(respuestaRemota);
            if (estadoHttp == 200 && Boolean.TRUE.equals(respuestaJson.opt("resultado"))) {
                validarDte(respuestaJson);
                return new CertificacionResultado(Tipo.CERTIFICADA, respuestaRemota);
            }
            // Solo un rechazo explícito permite diferenciarlo de un envío incierto.
            if (estadoHttp == 200 && Boolean.FALSE.equals(respuestaJson.opt("resultado"))
                    && respuestaJson.optString("uuid", "").isEmpty() && respuestaJson.optInt("cantidad_errores", 0) > 0
                    && respuestaJson.optJSONArray("descripcion_errores") != null
                    && respuestaJson.getJSONArray("descripcion_errores").length() > 0) {
                return new CertificacionResultado(Tipo.RECHAZADA, respuestaRemota);
            }
        } catch (RuntimeException ignored) { /* Resultado no concluyente: conservar evidencia. */ }
        return new CertificacionResultado(Tipo.INDETERMINADA, respuestaRemota);
    }
}
