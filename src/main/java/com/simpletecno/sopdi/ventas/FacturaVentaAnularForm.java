package com.simpletecno.sopdi.ventas;


import com.simpletecno.sopdi.utilerias.MyEmailMessanger;
import com.simpletecno.sopdi.SopdiUI;
import com.simpletecno.sopdi.utilerias.Utileria;
import com.simpletecno.sopdi.utilerias.Transaccion;
import com.simpletecno.sopdi.extras.SobranteCuotas;
import com.simpletecno.sopdi.extras.infile.CertificacionFel;
import com.simpletecno.sopdi.extras.infile.CertificadoFelRepositorio;
import com.simpletecno.sopdi.extras.infile.InfileClient;
import com.simpletecno.sopdi.extras.infile.IntentoFel;
import com.vaadin.server.FontAwesome;
import com.vaadin.server.Page;
import com.vaadin.shared.Position;
import com.vaadin.shared.ui.MarginInfo;
import com.vaadin.ui.*;
import com.vaadin.ui.themes.ValoTheme;
//import guatefac.Guatefac;
//import guatefac.Guatefac_Service;

import javax.mail.MessagingException;
import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;


public class FacturaVentaAnularForm extends Window {
    VerticalLayout mainLayout;

    DateField fechaDt;

    TextArea motivo;

    Label codigoPartidaLabel;
    
    Button anularBtn;

    UI mainUI;
    InfileClient infileClient;
    
    String codigoPartida;
    String codigoCC;
    String tipoDocumento;
    int cuota;

    String empresaId = ((SopdiUI) UI.getCurrent()).sessionInformation.getStrAccountingCompanyId();
    String empresaNombre = ((SopdiUI) UI.getCurrent()).sessionInformation.getStrAccountingCompanyName();

    public FacturaVentaAnularForm(String codigoPartida, String codigoCC, String tipoDocumento, int cuota){
        addCloseShortcut(com.vaadin.event.ShortcutAction.KeyCode.ESCAPE, null);
        setModal(true);
        this.codigoPartida = codigoPartida;
        this.codigoCC = codigoCC;
        this.tipoDocumento = tipoDocumento;
        this.cuota = cuota;
        
        mainLayout = new VerticalLayout();
        mainLayout.setSpacing(true);
        mainLayout.setResponsive(true);
        mainLayout.setMargin(false);
        mainLayout.setWidth("100%");

        HorizontalLayout layoutTitle = new HorizontalLayout();
        layoutTitle.setSpacing(true);
        layoutTitle.setMargin(new MarginInfo(true, true, false, true));
        layoutTitle.setWidth("100%");

        this.mainUI = UI.getCurrent();
        setResponsive(true);
        setWidth("80%");
        //setHeight("50%");
        infileClient = new InfileClient(((SopdiUI) mainUI).sessionInformation.getInfileEmisor());

                HorizontalLayout horizontalLayout1 = new HorizontalLayout();
        horizontalLayout1.setSizeFull();
        horizontalLayout1.setSpacing(true);
        horizontalLayout1.setMargin(new MarginInfo(false, true, false, true));

        HorizontalLayout horizontalLayout2 = new HorizontalLayout();
        horizontalLayout2.setSizeFull();
        horizontalLayout2.setSpacing(true);
        horizontalLayout2.setMargin(new MarginInfo(false, true, false, true));
        horizontalLayout2.addStyleName("rcorners3");

        VerticalLayout verticalLayout1 = new VerticalLayout();
        verticalLayout1.setSpacing(true);
        verticalLayout1.setResponsive(true);
        verticalLayout1.setMargin(false);
        verticalLayout1.setWidth("100%");

        HorizontalLayout anularLayout = new HorizontalLayout();
        anularLayout.setSizeFull();
        anularLayout.setSpacing(true);
        anularLayout.setMargin(new MarginInfo(false, true, false, true));

        codigoPartidaLabel = new Label("Partida: " + codigoPartida);
        codigoPartidaLabel.addStyleName(ValoTheme.LABEL_H2);
        codigoPartidaLabel.setSizeUndefined();
        codigoPartidaLabel.addStyleName("h1_custom");
        
        horizontalLayout1.addComponents( codigoPartidaLabel);
        horizontalLayout1.setComponentAlignment(codigoPartidaLabel, Alignment.MIDDLE_RIGHT);
        
        
        fechaDt = new DateField("Fecha Anulacion: ");
        fechaDt.setWidth("10em");
        fechaDt.setDateFormat("dd/MM/yyyy");
        fechaDt.setValue(new java.util.Date());

        motivo = new TextArea("Motivo :", "A solicitud del Cliente");
        motivo.setWidth("100%");

        horizontalLayout2.addComponents(verticalLayout1);
        verticalLayout1.addComponents(fechaDt, motivo);
        
        anularBtn = new Button("Anular");
        anularBtn.addStyleName(ValoTheme.BUTTON_DANGER);
        anularBtn.setDescription("ANULAR DOCUMENTO");
        anularBtn.addListener((Button.ClickListener) (Button.ClickEvent event) -> {
            anularBtn.setEnabled(false);
            try {
                anularDocumento(codigoPartida, tipoDocumento);
                closeWindow();
            } finally {
                anularBtn.setEnabled(true);
            }
        });

        anularLayout.addComponent(anularBtn);
        anularLayout.setComponentAlignment(anularBtn, Alignment.BOTTOM_RIGHT);

        mainLayout.addComponents(horizontalLayout1, horizontalLayout2, anularLayout);

        setContent(mainLayout);
    }

    /**
     * Factura de cuota: toma la boleta de las filas fuera de anticipos (con el sobrante repartido, la factura tiene
     * filas de anticipos con el CodigoCC de varias boletas) y no deja anular si el sobrante de esa boleta ya lo usó
     * otro documento, porque al borrar la boleta ese documento quedaría huérfano.
     */
    private boolean validacionCuota(String codigoFactura) {
        try {
            Connection cnx = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection();
            String boleta = SobranteCuotas.boletaDeFacturaCuota(cnx, empresaId, codigoFactura,
                    ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposClientes());
            if (boleta == null) {
                Notification.show("No se encontró la boleta de esta factura de cuota; no se puede anular, avise.", Notification.Type.WARNING_MESSAGE);
                return false;
            }
            String usa = SobranteCuotas.facturaQueUsaBoleta(cnx, empresaId, boleta, codigoFactura);
            if (usa != null) {
                Notification.show("El sobrante de este pago ya se usó en el documento " + usa + "; anule primero ese.", Notification.Type.WARNING_MESSAGE);
                return false;
            }
            codigoCC = boleta;
            return true;
        } catch (SQLException ex) {
            Logger.getLogger(this.getClass().getName()).log(Level.SEVERE, "Error al validar la boleta de la factura de cuota " + codigoFactura, ex);
            Notification.show("No se pudo validar la boleta de la factura de cuota: " + ex.getMessage(), Notification.Type.ERROR_MESSAGE);
            return false;
        }
    }

    private boolean validacion(String codigoPartida){

        Statement stQuery;
        String queryString;
        ResultSet rsRecords;

        queryString = "SELECT CodigoCC, IdEmpresa, IdNomenclatura, Fecha, Max(IdConciliacion) AS IdConciliacion, count(CodigoPartida) AS DocumentosAsociados ";
        queryString += " FROM contabilidad_partida ";
        queryString += " WHERE codigoCC = '" + codigoPartida + "' ";
        queryString += " AND Estatus <> 'ANULADO' ";
        queryString += " AND IdEmpresa = " + empresaId;
        queryString += " AND IdNomenclatura In (" + ((SopdiUI) mainUI).cuentasContablesDefault.getClientes() + "," +
                                                   ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposClientes() + "," +
                                                   ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposClientes() + ") ";
        queryString += " GROUP BY CodigoCC, IdEmpresa, IdNomenclatura";

        Logger.getLogger(this.getClass().getName()).log(Level.INFO,"QUERY BUSCAR FACTURA VENTA  : " + queryString);

        try {
            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) {
                if(rsRecords.getInt("IdConciliacion") != 0){
                    Notification.show("El Documento ya fue Conciliado, No se puede anular!", Notification.Type.WARNING_MESSAGE);
                    return false;
                }
                if(rsRecords.getInt("DocumentosAsociados") > 1){
                    Notification.show("El Documento tiene otros Documentos Dependientes, No se Puede anular!", Notification.Type.WARNING_MESSAGE);
                    return false;
                }
                java.util.GregorianCalendar fechaCrea = new java.util.GregorianCalendar();
                fechaCrea.setTime(rsRecords.getDate("Fecha"));

                java.util.GregorianCalendar fechaAnulacion = new java.util.GregorianCalendar();
                fechaAnulacion.setTime(fechaDt.getValue());

                if((fechaCrea.get(java.util.GregorianCalendar.MONTH) + 1) < fechaAnulacion.get(java.util.GregorianCalendar.MONTH)){
                    Notification.show("El Documento NO se puede anular despues de 2 Meses de su creacion. Atencion!", Notification.Type.WARNING_MESSAGE);
                    fechaDt.focus();
                    return false;
                }

                if(fechaCrea.after(fechaAnulacion)) {
                    Notification.show("El Documento NO se puede anular antes de su creacion. Atencion!", Notification.Type.WARNING_MESSAGE);
                    fechaDt.focus();
                    return false;
                }
            }
            return true;

        } catch (Exception ex) {
            System.out.println("Error al leer tabla de DOCUMENTO VENTA : " + ex);
            Notification.show("ERROR AL LEER DOCUMENTO VENTA PARA ANULACION : " + ex.getMessage(), Notification.Type.ERROR_MESSAGE);
            ex.printStackTrace();
            return false;
        }

    }

    private void anularDocumento(String codgioPartida, String tipoDocumento) {
        if(cuota == 1 && !validacionCuota(codgioPartida)) return;
        if(!validacion(codgioPartida)) return;

        Statement stQuery;
        String queryString;
        ResultSet rsRecords;

        queryString = "SELECT * ";
        queryString += " FROM contabilidad_partida ";
        queryString += " WHERE codigoPartida = '" + codgioPartida + "' ";
        queryString += " AND IdEmpresa = " + empresaId;
        queryString += " AND IdNomenclatura In (" + ((SopdiUI) mainUI).cuentasContablesDefault.getClientes() + "," + ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposProveedor() + "," +
                                                    ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposClientes() + "," + ((SopdiUI) mainUI).cuentasContablesDefault.getProveedores() + ")";

        Logger.getLogger(this.getClass().getName()).log(Level.INFO,"QUERY BUSCAR FACTURA VENTA  : " + queryString);

        String uuidAnulado;
        String nitReceptor;
        java.util.Date fechaDocumentoBase;
        String archivoNombre;
        BigDecimal montoDocumento;

        try {
            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (!rsRecords.next()) {
                return;
            }
            if(rsRecords.getString("UUID") == null || rsRecords.getString("UUID").isEmpty()) {
                return;
            }

            uuidAnulado = rsRecords.getString("UUID");
            nitReceptor = rsRecords.getString("NitProveedor");
            fechaDocumentoBase = rsRecords.getDate("Fecha");
            archivoNombre = rsRecords.getString("ArchivoNombre");
            montoDocumento = rsRecords.getBigDecimal("MontoDocumento");
            if (montoDocumento != null) {
                montoDocumento = montoDocumento.setScale(2, RoundingMode.HALF_UP);
            }

        } catch (Exception ex) {
            System.out.println("Error al leer tabla de DOCUMENTO VENTA : " + ex);
            Notification.show("ERROR AL LEER DOCUMENTO VENTA PARA ANULACION : " + ex.getMessage(), Notification.Type.ERROR_MESSAGE);
            ex.printStackTrace();
            return;
        }

        /** Infile FEL **/
        // Cliente nuevo por certificacion: el servicio rechaza uno ya usado.
        infileClient = new InfileClient(((SopdiUI) mainUI).sessionInformation.getInfileEmisor());
        final String motivoAnulacion = motivo.getValue();
        final java.util.Date fechaAnulacion = fechaDt.getValue();

        IntentoFel intento = new IntentoFel(
                empresaId,
                "ANULACION",
                "ANUL",
                codgioPartida,
                nitReceptor,
                montoDocumento,
                uuidAnulado,
                Integer.parseInt(((SopdiUI) mainUI).sessionInformation.getStrUserId()),
                "ANULADO"
        );

        Connection cnx = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection();
        CertificacionFel.Resultado resultado;
        try {
            resultado = CertificacionFel.certificar(cnx, intento, infileClient,
                    c -> c.generarAnulacion(uuidAnulado, nitReceptor, codgioPartida, motivoAnulacion,
                            fechaDocumentoBase, fechaAnulacion));
        } catch (SQLException | IllegalStateException ex) {
            Logger.getLogger(this.getClass().getName()).log(Level.SEVERE, "Error al registrar la anulación en Infile", ex);
            Notification.show("Error al registrar la anulación en Infile: " + ex.getMessage(), Notification.Type.ERROR_MESSAGE);
            return;
        }

        switch (resultado.estado) {
            case BLOQUEADA:
                Notification.show("Hay un envío anterior a Infile pendiente de resolver (identificador "
                        + resultado.identificadorBloqueante + "): resultado desconocido o contabilidad pendiente. No reintente; avise a contabilidad.",
                        Notification.Type.ERROR_MESSAGE);
                return;
            case RECHAZADA:
                Logger.getLogger(this.getClass().getName()).log(Level.SEVERE, "ERROR AL CERTIFICAR ANULACION DE DOCUMENTO VENTA : " + infileClient.getDescripcionErrores());
                Notification.show("Infile rechazó la anulación: " + infileClient.getDescripcionErrores(),
                        Notification.Type.ERROR_MESSAGE);
                return;
            case NO_ENVIADA:
                Notification.show("No se pudo certificar la anulación en Infile: "
                        + (infileClient.getUltimoError() != null ? infileClient.getUltimoError() : "motivo local (datos incompletos)"),
                        Notification.Type.WARNING_MESSAGE);
                return;
            case INDETERMINADA:
                Notification.show("No se pudo confirmar si Infile certificó el documento (identificador "
                        + codgioPartida + "). No reintente; avise a contabilidad.",
                        Notification.Type.ERROR_MESSAGE);
                return;
            default:
                break;
        }

        if (!resultado.registrado) {
            Notification.show("Documento CERTIFICADO pero no registrado; anote estos datos y avise. UUID: "
                    + infileClient.getUUID() + ", serie: " + infileClient.getSerie()
                    + ", número: " + infileClient.getNumero(), Notification.Type.ERROR_MESSAGE);
            return;
        }

        // Actualizacion contabilidad_partida y cuotas, en una sola transaccion
        queryString = "UPDATE contabilidad_partida ";
        queryString += " SET Estatus = 'ANULADO' ";
        if(cuota==1) queryString += ",codigoCC = '" + codgioPartida + "' ";
        queryString += " WHERE codigoPartida = '" + codgioPartida + "' ";
        queryString += " AND IdEmpresa = " + empresaId;
        final String queryPartida = queryString;

        String queryEliminarCC = null;
        String queryCuota = null;
        if (cuota == 1) {
            queryString = "DELETE FROM contabilidad_partida ";
            queryString += " WHERE codigoPartida = '" + codigoCC + "' ";
            queryString += " AND IdEmpresa = " + empresaId;
            queryEliminarCC = queryString;

            queryString = "UPDATE cuotas AS c ";
            queryString += " JOIN cuotas_tipo AS ct ON c.TipoCuota = ct.IdCuota ";
            queryString += " JOIN Producto_venta_empresa AS pve ON ct.IdProducto = pve.CorrelativoProducto ";
            queryString += " JOIN contabilidad_partida AS cp ON cp.idProducto = pve.IdProducto ";
            queryString += " AND c.CodigoPartida = cp.CodigoPartida ";
            if (((SopdiUI) mainUI).sessionInformation.getStrAccountingCompanyRegimen().equals("EXENTA")) {
                queryString += " SET c.MontoPagado = GREATEST(0, c.MontoPagado - cp.MontoDocumento) ";
            } else {
                queryString += " SET c.MontoPagado = GREATEST(0, c.MontoPagado - ROUND((cp.MontoDocumento * 112) / 100, 2)) ";
            }
            queryString += " WHERE cp.Estatus = 'ANULADO' ";
            queryString += " AND cp.CodigoPartida = '" + codgioPartida + "' ";
            queryString += " AND cp.IdEmpresa = " + empresaId + ";";
            queryCuota = queryString;
        }
        final String queryEliminarCCFinal = queryEliminarCC;
        final String queryCuotaFinal = queryCuota;
        final long idRegistroFel = resultado.idRegistro;

        boolean contabilidadOk;
        try {
            Transaccion.ejecutar(cnx, c -> {
                try (Statement st = c.createStatement()) {
                    st.executeUpdate(queryPartida);
                    if (queryEliminarCCFinal != null) {
                        st.executeUpdate(queryEliminarCCFinal);
                    }
                    if (queryCuotaFinal != null) {
                        st.executeUpdate(queryCuotaFinal);
                    }
                }
                CertificadoFelRepositorio.marcarContabilizado(c, idRegistroFel);
                return null;
            });
            contabilidadOk = true;
        } catch (Exception ex) {
            Logger.getLogger(this.getClass().getName()).log(Level.SEVERE,
                    "ERROR AL ANULAR PARTIDA/CUOTA DESPUES DE CERTIFICAR. UUID " + uuidAnulado
                            + " QUERIES : " + queryPartida + " | " + queryEliminarCCFinal + " | " + queryCuotaFinal, ex);
            contabilidadOk = false;
        }

        // El PDF del documento anulado reemplaza al anterior en la misma ruta.
        File pdfAnulado = (archivoNombre == null || archivoNombre.isEmpty()) ? null
                : InfileClient.descargarPdf(uuidAnulado, archivoNombre);
        if (pdfAnulado == null) {
            Logger.getLogger(this.getClass().getName()).log(Level.WARNING, "ERROR AL OBTENER PDF DE LA ANULACION, VERIFIQUE! UUID " + uuidAnulado);
            Notification.show("No se pudo descargar el PDF; se puede volver a obtener desde la lista de facturas", Notification.Type.WARNING_MESSAGE);
        }

        try {
            ((FacturaVentaView) (mainUI.getNavigator().getCurrentView())).llenarTablaFacturaVenta();
        } catch (Exception ex) {
            Logger.getLogger(this.getClass().getName()).log(Level.WARNING, "No se pudo refrescar la lista de facturas", ex);
        }

        if (!contabilidadOk) {
            Notification.show("Documento certificado y registrado (UUID " + infileClient.getUUID()
                    + "), pero la contabilidad falló; avise.", Notification.Type.ERROR_MESSAGE);
            return;
        }

        Notification.show("ANULACION DE DOCUMENTO VENTA EXITOSA!", Notification.Type.HUMANIZED_MESSAGE);

    }

    private void closeWindow(){
        this.close();
    }

}
