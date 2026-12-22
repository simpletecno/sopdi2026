package com.simpletecno.sopdi.seguridad;

import com.simpletecno.sopdi.SopdiUI;
import com.simpletecno.sopdi.configuracion.ProjectSelectionForm;
import com.simpletecno.sopdi.contabilidad.EmpresaCuentasEquivalentesHelper;
import com.simpletecno.sopdi.extras.infile.Direccion;
import com.simpletecno.sopdi.extras.infile.Emisor;
import com.vaadin.event.ShortcutAction;
import com.vaadin.server.*;
import com.vaadin.shared.ui.MarginInfo;
import com.vaadin.ui.*;

import java.io.ByteArrayInputStream;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Ventana de selección de Empresa Contable y Proyecto.
 * UI modernizada: layout centrado, estilos CSS personalizados.
 *
 * @author user
 */
public class SelectEmpresaContable extends Window {

    // ── Constantes de columnas ───────────────────────────────────────────────
    static final String LOGO_PROPERTY         = "Logo";
    static final String ID_PROPERTY           = "Id";
    static final String NOMBRE_PROPERTY       = "Nombre";
    static final String NOMBRE_CORTO_PROPERTY = "Nombre corto";
    static final String NIT_PROPERTY          = "NIT";
    static final String REGIMEN_PROPERTY      = "REGIMEN";
    static final String ULTIMA_LIQUI_PROPERTY = "Ultima Liq.";

    // ── Componentes principales ──────────────────────────────────────────────
    /** Layout raíz: ocupa todo el Window y centra el panel interior. */
    VerticalLayout rootLayout  = new VerticalLayout();

    /** Panel interior con ancho fijo (70 %) que contiene todo el contenido. */
    VerticalLayout mainLayout  = new VerticalLayout();

    Table empresasTable  = new Table("");
    Table proyectosTable = new Table("");

    UI     mainUI;
    Statement stQuery;
    ResultSet rsRecords;
    String    queryString;
    Button    selectBtn = new Button("Aceptar");
    Button    exitBtn;

    // ────────────────────────────────────────────────────────────────────────
    public SelectEmpresaContable() {
        this.mainUI = UI.getCurrent();

        setSizeFull();
        setModal(true);
        setResizable(false);
        setDraggable(false);
        // Eliminar la barra de título del Window para una apariencia más limpia
        setCaption(null);

        // ── CSS inyectado una sola vez por sesión ────────────────────────────
        injectStyles();

        // ── rootLayout: wrapper que centra mainLayout ────────────────────────
        rootLayout.setSizeFull();
        rootLayout.setMargin(false);
        rootLayout.setSpacing(false);
        rootLayout.addStyleName("sec-root");

        // ── mainLayout: el "card" central ────────────────────────────────────
        mainLayout.setWidth("680px");        // ancho fijo, se ve bien en cualquier resolución
        mainLayout.setHeightUndefined();     // altura se adapta al contenido
        mainLayout.setMargin(new MarginInfo(false, false, false, true));
        mainLayout.setSpacing(false);
        mainLayout.addStyleName("sec-card");

        // ── Título / encabezado ──────────────────────────────────────────────
        buildHeader();

        // ── Tablas ──────────────────────────────────────────────────────────
        createTablaEmpresas();
        llenarTablaEmpresas();

        crearTableProyectos();
        llenarTablaProyectos();

        // ── Botones ──────────────────────────────────────────────────────────
        crearBotones();

        // ── Ensamblar: centrar mainLayout dentro de rootLayout ───────────────
        rootLayout.addComponent(mainLayout);
        rootLayout.setComponentAlignment(mainLayout, Alignment.MIDDLE_CENTER);

        setContent(rootLayout);
    }

    // ── Estilos CSS ──────────────────────────────────────────────────────────
    private void injectStyles() {
        Page.getCurrent().getStyles().add(

            /* ── Card central ────────────────────────────────────────────── */
            ".sec-root { background: transparent; }" +

            ".sec-card {" +
            "  background: #ffffff;" +
            "  border-radius: 14px;" +
            "  box-shadow: 0 12px 48px rgba(0,0,0,0.22);" +
            "  padding: 22px !important;" +
            "  max-height: 92vh;" +
            "  overflow-y: auto;" +
            "}" +

            /* ── Encabezado ───────────────────────────────────────────────── */
            ".sec-header {" +
            "  border-bottom: 2px solid #1976D2;" +
            "  padding-bottom: 14px;" +
            "  margin-bottom: 10px;" +
            "  width: 100%;" +
            "}" +

            ".sec-icon { font-size: 34px; color: #1976D2; line-height: 1; }" +

            ".sec-title {" +
            "  color: #1565C0;" +
            "  font-size: 20px !important;" +
            "  font-weight: 700 !important;" +
            "  margin: 0 !important;" +
            "  line-height: 1.2 !important;" +
            "}" +

            ".sec-subtitle {" +
            "  color: #607D8B;" +
            "  font-size: 13px !important;" +
            "  margin: 3px 0 0 0 !important;" +
            "}" +

            ".sec-section-label {" +
            "  color: #1976D2;" +
            "  font-size: 12px !important;" +
            "  font-weight: 600 !important;" +
            "  letter-spacing: 0.08em;" +
            "  text-transform: uppercase;" +
            "  margin-bottom: 2px !important;" +
            "}" +

            /* ── Tabla: cabecera ──────────────────────────────────────────── */
            ".sec-card .v-table-header-wrap {" +
            "  background: #37474F !important;" +
            "  border-bottom: 2px solid #263238 !important;" +
            "}" +
            ".sec-card .v-table-header-wrap .v-table-caption-container {" +
            "  color: #ECEFF1 !important;" +
            "  font-weight: 600 !important;" +
            "  font-size: 12px !important;" +
            "  text-transform: uppercase;" +
            "  letter-spacing: 0.05em;" +
            "}" +

            /* ── Tabla: cuerpo ────────────────────────────────────────────── */
            ".sec-card .v-table-body {" +
            "  border: 1px solid #BBDEFB !important;" +
            "  border-top: none !important;" +
            "}" +

            /* Filas normales */
            ".sec-card .v-table-body .v-table-row td," +
            ".sec-card .v-table-body .v-table-row-odd td {" +
            "  background: #ffffff !important;" +
            "  color: #263238 !important;" +
            "  border-bottom: 1px solid #EEF2F7 !important;" +
            "  transition: background 0.15s, color 0.15s;" +
            "}" +

            ".sec-card .v-table-body .v-table-row-odd td {" +
            "  background: #F8FBFF !important;" +
            "}" +

            /* Hover — alta prioridad, texto siempre visible */
            ".sec-card .v-table-body .v-table-row:hover td," +
            ".sec-card .v-table-body .v-table-row-odd:hover td {" +
            "  background: #E3F2FD !important;" +
            "  color: #0D47A1 !important;" +
            "  cursor: pointer;" +
            "}" +

            /* ── SELECCIÓN: .v-selected es la clase real de Vaadin 7 ──────── */
            ".sec-card .v-table-body .v-table-row.v-selected td," +
            ".sec-card .v-table-body .v-table-row-odd.v-selected td {" +
            "  background: #1565C0 !important;" +
            "  color: #ffffff !important;" +
            "  font-weight: 600 !important;" +
            "  border-bottom-color: #1976D2 !important;" +
            "}" +

            /* Seleccionado + hover: mantener colores de selección legibles */
            ".sec-card .v-table-body .v-table-row.v-selected:hover td," +
            ".sec-card .v-table-body .v-table-row-odd.v-selected:hover td {" +
            "  background: #1976D2 !important;" +
            "  color: #ffffff !important;" +
            "}" +

            /* ── Área de botones ──────────────────────────────────────────── */
            ".sec-btn-area {" +
            "  border-top: 1px solid #E3E8EF;" +
            "  padding-top: 16px;" +
            "  margin-top: 6px;" +
            "}" +

            /* Botón Aceptar */
            ".sec-btn-accept.v-button {" +
            "  background: linear-gradient(135deg, #1976D2 0%, #0D47A1 100%) !important;" +
            "  color: #ffffff !important;" +
            "  border: none !important;" +
            "  border-radius: 7px !important;" +
            "  font-weight: 700 !important;" +
            "  padding: 0 32px !important;" +
            "  height: 40px !important;" +
            "  box-shadow: 0 3px 10px rgba(21,101,192,0.40) !important;" +
            "  letter-spacing: 0.03em;" +
            "  transition: box-shadow 0.2s, transform 0.1s;" +
            "}" +
            ".sec-btn-accept.v-button:hover {" +
            "  box-shadow: 0 6px 18px rgba(21,101,192,0.55) !important;" +
            "  transform: translateY(-1px);" +
            "}" +
            ".sec-btn-accept.v-button:active { transform: translateY(0); }" +

            /* Botón Salir */
            ".sec-btn-exit.v-button {" +
            "  color: #546E7A !important;" +
            "  border: 1px solid #B0BEC5 !important;" +
            "  border-radius: 7px !important;" +
            "  background: transparent !important;" +
            "  height: 40px !important;" +
            "  padding: 0 20px !important;" +
            "}" +
            ".sec-btn-exit.v-button:hover {" +
            "  background: #ECEFF1 !important;" +
            "  border-color: #78909C !important;" +
            "}"
        );
    }

    // ── Encabezado ───────────────────────────────────────────────────────────
    private void buildHeader() {
        String userName = ((SopdiUI) mainUI).sessionInformation.getStrUserFullName();

        // Ícono decorativo (usando un carácter Unicode — no requiere FontAwesome en el label)
        Label iconLbl = new Label("🏢");
        iconLbl.addStyleName("sec-icon");
        iconLbl.setSizeUndefined();

        // Nombre del usuario en el título
        Label titleLbl = new Label("Bienvenido, " + userName);
        titleLbl.addStyleName("sec-title");
        titleLbl.setSizeUndefined();

        Label subtitleLbl = new Label("Selecciona la empresa contable y el proyecto para continuar");
        subtitleLbl.addStyleName("sec-subtitle");
        subtitleLbl.setSizeUndefined();

        // Columna izquierda: ícono
        VerticalLayout iconCol = new VerticalLayout();
        iconCol.setMargin(false);
        iconCol.setSpacing(false);
        iconCol.setWidthUndefined();
        iconCol.addComponent(iconLbl);
        iconCol.setComponentAlignment(iconLbl, Alignment.MIDDLE_CENTER);

        // Columna derecha: título + subtítulo
        VerticalLayout textCol = new VerticalLayout();
        textCol.setMargin(false);
        textCol.setSpacing(false);
        textCol.addComponents(titleLbl, subtitleLbl);

        HorizontalLayout headerHL = new HorizontalLayout();
        headerHL.setSpacing(true);
        headerHL.setMargin(false);
        headerHL.setWidth("100%");
        headerHL.addStyleName("sec-header");
        headerHL.addComponents(iconCol, textCol);
        headerHL.setComponentAlignment(iconCol, Alignment.MIDDLE_LEFT);
        headerHL.setComponentAlignment(textCol, Alignment.MIDDLE_LEFT);
        headerHL.setExpandRatio(textCol, 1f);

        mainLayout.addComponent(headerHL);
        mainLayout.setComponentAlignment(headerHL, Alignment.TOP_CENTER);
    }

    // ── Tabla de Empresas ────────────────────────────────────────────────────
    public void createTablaEmpresas() {
        // Etiqueta de sección
        Label sectionLbl = new Label("Empresa contable");
        sectionLbl.addStyleName("sec-section-label");
        mainLayout.addComponent(sectionLbl);

        empresasTable.setSelectable(true);
        empresasTable.setWidth("100%");
        empresasTable.setHeight("160px");
        empresasTable.setPageLength(5);
        empresasTable.setImmediate(true);

        empresasTable.addContainerProperty(LOGO_PROPERTY,         Image.class,  null);
        empresasTable.addContainerProperty(ID_PROPERTY,           String.class, null);
        empresasTable.addContainerProperty(NOMBRE_PROPERTY,       String.class, null);
        empresasTable.addContainerProperty(NOMBRE_CORTO_PROPERTY, String.class, null);
        empresasTable.addContainerProperty(NIT_PROPERTY,          String.class, "");

        empresasTable.setColumnAlignments(
                Table.Align.CENTER,
                Table.Align.CENTER,
                Table.Align.LEFT,
                Table.Align.LEFT,
                Table.Align.LEFT
        );

        // Anchos de columna sugeridos
        empresasTable.setColumnWidth(LOGO_PROPERTY, 50);
        empresasTable.setColumnWidth(ID_PROPERTY,   50);

        empresasTable.addItemClickListener(event -> {
            if (event.isDoubleClick()) {
                empresasTable.setValue(event.getItemId());
                if (proyectosTable.getValue() != null) {
                    setEmpresaYProyecto();
                }
            }
        });

        mainLayout.addComponent(empresasTable);
        mainLayout.setComponentAlignment(empresasTable, Alignment.TOP_CENTER);
    }

    public void llenarTablaEmpresas() {
        String queryString = "SELECT * ";
        queryString += "FROM contabilidad_empresa CE ";
        queryString += "INNER JOIN usuario_permisos_empresa UPE ON UPE.IdEmpresa = CE.IdEmpresa AND UPE.IdUsuario = "
                + ((SopdiUI) mainUI).sessionInformation.getStrUserId() + " ";
        queryString += "WHERE CE.IdEmpresa > 0 ";

        try {
            stQuery   = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) {
                int primeraEmpresa = rsRecords.getInt("IdEmpresa");

                do {
                    final byte[] docBytes = rsRecords.getBytes("Logo");
                    final String idEmp    = rsRecords.getString("IdEmpresa");
                    StreamResource logoRes = (docBytes != null)
                            ? new StreamResource(() -> new ByteArrayInputStream(docBytes), idEmp)
                            : defaultLogoResource("emp_" + idEmp);

                    Image logo = new Image(null, logoRes);
                    logo.setImmediate(true);
                    logo.setWidth("35px");
                    logo.setHeight("35px");

                    empresasTable.addItem(new Object[]{
                            logo,
                            idEmp,
                            rsRecords.getString("Empresa"),
                            rsRecords.getString("NombreCorto"),
                            rsRecords.getString("Nit")
                    }, rsRecords.getInt("IdEmpresa"));

                } while (rsRecords.next());

                // Siempre pre-seleccionar la primera empresa
                empresasTable.select(primeraEmpresa);
            } else {
                selectBtn.setEnabled(false);
            }
        } catch (Exception ex) {
            System.out.println("Error al buscar tabla empresas contables: " + ex);
            ex.printStackTrace();
            Notification.show("ERROR AL BUSCAR EMPRESAS CONTABLES.", Notification.Type.ERROR_MESSAGE);
        }
    }

    // ── Tabla de Proyectos ───────────────────────────────────────────────────
    private void crearTableProyectos() {
        // Separador visual
        Label sep = new Label(" ");
        sep.setHeight("4px");
        mainLayout.addComponent(sep);

        // Etiqueta de sección
        Label sectionLbl = new Label("Proyecto");
        sectionLbl.addStyleName("sec-section-label");
        mainLayout.addComponent(sectionLbl);

        proyectosTable.setSelectable(true);
        proyectosTable.setWidth("100%");
        proyectosTable.setHeight("120px");
        proyectosTable.setPageLength(3);
        proyectosTable.setImmediate(true);

        proyectosTable.addContainerProperty(LOGO_PROPERTY,   Image.class,  null);
        proyectosTable.addContainerProperty(NOMBRE_PROPERTY, String.class, null);

        proyectosTable.setColumnAlignments(Table.Align.CENTER,
                Table.Align.LEFT);

        proyectosTable.setColumnWidth(LOGO_PROPERTY, 50);

        proyectosTable.addItemClickListener(event -> {
            if (event.isDoubleClick()) {
                proyectosTable.setValue(event.getItemId());
                if (empresasTable.getValue() != null) {
                    setEmpresaYProyecto();
                }
            }
        });

        mainLayout.addComponent(proyectosTable);
        mainLayout.setComponentAlignment(proyectosTable, Alignment.TOP_CENTER);
    }

    public void llenarTablaProyectos() {
        String queryString = "SELECT Pro.*";
        queryString += " FROM  proyecto_usuario ProUsr";
        queryString += " INNER JOIN proyecto Pro ON Pro.IdProyecto = ProUsr.IdProyecto";
        queryString += " WHERE ProUsr.IdUsuario = " + ((SopdiUI) mainUI).sessionInformation.getStrUserId();

        try {
            stQuery   = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection()
                    .createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) {
                int primerRegistro = rsRecords.getInt("IdProyecto");

                do {
                    final byte[] docBytes = rsRecords.getBytes("Logo");
                    final String idProy   = rsRecords.getString("IdProyecto");
                    StreamResource logoRes = (docBytes != null)
                            ? new StreamResource(() -> new ByteArrayInputStream(docBytes), idProy)
                            : defaultLogoResource("proy_" + idProy);

                    Image logo = new Image(null, logoRes);
                    logo.setImmediate(true);
                    logo.setWidth("35px");
                    logo.setHeight("35px");

                    proyectosTable.addItem(new Object[]{
                            logo,
                            rsRecords.getString("Nombre")
                    }, rsRecords.getInt("IdProyecto"));

                } while (rsRecords.next());

                // Siempre pre-seleccionar el primer proyecto
                proyectosTable.select(primerRegistro);
            } else {
                selectBtn.setEnabled(false);
            }
        } catch (Exception ex) {
            Logger.getLogger(ProjectSelectionForm.class.getName()).log(Level.SEVERE, null, ex);
            System.out.println("Error al intentar leer registros de proyectos: " + ex.getMessage());
            Notification.show("Error al intentar leer registros de proyectos..!", Notification.Type.ERROR_MESSAGE);
        }
    }

    /** Logo SVG genérico para empresas/proyectos sin imagen registrada. */
    private StreamResource defaultLogoResource(String id) {
        String svg =
            "<svg xmlns='http://www.w3.org/2000/svg' width='35' height='35'>" +
            "<rect width='35' height='35' rx='5' fill='#E8EEF5'/>" +
            "<rect x='6' y='7' width='23' height='16' rx='2' fill='#B0BEC5'/>" +
            "<rect x='10' y='11' width='5' height='4' rx='1' fill='#E8EEF5'/>" +
            "<rect x='20' y='11' width='5' height='4' rx='1' fill='#E8EEF5'/>" +
            "<rect x='11' y='24' width='4' height='6' fill='#90A4AE'/>" +
            "<rect x='20' y='24' width='4' height='6' fill='#90A4AE'/>" +
            "</svg>";
        byte[] bytes = svg.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        StreamResource res = new StreamResource(() -> new ByteArrayInputStream(bytes), "nologoid_" + id + ".svg");
        res.setMIMEType("image/svg+xml");
        return res;
    }

    // ── Botones ──────────────────────────────────────────────────────────────
    private void crearBotones() {
        // ── Botón Aceptar (ya inicializado como campo) ───────────────────────
        selectBtn.setIcon(FontAwesome.CHECK);
        selectBtn.addStyleName("sec-btn-accept");
        selectBtn.addClickListener(event -> {
            if (empresasTable.getValue() != null && proyectosTable.getValue() != null) {
                setEmpresaYProyecto();
            } else {
                Notification.show(
                        "Por favor seleccione una empresa y un proyecto.",
                        Notification.Type.WARNING_MESSAGE
                );
            }
        });

        // ── Botón Salir ──────────────────────────────────────────────────────
        exitBtn = new Button("Salir");
        exitBtn.setIcon(FontAwesome.SIGN_OUT);
        exitBtn.setClickShortcut(ShortcutAction.KeyCode.ESCAPE);
        exitBtn.addStyleName("sec-btn-exit");
        exitBtn.addClickListener(event -> ((SopdiUI) mainUI).logOff());

        // ── Layout de botones: Salir a la izquierda, Aceptar a la derecha ───
        HorizontalLayout buttonsLayout = new HorizontalLayout();
        buttonsLayout.setWidth("100%");
        buttonsLayout.setSpacing(true);
        buttonsLayout.setMargin(new MarginInfo(true, false, false, false));
        buttonsLayout.addStyleName("sec-btn-area");

        // Spacer para empujar los botones
        Label spacer = new Label();
        buttonsLayout.addComponents(exitBtn, spacer, selectBtn);
        buttonsLayout.setExpandRatio(spacer, 1f);               // ← centra/empuja
        buttonsLayout.setComponentAlignment(exitBtn,    Alignment.MIDDLE_LEFT);
        buttonsLayout.setComponentAlignment(selectBtn,  Alignment.MIDDLE_RIGHT);

        mainLayout.addComponent(buttonsLayout);
        mainLayout.setComponentAlignment(buttonsLayout, Alignment.BOTTOM_CENTER);
    }

    // ── Lógica de negocio (sin cambios) ─────────────────────────────────────
    private void setEmpresaYProyecto() {

        queryString = "SELECT * FROM proyecto WHERE IdProyecto = " + proyectosTable.getValue();

        try {
            rsRecords = stQuery.executeQuery(queryString);
            rsRecords.next();

            ((SopdiUI) mainUI).sessionInformation.setStrProjectId(
                    String.valueOf(proyectosTable.getValue()));
            ((SopdiUI) mainUI).sessionInformation.setStrProjectName(
                    String.valueOf(proyectosTable.getContainerProperty(
                            proyectosTable.getValue(), NOMBRE_PROPERTY).getValue()));

            byte[] imageBytes = rsRecords.getBytes("Logo");
            if (imageBytes != null) {
                ((SopdiUI) mainUI).sessionInformation.setProjectStreamResource(
                        new StreamResource(
                                () -> new ByteArrayInputStream(imageBytes),
                                ((SopdiUI) mainUI).sessionInformation.getStrProjectId()
                        ));
            } else {
                ((SopdiUI) mainUI).sessionInformation.setProjectStreamResource(null);
            }

            queryString = "SELECT * FROM contabilidad_empresa WHERE idEmpresa = " + empresasTable.getValue();
            rsRecords   = stQuery.executeQuery(queryString);
            rsRecords.next();

            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyId(rsRecords.getString("IdEmpresa"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyName(rsRecords.getString("Empresa"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanySmallName(rsRecords.getString("NombreCorto"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyTaxId(rsRecords.getString("Nit"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyRegimen(rsRecords.getString("Regimen"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyFelUser(rsRecords.getString("UsuarioFEL"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyFelPass(rsRecords.getString("ClaveFEL"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyFelToken(rsRecords.getString("TokenFEL"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyDirection(rsRecords.getString("Direccion"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyBillingDirection(rsRecords.getString("DireccionFactura"));
            ((SopdiUI) mainUI).sessionInformation.setStrAccountingCompanyFelCodProdExento(rsRecords.getString("CodigoProductoExentoFel"));

            // Parámetros fiscales de la empresa contable (IVA / ISR)
            ((SopdiUI) mainUI).sessionInformation.setDblPorcentajeIva(rsRecords.getDouble("PorcentajeIva"));
            ((SopdiUI) mainUI).sessionInformation.setDblMontoMaximoFacturaCf(rsRecords.getDouble("MontoMaximoFacturaCf"));
            ((SopdiUI) mainUI).sessionInformation.setDblMontoInicialRetencionIsr(rsRecords.getDouble("MontoInicialRetencionIsr"));
            ((SopdiUI) mainUI).sessionInformation.setDblMontoMaximoBaseIsrPrimerPorcentaje(rsRecords.getDouble("MontoMaximoBaseIsrPrimerPorcentaje"));
            ((SopdiUI) mainUI).sessionInformation.setDblPrimerPorcentajeIsr(rsRecords.getDouble("PrimerPorcentajeIsr"));
            ((SopdiUI) mainUI).sessionInformation.setDblMontoInicialBaseIsrSegundoPorcentaje(rsRecords.getDouble("MontoInicialBaseIsrSegundoPorcentaje"));
            ((SopdiUI) mainUI).sessionInformation.setDblSegundoPorcentajeIsr(rsRecords.getDouble("SegundoPorcentajeIsr"));

            String nitEmisor = rsRecords.getString("Nit");
            Emisor emisor = new Emisor(
                    nitEmisor == null ? null : nitEmisor.trim(), // Infile rechaza el NIT con espacios al firmar
                    rsRecords.getString("Empresa"),
                    String.valueOf(rsRecords.getString("CorreoContacto")),
                    new Direccion(
                            rsRecords.getString("DireccionFactura"),
                            rsRecords.getString("CodigoPostal"),
                            rsRecords.getString("NombreDepartamento"),
                            rsRecords.getString("NombreMunicipio"),
                            rsRecords.getString("Pais")
                    ),
                    rsRecords.getString("AfiliacionIVA"),
                    "1",
                    rsRecords.getString("NombreCorto"),
                    rsRecords.getString("InfileUsuarioApi"),
                    rsRecords.getString("InfileLlaveApi"),
                    rsRecords.getString("InfileUsuarioFirma"),
                    rsRecords.getString("InfileLlaveFirma"),
                    rsRecords.getString("TipoPersoneria")
            );
            ((SopdiUI) mainUI).sessionInformation.setInfileEmisor(emisor);

            for (Iterator<Component> it = ((SopdiUI) mainUI).getMenuItemsLayout().iterator(); it.hasNext(); ) {
                final Component c = it.next();
                if ("com.vaadin.ui.Label".equals(c.getClass().getName())) {
                    final Label label = (Label) c;
                    if (label.getValue().contains("Contabilidad")) {
                        label.setValue("Contabilidad : " + rsRecords.getString("NombreCorto"));
                        break;
                    }
                }
            }

            // El avatar de userSettings usa la fotografía del usuario
            // (usuario.Fotografia), no el logo de la empresa.
            ((SopdiUI) mainUI).sessionInformation.setPhotoStreamResource(
                    ((SopdiUI) mainUI).getUserPhotoResource());

        } catch (Exception ex) {
            Notification.show(
                    "ERROR AL BUSCAR DATOS DE EMPRESA : " + ex.getMessage(),
                    Notification.Type.WARNING_MESSAGE
            );
            ex.printStackTrace();
        }

        ((SopdiUI) mainUI).fillCuentasContablesPorDefault();
        ((SopdiUI) mainUI).fillProveedoresInstitucionales();
        generarEmpresaCuentasEquivalentes(
                ((SopdiUI) mainUI).sessionInformation.getStrAccountingCompanyId());

        if (((SopdiUI) mainUI).getMenuItems().isEmpty()) {
            ((SopdiUI) mainUI).buildMainView();
        } else {
            mainUI.setContent(((SopdiUI) mainUI).getAppLayout());
            ((SopdiUI) mainUI).getUserSettingsItem().setIcon(
                    ((SopdiUI) UI.getCurrent()).sessionInformation.getPhotoStreamResource());
            // Refresca el logo del proyecto en el header.
            if (((SopdiUI) mainUI).sessionInformation.getProjectStreamResource() != null) {
                ((SopdiUI) mainUI).projectCover.setSource(
                        ((SopdiUI) mainUI).sessionInformation.getProjectStreamResource());
            } else {
                ((SopdiUI) mainUI).projectCover.setSource(((SopdiUI) mainUI).projectLogo);
            }
        }

        if (((SopdiUI) mainUI).currentViewName != null) {
            mainUI.getNavigator().navigateTo(((SopdiUI) mainUI).currentViewName);
        }

        String empresaProyecto = "<strong>(" + ((SopdiUI) mainUI).sessionInformation.getStrAccountingCompanyId() + ") "
                + ((SopdiUI) mainUI).sessionInformation.getStrAccountingCompanySmallName()
                + "<br></strong><strong>"
                + ((SopdiUI) mainUI).sessionInformation.getStrProjectName()
                + "</strong></br>";
        ((Label) ((SopdiUI) mainUI).top.getComponent(0)).setValue(empresaProyecto);

        close();
    }

    private void generarEmpresaCuentasEquivalentes(String idEmpresa) {
        String queryString = "SELECT * ";
        queryString += "FROM empresa_cuenta_equivalente ";
        queryString += "WHERE IdEmpresa = " + idEmpresa + " ";
        queryString += "ORDER BY IdEmpresa, IdNomenclatura, IdEmpresa_1, IdNomenclatura_1";

        try {
            stQuery   = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            // Siempre se inicializa el helper (aunque no existan cuentas equivalentes)
            // para evitar NullPointerException al consultarlo desde los formularios.
            List<Object[]> relaciones = new java.util.ArrayList<>();
            while (rsRecords.next()) {
                Object nom  = rsRecords.getObject("IdNomenclatura");
                Object emp1 = rsRecords.getObject("IdProveedor_1");
                Object nom1 = rsRecords.getObject("IdNomenclatura_1");
                relaciones.add(new Object[]{nom, emp1, nom1});
            }

            EmpresaCuentasEquivalentesHelper helper = new EmpresaCuentasEquivalentesHelper(relaciones);
            ((SopdiUI) mainUI).sessionInformation.setEmpresaCuentasEquivalentesHelper(helper);
        } catch (Exception ex) {
            System.out.println("Error al listar tabla empresas empresa_cuenta_equivalente: " + ex);
            ex.printStackTrace();
            Notification.show(
                    "ERROR AL SELECCIONAR EMPRESAS CONTABLES EQUIVALENTES.",
                    Notification.Type.ERROR_MESSAGE
            );
        }
    }
}