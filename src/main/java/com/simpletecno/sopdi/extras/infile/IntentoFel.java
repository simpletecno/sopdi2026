package com.simpletecno.sopdi.extras.infile;

import java.math.BigDecimal;

/**
 * Datos de un envio a Infile que se registra en certificado_fel_infile.
 */
public final class IntentoFel {
    public final String idEmpresa;
    public final String pantalla;
    public final String tipoDocumento;
    public final String identificador;
    public final String nitReceptor;
    public final BigDecimal monto;
    public final String uuidReferencia;
    public final int idUsuario;
    /** "INGRESADO" o "ANULADO": estado que toma la fila si Infile certifica. */
    public final String estadoCertificado;

    public IntentoFel(String idEmpresa, String pantalla, String tipoDocumento, String identificador,
                      String nitReceptor, BigDecimal monto, String uuidReferencia, int idUsuario,
                      String estadoCertificado) {
        this.idEmpresa = idEmpresa;
        this.pantalla = pantalla;
        this.tipoDocumento = tipoDocumento;
        this.identificador = identificador;
        this.nitReceptor = nitReceptor;
        this.monto = monto;
        this.uuidReferencia = uuidReferencia;
        this.idUsuario = idUsuario;
        this.estadoCertificado = estadoCertificado;
    }
}
