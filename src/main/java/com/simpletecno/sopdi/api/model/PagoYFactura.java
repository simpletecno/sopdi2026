package com.simpletecno.sopdi.api.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.math.BigDecimal;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Certificar y contabilizar una factura venta")
public class PagoYFactura {

    @Schema(description = "ID de la empresa", example = "101", required = true)
    private Long idEmpresa;

    @Schema(description = "IDProveedor de la ficha empresarial; código textual o entero heredado", example = "004523", required = true, oneOf = {String.class, Long.class})
    @JsonDeserialize(using = CodigoProveedorDeserializer.class)
    private String idProveedor;

    @Schema(description = "Referencia externa única de la certificación dentro de la empresa")
    private String idTransaction;

    @Schema(description = "NIT del cliente", example = "12345678-9")
    private String nit;

    @Schema(description = "Número de comprobante", example = "COMP-2026-000482")
    private String numeroComprobante;

    @Schema(description = "Monto total del pago", example = "112.00", required = true)
    private BigDecimal monto;

    @Schema(description = "Fecha del pago (YYYY-MM-DD)", example = "2026-11-18", required = true)
    private String fecha;

    @Schema(description = "Lista de cuotas que componen el pago")
    private List<Cuota> cuotas;

    // ─── Getters / Setters ────────────────────────────────────────────────────

    public Long getIdEmpresa() {
        return idEmpresa;
    }

    public void setIdEmpresa(Long idEmpresa) {
        this.idEmpresa = idEmpresa;
    }

    public String getIdProveedor() {
        return idProveedor;
    }

    public void setIdProveedor(String idProveedor) {
        this.idProveedor = idProveedor;
    }

    public String getIdTransaction() {
        return idTransaction;
    }

    public void setIdTransaction(String idTransaction) {
        this.idTransaction = idTransaction;
    }

    public String getNit() {
        return nit;
    }

    public void setNit(String nit) {
        this.nit = nit;
    }

    public String getNumeroComprobante() {
        return numeroComprobante;
    }

    public void setNumeroComprobante(String numeroComprobante) {
        this.numeroComprobante = numeroComprobante;
    }

    public BigDecimal getMonto() {
        return monto;
    }

    public void setMonto(BigDecimal monto) {
        this.monto = monto;
    }

    public String getFecha() {
        return fecha;
    }

    public void setFecha(String fecha) {
        this.fecha = fecha;
    }

    public List<Cuota> getCuotas() {
        return cuotas;
    }

    public void setCuotas(List<Cuota> cuotas) {
        this.cuotas = cuotas;
    }

    // ─── Clase interna Cuota ─────────────────────────────────────────────────

    @Schema(description = "Cuota individual dentro de un pago")
    public static class Cuota {

        @Schema(description = "ID de la cuota", example = "8801")
        private Long idCuota;

        @Schema(description = "Identificador externo del detalle; no es un ID de cuota SOPDI")
        private String idTransactionItem;

        public String getIdTransactionItem() {
            return idTransactionItem;
        }

        public void setIdTransactionItem(String value) {
            idTransactionItem = value;
        }

        @Schema(description = "Número de cuota dentro del pago", example = "1")
        private Integer numeroCuota;

        @Schema(description = "Descripción o concepto de la cuota", example = "Cuota de mantenimiento")
        private String concepto;

        @Schema(description = "Monto de la cuota", example = "112.00")
        private BigDecimal monto;

        @Schema(description = "CorrelativoProducto del producto de venta de la empresa; define la cuenta contable, las frases FEL y si es bien o servicio", example = "64", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer correlativoProducto;

        @Schema(description = "Ya no se admite: usar correlativoProducto", deprecated = true, hidden = true)
        private String idNomenclatura;

        public Long getIdCuota() {
            return idCuota;
        }

        public void setIdCuota(Long idCuota) {
            this.idCuota = idCuota;
        }

        public Integer getNumeroCuota() {
            return numeroCuota;
        }

        public void setNumeroCuota(Integer numeroCuota) {
            this.numeroCuota = numeroCuota;
        }

        public String getConcepto() {
            return concepto;
        }

        public void setConcepto(String concepto) {
            this.concepto = concepto;
        }

        public BigDecimal getMonto() {
            return monto;
        }

        public void setMonto(BigDecimal monto) {
            this.monto = monto;
        }

        public Integer getCorrelativoProducto() {
            return correlativoProducto;
        }

        public void setCorrelativoProducto(Integer correlativoProducto) {
            this.correlativoProducto = correlativoProducto;
        }

        public String getIdNomenclatura() {
            return idNomenclatura;
        }

        public void setIdNomenclatura(String idNomenclatura) {
            this.idNomenclatura = idNomenclatura;
        }
    }
}
