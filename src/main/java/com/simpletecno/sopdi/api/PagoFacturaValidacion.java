package com.simpletecno.sopdi.api;

import com.simpletecno.sopdi.api.model.PagoYFactura;
import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;

/**
 * Validación sin efectos, y representación canónica para deduplicar solicitudes.
 */
public final class PagoFacturaValidacion {
    private PagoFacturaValidacion() {
    }

    public static String nit(String valor) {
        return valor == null ? "" : valor.trim().replace("-", "").toUpperCase(Locale.ROOT);
    }

    public static String referencia(String valor) {
        if (valor == null) {
            return null;
        }
        if (valor.isBlank() || valor.length() > 128) {
            throw new IllegalArgumentException("Referencia vacía o mayor de 128 caracteres");
        }
        return valor;
    }

    // Conservar el importe del recibo. Una precisión mayor se rechaza aquí.
    public static BigDecimal dinero(BigDecimal monto) {
        if (monto == null || monto.signum() <= 0) {
            throw new IllegalArgumentException("Los montos deben ser positivos");
        }
        try {
            return monto.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException excepcion) {
            throw new IllegalArgumentException("Los montos admiten hasta dos decimales");
        }
    }

    public static JSONObject solicitud(PagoYFactura pago) {
        if (pago == null) {
            throw new IllegalArgumentException("El cuerpo es obligatorio");
        }
        if (pago.getIdEmpresa() == null || pago.getIdEmpresa() <= 0) {
            throw new IllegalArgumentException("idEmpresa debe ser positivo");
        }
        if (pago.getIdProveedor() == null || pago.getIdProveedor().isBlank()) {
            throw new IllegalArgumentException("idProveedor es obligatorio");
        }
        String fecha = pago.getFecha();
        if (fecha == null || !fecha.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("fecha debe ser YYYY-MM-DD");
        }
        try {
            LocalDate.parse(fecha, DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT));
        } catch (RuntimeException excepcion) {
            throw new IllegalArgumentException("Fecha fuera de calendario");
        }
        BigDecimal total = dinero(pago.getMonto());
        JSONObject solicitudNormalizada = new JSONObject().put("idEmpresa", pago.getIdEmpresa()).put("idProveedor", pago.getIdProveedor())
                .put("fecha", fecha).put("monto", total).put("nit", nit(pago.getNit()))
                .put("numeroComprobante", pago.getNumeroComprobante() == null ? "" : pago.getNumeroComprobante())
                .put("idTransaction", referencia(pago.getIdTransaction()));
        JSONArray lineas = new JSONArray();
        BigDecimal suma = BigDecimal.ZERO;
        Set<String> referenciasDetalle = new HashSet<>();
        if (pago.getCuotas() != null) {
            for (PagoYFactura.Cuota cuota : pago.getCuotas()) {
                if (cuota == null) {
                    throw new IllegalArgumentException("cuotas no admite elementos nulos");
                }
                BigDecimal monto = dinero(cuota.getMonto());
                if (cuota.getIdNomenclatura() != null) {
                    throw new IllegalArgumentException("idNomenclatura ya no se admite: cada cuota debe enviar correlativoProducto");
                }
                if (cuota.getCorrelativoProducto() == null || cuota.getCorrelativoProducto() <= 0) {
                    throw new IllegalArgumentException("Cada cuota requiere correlativoProducto positivo");
                }
                String referenciaDetalle = referencia(cuota.getIdTransactionItem());
                if (referenciaDetalle != null && !referenciasDetalle.add(referenciaDetalle)) {
                    throw new IllegalArgumentException("idTransactionItem duplicado");
                }
                lineas.put(new JSONObject().put("concepto", cuota.getConcepto() == null ? "Cuota" : cuota.getConcepto())
                        .put("monto", monto).put("correlativoProducto", cuota.getCorrelativoProducto())
                        .put("idCuota", cuota.getIdCuota()).put("numeroCuota", cuota.getNumeroCuota()).put("idTransactionItem", referenciaDetalle));
                suma = suma.add(monto);
            }
        }
        if (lineas.length() > 0 && suma.compareTo(total) != 0) {
            throw new IllegalArgumentException("monto no coincide con la suma de cuotas");
        }
        return solicitudNormalizada.put("cuotas", lineas);
    }

    // El hash debe ser estable aunque el JSON cambie de orden o use 112.00.
    // El orden de las cuotas sí se conserva.
    public static String canonico(Object valor) {
        if (valor instanceof JSONObject) {
            JSONObject objeto = (JSONObject) valor;
            List<String> propiedades = new ArrayList<>(objeto.keySet());
            Collections.sort(propiedades);
            List<String> campos = new ArrayList<>();
            for (String propiedad : propiedades) {
                campos.add(JSONObject.quote(propiedad) + ":" + canonico(objeto.get(propiedad)));
            }
            return "{" + String.join(",", campos) + "}";
        }
        if (valor instanceof JSONArray) {
            JSONArray elementos = (JSONArray) valor;
            List<String> elementosNormalizados = new ArrayList<>();
            for (int i = 0; i < elementos.length(); i++) {
                elementosNormalizados.add(canonico(elementos.get(i)));
            }
            return "[" + String.join(",", elementosNormalizados) + "]";
        }
        if (valor instanceof Number) {
            return new BigDecimal(valor.toString()).stripTrailingZeros().toPlainString();
        }
        return JSONObject.valueToString(valor);
    }

    public static String hash(String valor) {
        try {
            byte[] huella = MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
            StringBuilder solicitudNormalizada = new StringBuilder();
            for (byte octeto : huella) {
                solicitudNormalizada.append(String.format(Locale.ROOT, "%02x", octeto & 255));
            }
            return solicitudNormalizada.toString();
        } catch (Exception excepcion) {
            throw new IllegalStateException(excepcion);
        }
    }
}
