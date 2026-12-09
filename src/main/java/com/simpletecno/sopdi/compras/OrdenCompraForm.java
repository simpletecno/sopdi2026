package com.simpletecno.sopdi.compras;

import com.simpletecno.sopdi.MyDatabaseProvider;
import com.simpletecno.sopdi.SopdiUI;
import com.simpletecno.sopdi.operativo.EstimacionesWindow;
import com.simpletecno.sopdi.operativo.IntegracionActual;
import com.simpletecno.sopdi.operativo.IntegracionItemCostos;
import com.simpletecno.sopdi.utilerias.Utileria;
import com.vaadin.data.Item;
import com.vaadin.data.Property;
import com.vaadin.data.fieldgroup.FieldGroup;
import com.vaadin.data.util.IndexedContainer;
import com.vaadin.data.util.filter.SimpleStringFilter;
import com.vaadin.event.SelectionEvent;
import com.vaadin.server.FontAwesome;
import com.vaadin.server.Page;
import com.vaadin.server.StreamResource;
import com.vaadin.server.VaadinService;
import com.vaadin.shared.Position;
import com.vaadin.shared.ui.MarginInfo;
import com.vaadin.shared.ui.combobox.FilteringMode;
import com.vaadin.shared.ui.grid.HeightMode;
import com.vaadin.shared.ui.label.ContentMode;
import com.vaadin.ui.*;
import com.vaadin.ui.renderers.ButtonRenderer;
import com.vaadin.ui.themes.ValoTheme;
import com.wcs.wcslib.vaadin.widget.multifileupload.ui.MultiFileUpload;
import com.wcs.wcslib.vaadin.widget.multifileupload.ui.UploadFinishedHandler;
import com.wcs.wcslib.vaadin.widget.multifileupload.ui.UploadStateWindow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.vaadin.dialogs.ConfirmDialog;
import org.vaadin.ui.NumberField;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
//import org.vaadin.ui.NumberField;

/**
 *
 * @author user
 */
public class OrdenCompraForm extends Window {

    String idOrdenCompra;

    UI mainUI;
    Statement stQuery = null, stQuery2 = null, stQuery3 = null;
    ResultSet rsRecords = null, rsRecords2 = null, rsRecords3 = null;
    String queryString;
    PreparedStatement stPreparedQuery = null;
    Statement stQuery1   = null;
    ResultSet rsRecords1 = null;

    VerticalLayout contentLayout;
    HorizontalLayout mainForm;
    VerticalLayout leftLayout;
    VerticalLayout rightLayout;

    ComboBox tipoOrdenCompraCbx;
    ComboBox proveedorCbx;
    Label porcentajeAnticipoLbl;
    NumberField anticipoTxt;
    Label diasCretidoLbl;
    TextField responsableTxt;
    ComboBox contactoObraCbx;
    ComboBox monedaCbx;
    NumberField montoTxt;
    NumberField anticipoPendienteTxt;
    NumberField baseImponibleTxt;
    NumberField ivaTxt;
    NumberField retencionIsrTxt;
    NumberField porcentajeToleranciaTxt;
    TextField direccionTxt;
    TextField referenciaEtregaTxt;
    TextField nombreChequeTxt;
    ComboBox cuentaContableCbx;
    TextField cotizacionReferenciaTxt;
    TextField razonTxt;

    Button salirBtn;
    Button guardarBtn;

    MultiFileUpload singleUpload;

    public File planillaFile;
    public XSSFWorkbook workbook;
    public XSSFSheet sheet;
    private FileInputStream fileInputStream;

    private final ContenedorDetalle idccContainer = new ContenedorDetalle();
    Grid idccGrid;
    Grid.FooterRow footerRow;

    HorizontalLayout buttonsLayout = new HorizontalLayout();

    static final String ID_PROPERTY = "Id";
    static final String PROJECT_PROPERTY = "Project";
    static final String IDCC_PROPERTY = "IDCC";
    static final String IDEX_PROPERTY = "IDEX";
    static final String DESCRIPCION_PROPERTY = "Descripción";
    static final String TOTAL_PROPERTY = "Total";
    static final String TOTALSF_PROPERTY = "TSF";
    static final String VER_PLU_PROPERTY = "Ver PLUs";

    // Detalle por área y cuenta que se muestra en la compra parcial y se usa en su PDF.
    static final String AREA_PROPERTY = "AREA";
    static final String CUENTA_PROPERTY = "CUENTA";
    static final String DESCRIPCION_CUENTA_PROPERTY = "Descripción cuenta";
    static final String CANTIDAD_PROPERTY = "CANTIDAD";
    static final String PRECIO_PROPERTY = "PRECIO";
    static final String UNIDADES_PENDIENTES_PROPERTY = "Unidades pendientes";
    static final String IMPORTE_PENDIENTE_PROPERTY = "Importe pendiente";

    static DecimalFormat numberFormat = new DecimalFormat("#,###,##0.00");

    double porcentajeAnticipo = 0.00;
    double baseImponible = 0.00;
    double diferencia = 0.00;
    double retencionIsr = 0.00;

    String codigoCc = "";
    String documento = "";
    Object selectedItem;
    private boolean ordenCerrada;
    private Window progresoCargaGrid;
    private int intervaloSondeoAnterior;
    /** Tooltip de los renglones de compra parcial cuyo saldo pendiente comparten varias áreas. */
    private final Map<Object, String> avisoSaldoCompartido = new HashMap<>();

    String empresaId = ((SopdiUI) UI.getCurrent()).sessionInformation.getStrAccountingCompanyId();
    String empresaNombre = ((SopdiUI) UI.getCurrent()).sessionInformation.getStrAccountingCompanyName();

    public OrdenCompraForm(Object selectedItem, String idOrdenCompra) {
        this.mainUI = UI.getCurrent();
        this.selectedItem = selectedItem;
        this.idOrdenCompra = idOrdenCompra;

        setWidth("95%");
        setHeight("90%");
        setResponsive(true);
        setModal(true);

        contentLayout = new VerticalLayout();
        contentLayout.setWidth("100%");
        contentLayout.setMargin(true);
        contentLayout.setSpacing(true);

        setCaption("Orden de compra");
        setClosable(true);
        setResizable(true);
        center();
        setStyleName("rcorners1");
        setContent(contentLayout);
        setCloseShortcut(com.vaadin.event.ShortcutAction.KeyCode.ESCAPE, null);
        setDraggable(true);

        HorizontalLayout titleLayout = new HorizontalLayout();
        titleLayout.setResponsive(true);
        titleLayout.setWidth("100%");

        if(idOrdenCompra.trim().isEmpty()) {
            setCaption(empresaId  + " " + empresaNombre + " NUEVA ORDEN DE COMPRA");
        }
        else {
            setCaption(empresaId  + " " + empresaNombre + " EDITAR ORDEN DE COMPRA : " + idOrdenCompra);
        }
        mainForm = new HorizontalLayout();
        mainForm.setWidth("100%");
        mainForm.setMargin(false);
        mainForm.setSpacing(true);

        contentLayout.addComponent(mainForm);

        crearComponents();

        if (!idOrdenCompra.trim().isEmpty()) {
            llenarDatos(idOrdenCompra);
            fillGrid("", "");
            if (usaDetalleCostos()) {
                singleUpload.setVisible(true);
                if (esEstimacion()) {
                    selectGrid();
                }
            } else {
                singleUpload.setVisible(false);
                selectGridCCOnly();
            }
            recalcularMontos();
        }
    }

    private void crearComponents() {

        leftLayout = new VerticalLayout();
//        leftLayout.setWidth("100%");
        leftLayout.setMargin(true);
        leftLayout.setSpacing(false);
        leftLayout.addStyleName("rcorners3");

        rightLayout = new VerticalLayout();
        rightLayout.setMargin(true);
        rightLayout.setSpacing(false);
        rightLayout.addStyleName("rcorners3");

        mainForm.addComponents(leftLayout,rightLayout);
        mainForm.setExpandRatio(leftLayout, 2);
        mainForm.setExpandRatio(rightLayout, 3);

        GridLayout gridLayout = new GridLayout(1,12);
        gridLayout.setMargin(new MarginInfo(false, false, false, false));
        gridLayout.setSpacing(false);
        gridLayout.addStyleName("rcorners4");
        gridLayout.setWidth("100%");

        leftLayout.addComponent(gridLayout);
        leftLayout.setComponentAlignment(gridLayout, Alignment.TOP_CENTER);
        leftLayout.setExpandRatio(gridLayout, 2);

        tipoOrdenCompraCbx = new ComboBox();
        tipoOrdenCompraCbx.setWidth("100%");
        tipoOrdenCompraCbx.setInputPrompt("<<Tipo orden de compra>>");
        tipoOrdenCompraCbx.setFilteringMode(FilteringMode.CONTAINS);
        tipoOrdenCompraCbx.addStyleName("combo-azul-bold");
        tipoOrdenCompraCbx.addValueChangeListener(event -> actualizarComponentesPorTipo());
        llenarComboTipoOrdenCompra();

        proveedorCbx = new ComboBox();
        proveedorCbx.setInputPrompt("<<Proveedor>>");
        proveedorCbx.setWidth("100%");
        proveedorCbx.setFilteringMode(FilteringMode.CONTAINS);
        proveedorCbx.addStyleName(ValoTheme.COMBOBOX_LARGE);
        proveedorCbx.addStyleName("combo-azul-bold");

        proveedorCbx.addValueChangeListener(new Property.ValueChangeListener() {
            @Override
            public void valueChange(Property.ValueChangeEvent event) {
                if (proveedorCbx.getValue() != null) {
                    if (idOrdenCompra.trim().isEmpty()) {
                        porcentajeAnticipo = Double.parseDouble((String)proveedorCbx.getContainerProperty(proveedorCbx.getValue(),"PorcentajeAnticipo").getValue());
                        porcentajeAnticipo = porcentajeAnticipo*100;
                        porcentajeAnticipoLbl.setValue(porcentajeAnticipo + "% Anticipo");
                        diasCretidoLbl.setValue(proveedorCbx.getContainerProperty(proveedorCbx.getValue(),"DiasCredito").getValue() + " Días crédito");
                        fillGrid("", "");
                    }
                    buscarAnticiposProveedor();
                    nombreChequeTxt.setValue(proveedorCbx.getItemCaption(proveedorCbx.getValue()));
                    singleUpload.setEnabled(true);
                } else if (idOrdenCompra.trim().isEmpty() && esCompraParcial()) {
                    fillGrid("", "");
                }
                recalcularMontos();
            }
        });
        proveedorCbx.addContainerProperty("PorcentajeAnticipo", String.class, "0.00");
        proveedorCbx.addContainerProperty("DiasCredito", String.class, "0");
        proveedorCbx.addContainerProperty("Regimen", String.class, "NORMAL");
        llenarComboProveedor();

        HorizontalLayout anticipoProveedorLayout = new HorizontalLayout();
        anticipoProveedorLayout.setWidth("100%");
        anticipoProveedorLayout.setDefaultComponentAlignment(Alignment.MIDDLE_LEFT);
        anticipoProveedorLayout.setSpacing(true);

        porcentajeAnticipoLbl = new Label("% Anticipo=0.00");

        anticipoPendienteTxt = new NumberField();
        anticipoPendienteTxt.setInputPrompt("<<Anticipo pendiente>>");
        anticipoPendienteTxt.setDescription("Anticipo pendiente");
        anticipoPendienteTxt.setGroupingUsed(true);
        anticipoPendienteTxt.setGroupingSeparator(',');
        anticipoPendienteTxt.setGroupingSize(3);
        anticipoPendienteTxt.setImmediate(true);
        anticipoPendienteTxt.setWidth("100%");
        anticipoPendienteTxt.setValue(0.00);
        anticipoPendienteTxt.setReadOnly(true);
        anticipoPendienteTxt.setDecimalSeparator('.');
        anticipoPendienteTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);

        diasCretidoLbl = new Label("Dias crédito : 0");
        diasCretidoLbl.setImmediate(true);
        diasCretidoLbl.setWidth("100%");

        anticipoProveedorLayout.addComponents(porcentajeAnticipoLbl, anticipoPendienteTxt, diasCretidoLbl);

        responsableTxt = new TextField();
        responsableTxt.setInputPrompt("<<Responsable>>");
        responsableTxt.setDescription("Responsable");
        responsableTxt.setWidth("100%");
        responsableTxt.setValue(((SopdiUI)UI.getCurrent()).sessionInformation.getStrUserFullName());
        responsableTxt.setResponsive(true);

        contactoObraCbx = new ComboBox();
        contactoObraCbx.setInputPrompt("<<Contacto en obra>>");
        contactoObraCbx.setDescription("Contacto en obra");
        contactoObraCbx.setWidth("100%");
        contactoObraCbx.setFilteringMode(FilteringMode.CONTAINS);
        contactoObraCbx.setNewItemsAllowed(false);
        contactoObraCbx.setNullSelectionAllowed(false);
        contactoObraCbx.setTextInputAllowed(false);
        llenarComboContactoObra();

        direccionTxt = new TextField();
        direccionTxt.setInputPrompt("<<Dirección de entrega>>");
        direccionTxt.setDescription("Dirección de entrega");
        direccionTxt.setWidth("100%");
        direccionTxt.setValue("");
        //       direccionTxt.setValue("Blv. Acatán 30-98 zona 16, Residencial Siena San Isidro"); //((SopdiUI)UI.getCurrent()).sessionInformation.getStrAccountingCompanyDirection();

        referenciaEtregaTxt = new TextField();
        referenciaEtregaTxt.setInputPrompt("<<Referencia de entrega>>");
        referenciaEtregaTxt.setDescription("Referencia de entrega");
        referenciaEtregaTxt.setWidth("100%");
        referenciaEtregaTxt.setValue("");

        cotizacionReferenciaTxt = new TextField();
        cotizacionReferenciaTxt.setInputPrompt("<<Cotización referencia>>");
        cotizacionReferenciaTxt.setDescription("Cotización referencia");
        cotizacionReferenciaTxt.setWidth("100%");
        cotizacionReferenciaTxt.setValue("");

        monedaCbx = new ComboBox();
        monedaCbx.setInputPrompt("<<Moneda>>");
        monedaCbx.addItem("QUETZALES");
        monedaCbx.addItem("DOLARES");
        monedaCbx.select("QUETZALES");
        monedaCbx.setWidth("100%");
        monedaCbx.addValueChangeListener(event -> {
            if (idOrdenCompra.trim().isEmpty() && esCompraParcial() && proveedorCbx.getValue() != null) {
                fillGrid("", "");
            }
        });

        montoTxt = new NumberField();
        montoTxt.setInputPrompt("<<Monto>>");
        montoTxt.setDescription("Monto");
        montoTxt.setGroupingUsed(true);
        montoTxt.setGroupingSeparator(',');
        montoTxt.setDecimalSeparator('.');
        montoTxt.setGroupingSize(3);
        montoTxt.setImmediate(true);
        montoTxt.setWidth("100%");
        montoTxt.setValue(0.00);
        montoTxt.setReadOnly(true);
        montoTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);
        montoTxt.addValueChangeListener( event -> {
            recalcularMontos();
        });

        baseImponibleTxt = new NumberField();
        baseImponibleTxt.setInputPrompt("<<Base imponible>>");
        baseImponibleTxt.setDescription("Base imponible");
        baseImponibleTxt.setGroupingUsed(true);
        baseImponibleTxt.setGroupingSeparator(',');
        baseImponibleTxt.setGroupingSize(3);
        baseImponibleTxt.setImmediate(true);
        baseImponibleTxt.setWidth("100%");
        baseImponibleTxt.setValue(0.00);
        baseImponibleTxt.setReadOnly(true);
        baseImponibleTxt.setDecimalSeparator('.');
        baseImponibleTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);

        ivaTxt = new NumberField();
        ivaTxt.setInputPrompt("<<IVA>>");
        ivaTxt.setDescription("IVA");
        ivaTxt.setGroupingUsed(true);
        ivaTxt.setGroupingSeparator(',');
        ivaTxt.setGroupingSize(3);
        ivaTxt.setImmediate(true);
        ivaTxt.setWidth("100%");
        ivaTxt.setValue(0.00);
        ivaTxt.setReadOnly(true);
        ivaTxt.setDecimalSeparator('.');
        ivaTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);

        retencionIsrTxt = new NumberField();
        retencionIsrTxt.setInputPrompt("<<ISR>>");
        retencionIsrTxt.setDescription("ISR");
        retencionIsrTxt.setGroupingUsed(true);
        retencionIsrTxt.setGroupingSeparator(',');
        retencionIsrTxt.setGroupingSize(3);
        retencionIsrTxt.setImmediate(true);
        retencionIsrTxt.setWidth("100%");
        retencionIsrTxt.setValue(0.00);
        retencionIsrTxt.setReadOnly(true);
        retencionIsrTxt.setDecimalSeparator('.');
        retencionIsrTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);

        HorizontalLayout labelsLayout = new HorizontalLayout();
        labelsLayout.setWidth("100%");
        labelsLayout.setSpacing(true);
        labelsLayout.setMargin(false);
        labelsLayout.setDefaultComponentAlignment(Alignment.MIDDLE_LEFT);

        labelsLayout.addComponents(new Label("Monto"), new Label("Base imponible"), new Label("ISR"));

        HorizontalLayout montosLayout = new HorizontalLayout();
        montosLayout.setWidth("100%");
        montosLayout.setSpacing(true);
        montosLayout.setMargin(false);
        montosLayout.setDefaultComponentAlignment(Alignment.MIDDLE_LEFT);

//        montosLayout.addComponents(montoTxt, baseImponibleTxt, ivaTxt, retencionIsrTxt);
        montosLayout.addComponents(montoTxt, baseImponibleTxt, retencionIsrTxt);
        montosLayout.setExpandRatio(montoTxt, 1);
        montosLayout.setExpandRatio(baseImponibleTxt, 1);
//        montosLayout.setExpandRatio(ivaTxt, 1);
        montosLayout.setExpandRatio(retencionIsrTxt, 1);

        HorizontalLayout labels2Layout = new HorizontalLayout();
        labels2Layout.setWidth("100%");
        labels2Layout.setSpacing(true);
        labels2Layout.setMargin(false);
        labels2Layout.setDefaultComponentAlignment(Alignment.MIDDLE_CENTER);

        labels2Layout.addComponents(new Label("Anticipo"),  new Label("% Tolerancia desviación"));

        HorizontalLayout montos2Layout = new HorizontalLayout();
        montos2Layout.setWidth("100%");
        montos2Layout.setSpacing(true);
        montos2Layout.setMargin(false);
        montos2Layout.setDefaultComponentAlignment(Alignment.MIDDLE_CENTER);

        anticipoTxt = new NumberField();
        anticipoTxt.setInputPrompt("<<Anticipo>>");
        anticipoTxt.setDescription("Anticipo");
        anticipoTxt.setGroupingUsed(true);
        anticipoTxt.setGroupingSeparator(',');
        anticipoTxt.setGroupingSize(3);
        anticipoTxt.setImmediate(true);
        anticipoTxt.setWidth("100%");
        anticipoTxt.setValue(0.00);
        //anticipoTxt.setReadOnly(true);
        anticipoTxt.setDecimalSeparator('.');
        anticipoTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_RIGHT);

        Label porcentajeToleranciaLbl = new Label("% Tolerancia");
        porcentajeToleranciaLbl.setWidth("100%");
        porcentajeToleranciaLbl.setImmediate(true);
        porcentajeToleranciaLbl.setDescription("Porcentaje tolerancia desviación");
        porcentajeToleranciaTxt = new NumberField();
        porcentajeToleranciaTxt.setInputPrompt("<<Porcentaje tolerancia desviación>>");
        porcentajeToleranciaTxt.setDescription("Porcentaje tolerancia desviación");
        porcentajeToleranciaTxt.setDecimalSeparator('.');
        porcentajeToleranciaTxt.setImmediate(true);
        porcentajeToleranciaTxt.setValue(0.00);
        porcentajeToleranciaTxt.setWidth("100%");
        porcentajeToleranciaTxt.addStyleName(ValoTheme.TEXTFIELD_ALIGN_CENTER);

//        montos2Layout.addComponents(anticipoTxt, porcentajeToleranciaLbl, porcentajeToleranciaTxt);
        montos2Layout.addComponents(anticipoTxt, porcentajeToleranciaTxt);
        montos2Layout.setExpandRatio(anticipoTxt, 1);
        montos2Layout.setExpandRatio(porcentajeToleranciaTxt, 1);

        nombreChequeTxt = new TextField();
        nombreChequeTxt.setDescription("Nombre cheque");
        nombreChequeTxt.setInputPrompt("<<Nombre en cheque>>");
        nombreChequeTxt.setWidth("100%");
        nombreChequeTxt.setValue("");

        cuentaContableCbx = new ComboBox();
        cuentaContableCbx.setInputPrompt("<<Cuenta Contable>>");
        cuentaContableCbx.setDescription("Cuenta Contable");
        cuentaContableCbx.setWidth("100%");
        cuentaContableCbx.setFilteringMode(FilteringMode.CONTAINS);
        cuentaContableCbx.setInvalidAllowed(false);
        cuentaContableCbx.setNewItemsAllowed(false);

        llenarComboCuentaContable();

        razonTxt = new TextField();
        razonTxt.setInputPrompt("<<Razón>>");
        razonTxt.setDescription("Razon");
        razonTxt.setWidth("100%");
        razonTxt.setValue("");

        gridLayout.addComponent(tipoOrdenCompraCbx);
        gridLayout.addComponent(proveedorCbx);
        gridLayout.addComponents(anticipoProveedorLayout);
        gridLayout.addComponent(responsableTxt);
        gridLayout.addComponent(contactoObraCbx);
        gridLayout.addComponents(monedaCbx);
        gridLayout.addComponents(labelsLayout);
        gridLayout.addComponents(montosLayout);
        gridLayout.addComponents(labels2Layout);
        gridLayout.addComponents(montos2Layout);
        gridLayout.addComponents(nombreChequeTxt);
        gridLayout.addComponents(direccionTxt);
        gridLayout.addComponents(referenciaEtregaTxt);
        gridLayout.addComponents(cotizacionReferenciaTxt);
        gridLayout.addComponents(cuentaContableCbx);
        gridLayout.addComponents(razonTxt);

        idccContainer.addContainerProperty(ID_PROPERTY, String.class, null);
        idccContainer.addContainerProperty(IDCC_PROPERTY, String.class, "");
        idccContainer.addContainerProperty(IDEX_PROPERTY, String.class, "");
        idccContainer.addContainerProperty(DESCRIPCION_PROPERTY, String.class, "");
        idccContainer.addContainerProperty(CUENTA_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(DESCRIPCION_CUENTA_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(PROJECT_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(AREA_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(CANTIDAD_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(PRECIO_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(TOTAL_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(UNIDADES_PENDIENTES_PROPERTY, String.class, "");
        idccContainer.addContainerProperty(IMPORTE_PENDIENTE_PROPERTY, String.class, "");
        idccContainer.addContainerProperty(TOTALSF_PROPERTY, String.class, "0");
        idccContainer.addContainerProperty(VER_PLU_PROPERTY, String.class, "Ver PLUs");

        idccGrid = new Grid("LISTADO CENTROS DE COSTO Y SUS IDEX DISPONIBLES", idccContainer);
        idccGrid.setWidth("100%");
        idccGrid.setDescription("Seleccione uno o varios registros.");
        idccGrid.setHeightMode(HeightMode.ROW);
        idccGrid.setHeightByRows(10);
        idccGrid.setImmediate(true);
        idccGrid.setSelectionMode(Grid.SelectionMode.MULTI);
        idccGrid.getColumn(ID_PROPERTY).setHidden(true).setHidable(true);
        idccGrid.getColumn(TOTALSF_PROPERTY).setHidden(true).setHidable(true);
        idccGrid.getColumn(IDCC_PROPERTY).setExpandRatio(1);
        idccGrid.getColumn(IDEX_PROPERTY).setExpandRatio(1);
        idccGrid.getColumn(TOTAL_PROPERTY).setExpandRatio(2);
        idccGrid.getColumn(DESCRIPCION_PROPERTY).setExpandRatio(3);
        idccGrid.getColumn(CUENTA_PROPERTY).setExpandRatio(1).setHidden(true).setHidable(true);
        idccGrid.getColumn(DESCRIPCION_CUENTA_PROPERTY).setExpandRatio(3).setHidden(true).setHidable(true);
        idccGrid.getColumn(AREA_PROPERTY).setExpandRatio(1).setHidden(true).setHidable(true);
        idccGrid.getColumn(CANTIDAD_PROPERTY).setExpandRatio(1).setHidden(true).setHidable(true);
        idccGrid.getColumn(PRECIO_PROPERTY).setExpandRatio(1).setHidden(true).setHidable(true);
        // El lápiz identifica las únicas columnas que el editor de compra parcial permite modificar.
        idccGrid.getDefaultHeaderRow().getCell(CANTIDAD_PROPERTY).setHtml(FontAwesome.PENCIL.getHtml() + " Cantidad");
        idccGrid.getDefaultHeaderRow().getCell(PRECIO_PROPERTY).setHtml(FontAwesome.PENCIL.getHtml() + " Precio");
        idccGrid.getColumn(VER_PLU_PROPERTY).setExpandRatio(1).setHidden(true).setHidable(true);
        idccGrid.getColumn(UNIDADES_PENDIENTES_PROPERTY).setMinimumWidth(150).setHidden(true);
        idccGrid.getColumn(IMPORTE_PENDIENTE_PROPERTY).setMinimumWidth(145).setHidden(true);
        configurarEditorCompraParcial();

        idccGrid.setCellStyleGenerator((Grid.CellReference cellReference) -> {
            if (TOTAL_PROPERTY.equals(cellReference.getPropertyId())
                    || IMPORTE_PENDIENTE_PROPERTY.equals(cellReference.getPropertyId())
                    || UNIDADES_PENDIENTES_PROPERTY.equals(cellReference.getPropertyId())) {
                return "rightalign";
            } else {
                return null;
            }
        });
        idccGrid.setRowStyleGenerator((Grid.RowReference row) ->
                esCompraParcial() && tieneNegativos(row.getItem()) ? "red" : null);
        idccGrid.setCellDescriptionGenerator((Grid.CellReference cellReference) ->
                IMPORTE_PENDIENTE_PROPERTY.equals(cellReference.getPropertyId())
                        || UNIDADES_PENDIENTES_PROPERTY.equals(cellReference.getPropertyId())
                        ? avisoSaldoCompartido.get(cellReference.getItemId()) : null);
        idccGrid.getColumn(VER_PLU_PROPERTY).setRenderer(new ButtonRenderer(e
                -> {
            if(!idOrdenCompra.isEmpty()) {
                Item item = idccGrid.getContainerDataSource().getItem(e.getItemId());
                OrdenCompraPluProveedorForm ordenCompraPluProveedorForm = new OrdenCompraPluProveedorForm(
                        idOrdenCompra,
                        item.getItemProperty(CUENTA_PROPERTY).getValue().toString(),
                        item.getItemProperty(AREA_PROPERTY).getValue().toString(),
                        proveedorCbx.getValue().toString(),
                        item.getItemProperty(IDCC_PROPERTY).getValue().toString(),
                        item.getItemProperty(IDEX_PROPERTY).getValue().toString(),
                        item.getItemProperty(PROJECT_PROPERTY).getValue().toString()
                );
                UI.getCurrent().addWindow(ordenCompraPluProveedorForm);
                ordenCompraPluProveedorForm.center();
            }
            else {
                Notification notif = new Notification("Atención",
                        "Debe guardar la orden de compra primero para poder agregar PLUs. Luego al Editar la orden de compra podrá agregar los PLUs que desee.",
                        Notification.Type.WARNING_MESSAGE);
                notif.setDelayMsec(4000);
                notif.setPosition(Position.TOP_CENTER);
                notif.show(Page.getCurrent());
            }
        }));

        idccGrid.addSelectionListener((SelectionEvent.SelectionListener) event -> {
            if (esCompraParcial()) {
                actualizarMontoCompraParcial();
                return;
            }
            // iterar por todos los items, verificar si están seleccionados y sumar totales
//            anticipoTxt.setReadOnly(!anticipoTxt.isReadOnly());
            montoTxt.setReadOnly(!montoTxt.isReadOnly());
            montoTxt.setValue(0.00);
            anticipoTxt.setValue(0.00);
            for (Object gridItem : idccGrid.getContainerDataSource().getItemIds()) {
                if (idccGrid.isSelected(gridItem)) {

                    montoTxt.setValue(
                            Double.parseDouble(
                                    new DecimalFormat(
                                            "#######.##").format(
                                            (montoTxt.getDoubleValueDoNotThrow() + Double.parseDouble(String.valueOf(idccContainer.getContainerProperty(gridItem, TOTALSF_PROPERTY).getValue()))))));
                }
            }//end for
            if (usaDetalleCostos()) {
                montoTxt.setReadOnly(!montoTxt.isReadOnly());
                if(porcentajeAnticipo > 0) {
                    anticipoTxt.setValue(Double.parseDouble(new DecimalFormat("#######.##").format((montoTxt.getDoubleValueDoNotThrow() * (porcentajeAnticipo / 100)))));
                }
//                anticipoTxt.setReadOnly(!anticipoTxt.isReadOnly());
                footerRow.getCell(TOTAL_PROPERTY).setText(numberFormat.format(montoTxt.getDoubleValueDoNotThrow()));
            }
            else {
                montoTxt.setReadOnly(false);
                anticipoTxt.setReadOnly(false);
            }
        });
        //filtros
        Grid.HeaderRow filterRow = idccGrid.appendHeaderRow();
        Grid.HeaderCell cell = filterRow.getCell(IDCC_PROPERTY);
        TextField filterField = new TextField();
        filterField.addStyleName(ValoTheme.TEXTFIELD_TINY);

        filterField.setInputPrompt("Filtrar por IDCC");
        filterField.setColumns(5);

        filterField.addTextChangeListener(change -> {
                    idccContainer.removeContainerFilters(IDCC_PROPERTY);

                    // (Re)create the filter if necessary
                    if (!change.getText().isEmpty()) {
                        idccContainer.addContainerFilter(
                                new SimpleStringFilter(IDCC_PROPERTY,
                                        change.getText(), true, false));
                    }
//                    setTotal();
                }
        );
        cell.setComponent(filterField);

        Grid.HeaderCell cell2 = filterRow.getCell(IDEX_PROPERTY);
        TextField filterField2 = new TextField();
        filterField2.addStyleName(ValoTheme.TEXTFIELD_TINY);
        filterField2.setInputPrompt("Filtrar por IDEX");
        filterField2.setColumns(5);

        filterField2.addTextChangeListener(change -> {
                    idccContainer.removeContainerFilters(IDEX_PROPERTY);
                    if (!change.getText().isEmpty()) {
                        idccContainer.addContainerFilter(
                                new SimpleStringFilter(IDEX_PROPERTY,
                                        change.getText(), true, false));
                    }
//                    setTotal();
                }
        );
        cell2.setComponent(filterField2);

        footerRow = idccGrid.appendFooterRow();
        footerRow.getCell(DESCRIPCION_PROPERTY).setText("Total");
        footerRow.getCell(TOTAL_PROPERTY).setText("0.00");

        salirBtn = new Button("Salir");
        salirBtn.addStyleName(ValoTheme.BUTTON_BORDERLESS);
        salirBtn.addStyleName("{font:color=red}");
        salirBtn.setIcon(FontAwesome.ARROW_LEFT);
        salirBtn.addClickListener(new Button.ClickListener() {
            @Override
            public void buttonClick(Button.ClickEvent event) {
                close();
            }
        });

        guardarBtn = new Button("Guardar");
        guardarBtn.setIcon(FontAwesome.SAVE);
        guardarBtn.addClickListener(new Button.ClickListener() {
            @Override
            public void buttonClick(Button.ClickEvent event) {
                advertirNegativosYGuardar();
            }
        });

        UploadFinishedHandler handler;
        handler = (InputStream stream, String fileName, String mimeType, long length) -> {
            File targetFile;

            try {

                System.out.println("\nfileName=" + fileName);
                System.out.println("length=" + stream.available());
                System.out.println("mimeType=" + mimeType);

                byte[] buffer = new byte[stream.available()];
                stream.read(buffer);
                String filePath = VaadinService.getCurrent()
                        .getBaseDirectory().getAbsolutePath() + "/projectfiles/" + ((SopdiUI) mainUI).sessionInformation.getStrCompanyId() + "/";

                new File(filePath).mkdirs();

                fileName = filePath + fileName;
                targetFile = new File(fileName);
                OutputStream outStream = new FileOutputStream(targetFile);
                outStream.write(buffer);
                outStream.close();
                stream.close();

                System.out.println("\ntargetFile = " + fileName);

                cargarArchivo(targetFile);

                planillaFile = targetFile;

                //   cargarBtn.setEnabled(true);
            } catch (java.io.IOException fIoEx) {
                fIoEx.printStackTrace();
                Notification.show("Error al cargar el archivo Excel IDEXs!", Notification.Type.ERROR_MESSAGE);
            }
        };

        UploadStateWindow window = new UploadStateWindow();

        singleUpload = new MultiFileUpload(handler, window, false);
        singleUpload.setIcon(FontAwesome.UPLOAD);
        singleUpload.setImmediate(true);
        singleUpload.getSmartUpload().setUploadButtonCaptions("Cargar archivo (Excel xlsx)", "");
        singleUpload.setEnabled(false);
        singleUpload.setVisible("1".equals(String.valueOf(tipoOrdenCompraCbx.getValue())));

        JavaScript.getCurrent().execute("document.getElementsByClassName('gwt-FileUpload')[0].setAttribute('accept', '.xlx')");
        JavaScript.getCurrent().execute("document.getElementsByClassName('gwt-FileUpload')[0].setAttribute('accept', '.xlsx')");

        List<String> acceptedMimeTypes = new ArrayList();
//        acceptedMimeTypes.add("application/octet-stream");
        acceptedMimeTypes.add("application/ovnd.ms-excel");
        acceptedMimeTypes.add("application/msexcel");
        acceptedMimeTypes.add("application/x-msexcel");
        acceptedMimeTypes.add("application/x-ms-excel");
        acceptedMimeTypes.add("application/x-excel");
        acceptedMimeTypes.add("application/x-dos_ms_excel");
        acceptedMimeTypes.add("application/xls");
        acceptedMimeTypes.add("application/x-xls");
        //       singleUpload.setAcceptedMimeTypes(acceptedMimeTypes);

        Button printBtn = new Button("Imprimir OC");
        printBtn.setIcon(FontAwesome.PRINT);
        printBtn.setDescription("Imprimir Orden de Compra.");
        printBtn.addClickListener((Button.ClickListener) event -> {
            if (idOrdenCompra == null || idOrdenCompra.trim().isEmpty()) {
                Notification.show("Debe guardar la orden de compra antes de imprimirla.", Notification.Type.WARNING_MESSAGE);
                return;
            }
            queryString = " SELECT * ";
            queryString += " FROM orden_compra";
            queryString += " INNER JOIN tipo_orden_compra ON orden_compra.IdTipoOrdenCompra = tipo_orden_compra.Id";
            queryString += " INNER JOIN proveedor_empresa ON orden_compra.IdProveedor = proveedor_empresa.IdProveedor";
            queryString += " WHERE orden_compra.Id = " + idOrdenCompra;
            queryString += " AND proveedor_empresa.IdEmpresa = " + empresaId;

            try {
                stQuery2 = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
                rsRecords2 = stQuery2.executeQuery(queryString);

                if (rsRecords2.next()) { //  encontrado
                    String tipoGuardado = rsRecords2.getString("orden_compra.IdTipoOrdenCompra");
                    if (TipoOrdenCompra.usaDetalleCostos(tipoGuardado)) {
                        OrdenCompraEstimacionPDF pdfOrdenCompra =
                                new OrdenCompraEstimacionPDF(
                                        rsRecords2.getString("orden_compra.Id"),
                                        tipoGuardado,
                                        rsRecords2.getString("tipo_orden_compra.Descripcion"),
                                        rsRecords2.getString("proveedor_empresa.IdProveedor") + " " + rsRecords2.getString("proveedor_empresa.Nombre"),
                                        rsRecords2.getDouble("orden_compra.Anticipo")
                                );
                        UI.getCurrent().addWindow(pdfOrdenCompra);
                        pdfOrdenCompra.center();
                    } else { //eventual, recurrente
                        OrdenCompraPDF pdfOrdenCompra =
                                new OrdenCompraPDF(
                                        rsRecords2.getString("Id"),
                                        tipoGuardado,
                                        rsRecords2.getString("tipo_orden_compra.Descripcion"),
                                        rsRecords2.getString("proveedor_empresa.IdProveedor") + " " + rsRecords2.getString("proveedor_empresa.Nombre"),
                                        rsRecords2.getDouble("orden_compra.Anticipo")
                                );
                        UI.getCurrent().addWindow(pdfOrdenCompra);
                        pdfOrdenCompra.center();
                    }

                }
            } catch (Exception ex) {
                System.out.println("Error al listar tablea orden compra detalle:" + ex);
                ex.printStackTrace();
            }
        });

        Button delBtn = new Button("Eliminar orden");
        delBtn.setIcon(FontAwesome.TRASH);
        delBtn.addStyleName(ValoTheme.BUTTON_DANGER);
        delBtn.setDescription("Eliminar Orden.");
        delBtn.addClickListener((Button.ClickListener) event -> ConfirmDialog.show(UI.getCurrent(), "Confirme:", "Está seguro de Eliminar esta orden de compra?",
                "SI", "NO", new ConfirmDialog.Listener() {

                    public void onClose(ConfirmDialog dialog) {
                        if (dialog.isConfirmed()) {

                            if(!codigoCc.trim().isEmpty()){
                                Notification.show("No se puede eliminar esta orden de compra, ya que tiene un anticipo asociado.", Notification.Type.WARNING_MESSAGE);
                                return;
                            }
                            if(!documento.trim().isEmpty()){
                                Notification.show("No se puede eliminar esta orden de compra, ya que tiene un DOCUMENTO asociado.", Notification.Type.WARNING_MESSAGE);
                                return;
                            }

                            try {
                                OrdenCompraDetallePlu.eliminarOrdenCompra(
                                        ((SopdiUI) mainUI).databaseProvider.getCurrentConnection(), idOrdenCompra);

                                ((OrdenCompraView)UI.getCurrent().getNavigator().getCurrentView()).ordenCompraContainer.removeItem(selectedItem);

                                Notification notif = new Notification("Registro eliminado exitosamente!.", Notification.Type.TRAY_NOTIFICATION);
                                notif.setDelayMsec(1500);
                                notif.setPosition(Position.MIDDLE_CENTER);
                                notif.setIcon(FontAwesome.CHECK);
                                notif.show(Page.getCurrent());

                            } catch (Exception e) {
                                System.out.println("Error el intentar eliminar registro");
                                e.printStackTrace();
                            }
                        } else {
                            Notification.show("Operación cacelada!", Notification.Type.WARNING_MESSAGE);
                        }
                        close();
                    }
                }));

        buttonsLayout.setWidth("100%");
        buttonsLayout.setSpacing(true);
        buttonsLayout.setMargin(false);

        buttonsLayout.addComponents(salirBtn, singleUpload, printBtn, guardarBtn, delBtn);
        buttonsLayout.setComponentAlignment(salirBtn, Alignment.BOTTOM_LEFT);
        buttonsLayout.setComponentAlignment(singleUpload, Alignment.BOTTOM_CENTER);
        buttonsLayout.setComponentAlignment(printBtn, Alignment.BOTTOM_CENTER);
        buttonsLayout.setComponentAlignment(guardarBtn, Alignment.BOTTOM_CENTER);
        buttonsLayout.setComponentAlignment(delBtn, Alignment.BOTTOM_RIGHT);

        singleUpload.setVisible(esEstimacion());

        rightLayout.addComponent(idccGrid);
        rightLayout.setComponentAlignment(idccGrid, Alignment.TOP_CENTER);
        rightLayout.setExpandRatio(idccGrid, 1);

        contentLayout.addComponent(buttonsLayout);
        contentLayout.setComponentAlignment(buttonsLayout, Alignment.BOTTOM_CENTER);
        addCloseListener(event -> cerrarProgresoCargaGrid());
    }

    private boolean esEstimacion() {
        return TipoOrdenCompra.ESTIMACION.coincide(tipoOrdenCompraCbx.getValue());
    }

    private boolean esCompraParcial() {
        return TipoOrdenCompra.COMPRA_PARCIAL.coincide(tipoOrdenCompraCbx.getValue());
    }

    private boolean usaDetalleCostos() {
        return TipoOrdenCompra.usaDetalleCostos(tipoOrdenCompraCbx.getValue());
    }

    /** Advierte, sin bloquear, cuando algún renglón seleccionado tiene pendiente o cantidad negativa. */
    private void advertirNegativosYGuardar() {
        // Con el editor abierto, guardarOrdenCompra() pide confirmar la edición primero.
        if (esCompraParcial() && !idccGrid.isEditorActive()) {
            long negativos = idccGrid.getSelectedRows().stream()
                    .filter(itemId -> tieneNegativos(idccContainer.getRenglonSinFiltro(itemId)))
                    .count();
            if (negativos > 0) {
                ConfirmDialog.show(UI.getCurrent(), "Confirme:",
                        negativos + " renglón(es) seleccionado(s) tienen unidades pendientes, importe pendiente"
                                + " o cantidad en negativo. ¿Desea guardar la orden de todos modos?",
                        "SI", "NO", dialog -> {
                            if (dialog.isConfirmed()) {
                                guardarOrdenCompra();
                            }
                        });
                return;
            }
        }
        guardarOrdenCompra();
    }

    private static boolean tieneNegativos(Item item) {
        return item != null && (esNegativo(item.getItemProperty(UNIDADES_PENDIENTES_PROPERTY).getValue())
                || esNegativo(item.getItemProperty(IMPORTE_PENDIENTE_PROPERTY).getValue())
                || esNegativo(item.getItemProperty(CANTIDAD_PROPERTY).getValue()));
    }

    // Las columnas guardan texto con formato ("Q-5.00", "1,234.50", "No disponible"): se conserva solo el número.
    private static boolean esNegativo(Object valor) {
        String numero = valor == null ? "" : valor.toString().replaceAll("[^0-9.-]", "");
        if (numero.isEmpty() || "-".equals(numero)) {
            return false;
        }
        try {
            return new BigDecimal(numero).signum() < 0;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private void actualizarComponentesPorTipo() {
        Object idTipo = tipoOrdenCompraCbx.getValue();
        if (idTipo == null) {
            return;
        }

        if (idccGrid != null) {
            boolean eraCompraParcial = !idccGrid.getColumn(IMPORTE_PENDIENTE_PROPERTY).isHidden();
            boolean compraParcial = esCompraParcial();
            idccGrid.cancelEditor();
            for (String propiedad : new String[]{CUENTA_PROPERTY, DESCRIPCION_CUENTA_PROPERTY, AREA_PROPERTY,
                    CANTIDAD_PROPERTY, PRECIO_PROPERTY, UNIDADES_PENDIENTES_PROPERTY, IMPORTE_PENDIENTE_PROPERTY,
                    VER_PLU_PROPERTY}) {
                idccGrid.getColumn(propiedad).setHidden(!compraParcial);
            }
            idccGrid.setEditorEnabled(compraParcial);

            if (TipoOrdenCompra.CONSTRUCTORA.coincide(idTipo)) {
                Notification.show("No disponible en esta versión.", Notification.Type.WARNING_MESSAGE);
                return;
            }
            if (usaDetalleCostos() || TipoOrdenCompra.EVENTUAL.coincide(idTipo)
                    || TipoOrdenCompra.RECURRENTE.coincide(idTipo)) {
                idccGrid.setSelectionMode(Grid.SelectionMode.MULTI);
            }
            if (idOrdenCompra.trim().isEmpty() && proveedorCbx.getValue() != null
                    && (eraCompraParcial || compraParcial)) {
                fillGrid("", "");
            }
        }
        if (singleUpload != null) {
            singleUpload.setVisible(esEstimacion());
        }
    }

    /** Habilita cantidad y precio. El importe de la orden se deriva de ambos valores. */
    private void configurarEditorCompraParcial() {
        for (Grid.Column column : idccGrid.getColumns()) {
            column.setEditable(CANTIDAD_PROPERTY.equals(column.getPropertyId())
                    || PRECIO_PROPERTY.equals(column.getPropertyId()));
        }
        // "Aceptar" solo confirma el renglón; la orden se guarda con el botón Guardar.
        idccGrid.setEditorSaveCaption("Aceptar");
        idccGrid.setEditorCancelCaption("Cancelar");
        idccGrid.getEditorFieldGroup().addCommitHandler(new FieldGroup.CommitHandler() {
            private boolean cifrasModificadas;

            @Override
            public void preCommit(FieldGroup.CommitEvent event) throws FieldGroup.CommitException {
                FieldGroup editor = event.getFieldBinder();
                Item item = editor.getItemDataSource();
                try {
                    BigDecimal cantidad = decimalDetalle(editor.getField(CANTIDAD_PROPERTY).getValue());
                    BigDecimal precio = decimalDetalle(editor.getField(PRECIO_PROPERTY).getValue());
                    if (cantidad == null || precio == null) {
                        throw new NumberFormatException();
                    }
                    // Si los valores son los mismos, se conserva el total que se guardó en la orden.
                    cifrasModificadas = !mismoDecimal(cantidad, item, CANTIDAD_PROPERTY)
                            || !mismoDecimal(precio, item, PRECIO_PROPERTY);
                } catch (NumberFormatException ex) {
                    throw new FieldGroup.CommitException("Ingrese una cantidad y un precio válidos.");
                }
            }

            @Override
            public void postCommit(FieldGroup.CommitEvent event) {
                if (cifrasModificadas) {
                    Item item = event.getFieldBinder().getItemDataSource();
                    BigDecimal cantidad = decimalDetalle(item.getItemProperty(CANTIDAD_PROPERTY).getValue());
                    BigDecimal precio = decimalDetalle(item.getItemProperty(PRECIO_PROPERTY).getValue());
                    BigDecimal total = cantidad.multiply(precio).setScale(2, RoundingMode.HALF_UP);
                    item.getItemProperty(TOTAL_PROPERTY).setValue(total.toPlainString());
                    item.getItemProperty(TOTALSF_PROPERTY).setValue(total.toPlainString());
                    actualizarMontoCompraParcial();
                }
            }
        });
    }

    private static BigDecimal decimalDetalle(Object valor) {
        return valor == null || valor.toString().trim().isEmpty()
                ? null : new BigDecimal(valor.toString().trim().replace(",", ""));
    }

    private static boolean mismoDecimal(BigDecimal valor, Item item, String propiedad) {
        BigDecimal anterior = decimalDetalle(item.getItemProperty(propiedad).getValue());
        return anterior != null && anterior.compareTo(valor) == 0;
    }

    /** Suma el importe de esta orden usando todos los renglones seleccionados. */
    private void actualizarMontoCompraParcial() {
        BigDecimal total = BigDecimal.ZERO;
        for (Object itemId : idccGrid.getSelectedRows()) {
            Item item = idccContainer.getRenglonSinFiltro(itemId);
            BigDecimal valor = decimalDetalle(item.getItemProperty(TOTALSF_PROPERTY).getValue());
            if (valor != null) {
                total = total.add(valor);
            }
        }
        total = total.setScale(2, RoundingMode.HALF_UP);
        montoTxt.setReadOnly(false);
        montoTxt.setValue(total.doubleValue());
        montoTxt.setReadOnly(true);
        footerRow.getCell(TOTAL_PROPERTY).setText(numberFormat.format(total));
    }

    private static final class ContenedorDetalle extends IndexedContainer {
        // Un renglón seleccionado debe seguir disponible para el total y el guardado aunque el filtro lo oculte.
        Item getRenglonSinFiltro(Object itemId) {
            return getUnfilteredItem(itemId);
        }
    }

    private void recalcularMontos() {
        anticipoTxt.setReadOnly(false);
        if(porcentajeAnticipo > 0) {
            anticipoTxt.setValue(Double.parseDouble(new DecimalFormat("#######.##").format((montoTxt.getDoubleValueDoNotThrow() * (porcentajeAnticipo / 100)))));
        }
        retencionIsrTxt.setReadOnly(false);
        retencionIsrTxt.setValue(0.0);
        retencionIsrTxt.setReadOnly(true);

        diferencia = 0;
        retencionIsr = 0;

        double porcentajeIva = ((SopdiUI)mainUI).sessionInformation.getDblPorcentajeIva()/100;

        //calcular base imponible, iva y retencion isr si aplica
        baseImponibleTxt.setReadOnly(false);
        baseImponibleTxt.setValue(Double.parseDouble(new DecimalFormat("#######.##").format((montoTxt.getDoubleValueDoNotThrow() / (1+porcentajeIva)))));
        baseImponibleTxt.setReadOnly(true);

        baseImponible = baseImponibleTxt.getDoubleValueDoNotThrow();

        ivaTxt.setReadOnly(false);
        ivaTxt.setValue(Double.parseDouble(new DecimalFormat("#######.##").format((baseImponibleTxt.getDoubleValueDoNotThrow() * porcentajeIva))));
        ivaTxt.setReadOnly(true);

        if( proveedorCbx.getValue() == null ) {
            return;
        }

        if (proveedorCbx.getItem(proveedorCbx.getValue()).getItemProperty("Regimen").getValue().toString().equals("SUJETO A RETENCION ISR")) {
            if (baseImponibleTxt.getDoubleValueDoNotThrow() <= ((SopdiUI)mainUI).sessionInformation.getDblMontoMaximoBaseIsrPrimerPorcentaje()) {
                retencionIsr = baseImponible * ((SopdiUI)mainUI).sessionInformation.getDblPrimerPorcentajeIsr()/100;
            } else {
                diferencia = baseImponible - ((SopdiUI)mainUI).sessionInformation.getDblMontoMaximoBaseIsrPrimerPorcentaje();
                retencionIsr = (((SopdiUI)mainUI).sessionInformation.getDblMontoMaximoBaseIsrPrimerPorcentaje() * ((SopdiUI)mainUI).sessionInformation.getDblPrimerPorcentajeIsr()/100) + (diferencia * ((SopdiUI)mainUI).sessionInformation.getDblSegundoPorcentajeIsr()/100);
            }
            // Redondear a 2 decimales con HALF_UP (consistente con el resto de la clase) para evitar diferencias de 0.01
            retencionIsr = redondear(retencionIsr);
            retencionIsrTxt.setReadOnly(false);
            retencionIsrTxt.setValue(retencionIsr);
            retencionIsrTxt.setReadOnly(true);

            anticipoTxt.setValue(redondear((montoTxt.getDoubleValueDoNotThrow() - retencionIsr) * (porcentajeAnticipo / 100)));
        }
    }

    /**
     * Redondea a 2 decimales usando HALF_UP, criterio consistente con el resto
     * de los montos de la clase (BigDecimal HALF_UP) y con lo esperado en el ISR.
     */
    private double redondear(double valor) {
        return new BigDecimal(Double.toString(valor)).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private void setTotal() {

        BigDecimal total = new BigDecimal(0).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalQ = new BigDecimal(0).setScale(2, RoundingMode.HALF_UP);

        for (Object rid : idccGrid.getContainerDataSource()
                .getItemIds()) {
            if (rid == null) {
                return;
            }
            if (idccContainer.getContainerProperty(rid, TOTALSF_PROPERTY).getValue() == null) {
                return;
            }
            if(!idccGrid.isSelected(rid)) {
                return;
            }
            total = total.add(new BigDecimal(
                    Double.parseDouble(
                            String.valueOf(idccContainer.getContainerProperty(rid, TOTALSF_PROPERTY).getValue())
                    )));
        }
        footerRow.getCell(TOTAL_PROPERTY).setText(numberFormat.format(total));
    }

    private void llenarComboContactoObra() {
        queryString = " SELECT * ";
        queryString += " FROM proveedor_empresa";
        queryString += " WHERE Inhabilitado = 0 AND EsContactoObra = 1 ";
        queryString += " AND IdEmpresa = " + empresaId;

        try {
            stQuery = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            contactoObraCbx.addItem("0");
            contactoObraCbx.setItemCaption("0", "NO APLICA");

            if (rsRecords.next()) { //  encontrado
                do {
                    contactoObraCbx.addItem(rsRecords.getString("IdProveedor"));
                    contactoObraCbx.setItemCaption(rsRecords.getString("IdProveedor"), rsRecords.getString("Nombre") + " TEL: " + rsRecords.getString("Telefono") );
                } while (rsRecords.next());
            }
            contactoObraCbx.setValue("0");

        } catch (Exception ex1) {
            System.out.println("Error al listar proveedores: " + ex1.getMessage());
            ex1.printStackTrace();
        }
    }

    private void llenarComboTipoOrdenCompra() {
        queryString = " SELECT * ";
        queryString += " FROM tipo_orden_compra";
        queryString += " WHERE Id IN (Select IdTipoOrdenDeCompra FROM usuario_permisos_tipo_orden_compra WHERE IdUSuario = " + ((SopdiUI)UI.getCurrent()).sessionInformation.getStrUserId() + ")";

        try {
            stQuery = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado
                do {
                    String idTipo = rsRecords.getString("Id");
                    tipoOrdenCompraCbx.addItem(idTipo);
                    tipoOrdenCompraCbx.setItemCaption(idTipo, rsRecords.getString("Descripcion"));
                    if (TipoOrdenCompra.EVENTUAL.coincide(idTipo)) {
                        tipoOrdenCompraCbx.setValue(idTipo);
                    }
                } while (rsRecords.next());
            }
            else {
                Notification.show("No tiene permisos para editar este tipo de ordenes de compra. Por favor revise los permisos de usaurio y tipos de ordendes de compra.", Notification.Type.WARNING_MESSAGE);
                close();
            }

        } catch (Exception ex1) {
            System.out.println("Error al listar tipos de ordenes de compra: " + ex1.getMessage());
            ex1.printStackTrace();
        }
    }

    private void llenarComboProveedor() {
        queryString = " SELECT IdProveedor, Nombre, ";
        queryString += " DiasCredito, Regimen ";
        queryString += " FROM proveedor_empresa";
        queryString += " WHERE EsProveedor = 1";
        queryString += " AND Inhabilitado = 0";
        queryString += " AND IdEmpresa = " + empresaId;
        queryString += " ORDER BY proveedor_empresa.Nombre";

        try {
            stQuery = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado
                do {
                    proveedorCbx.addItem(rsRecords.getString("IdProveedor"));
                    proveedorCbx.setItemCaption(rsRecords.getString("IdProveedor"), rsRecords.getString("Nombre"));
                    proveedorCbx.getContainerProperty(rsRecords.getString("IdProveedor"), "DiasCredito").setValue(rsRecords.getString("DiasCredito"));
                    proveedorCbx.getContainerProperty(rsRecords.getString("IdProveedor"), "PorcentajeAnticipo").setValue("0");
                    proveedorCbx.getContainerProperty(rsRecords.getString("IdProveedor"), "Regimen").setValue(rsRecords.getString("Regimen"));
//                    System.out.println("Proveedor=" + rsRecords.getString("Nombre") + " DiasCredito=" + rsRecords.getString("DiasCredito") + " Anticipo=" + rsRecords.getString("AnticipoUnidad"));
                } while (rsRecords.next());
            }

        } catch (Exception ex1) {
            System.out.println("Error al listar proveedores: " + ex1.getMessage());
            ex1.printStackTrace();
        }
    }

    private void llenarComboCuentaContable() {

        queryString = " SELECT * FROM contabilidad_nomenclatura_empresa";
        queryString += " WHERE Estatus = 'HABILITADA'";
//        queryString += " AND Tipo IN ('SERVICIO', 'PRODUCTO', 'VENTA')";
//        queryString += " AND ID1=6"; //egresos
        queryString += " AND IdEmpresa = " + empresaId;
        queryString += " ORDER BY N5";

        try {
            cuentaContableCbx.addItem("0");
            cuentaContableCbx.setItemCaption("0", "SELECCIONE");

            stQuery = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            while (rsRecords.next()) {  // encontrado

                cuentaContableCbx.addItem(rsRecords.getString("IdNomenclatura"));
                cuentaContableCbx.setItemCaption(rsRecords.getString("IdNomenclatura"), rsRecords.getString("NoCuenta") + " " + rsRecords.getString("N5"));
            }

//            cuentaContableCbx.setValue(((SopdiUI)UI.getCurrent()).cuentasContablesDefault.getCompras());
            cuentaContableCbx.setValue("0");

        } catch (Exception ex1) {
            Logger.getLogger(this.getClass().getName()).log(Level.INFO, "Error al combo cuentas contables: " + ex1.getMessage());
            ex1.printStackTrace();
        }
    }

    private void buscarAnticiposProveedor() {

        queryString = " SELECT SUM(DEBE - HABER) TOTALSALDO, SUM(DebeQuetzales - HaberQuetzales) TOTALSALDOQ";
        queryString += " FROM contabilidad_partida";
        queryString += " INNER JOIN contabilidad_nomenclatura ON contabilidad_nomenclatura.IdNomenclatura = contabilidad_partida.IdNomenclatura";
        queryString += " WHERE contabilidad_partida.IdProveedor = " + proveedorCbx.getValue();
        queryString += " AND contabilidad_partida.IdEmpresa = " + empresaId;
        queryString += " AND contabilidad_partida.MonedaDocumento = '" + monedaCbx.getValue() + "'";
        queryString += " AND contabilidad_partida.IdNomenclatura = " + ((SopdiUI) mainUI).cuentasContablesDefault.getAnticiposProveedor();
        queryString += " AND contabilidad_partida.Estatus <> 'ANULADO'";
        queryString += " HAVING TOTALSALDO > 0";

        Logger.getLogger(this.getClass().getName()).log(Level.INFO, "-->query para mostrar anticipos pendiente de liquidar del proveedor : " + queryString);

        try {
            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) {
                anticipoPendienteTxt.setReadOnly(false);
                anticipoPendienteTxt.setValue(rsRecords.getDouble("TOTALSALDO"));
                anticipoPendienteTxt.setReadOnly(true);
            }
        } catch (Exception ex) {
            System.out.println("Error al buscar anticipos pendientes del proveedor : " + ex);
            ex.printStackTrace();
        }
    }

    private void fillGrid(String idccList, String idexLis) {

        if(tipoOrdenCompraCbx.getValue() == null) {
            return;
        }

        cerrarProgresoCargaGrid();
        idccGrid.deselectAll();
        idccContainer.removeAllItems();

        Logger.getLogger(this.getClass().getName()).log(Level.INFO, "tipoOrdenCompraCbx.getValue()=" + tipoOrdenCompraCbx.getValue());

        guardarBtn.setEnabled(!ordenCerrada && !esCompraParcial());
        if (esCompraParcial()) {
            actualizarMontoCompraParcial();
            if (proveedorCbx.getValue() != null && monedaCbx.getValue() != null) {
                cargarCompraParcial();
            }
        } else if (esEstimacion()) {
            buscarDIC(idccList, idexLis);
        } else {
            buscarCC();
        }
    }

    private void cargarCompraParcial() {
        // Leer los campos de Vaadin antes de iniciar la consulta en segundo plano.
        String proveedor = proveedorCbx.getValue().toString();
        String moneda = monedaCbx.getValue().toString();
        String orden = idOrdenCompra.trim();
        cargarGridEnSegundoPlano(connection -> OrdenCompraParcial.cargar(connection, empresaId, proveedor, moneda, orden),
                renglones -> mostrarCompraParcial(renglones, moneda));
    }

    /** Carga los importes de cada renglón y restaura la selección de los detalles guardados. */
    private void mostrarCompraParcial(List<OrdenCompraParcial.Renglon> renglones, String moneda) {
        List<Object> guardados = new ArrayList<>();
        avisoSaldoCompartido.clear();
        String simbolo = "QUETZALES".equals(moneda) ? "Q" : "US$";
        for (OrdenCompraParcial.Renglon renglon : renglones) {
            Object itemId = idccContainer.addItem();
            Item item = idccContainer.getItem(itemId);
            item.getItemProperty(ID_PROPERTY).setValue(renglon.idDetalle);
            item.getItemProperty(PROJECT_PROPERTY).setValue(renglon.proyecto);
            item.getItemProperty(IDCC_PROPERTY).setValue(renglon.centro);
            item.getItemProperty(IDEX_PROPERTY).setValue(renglon.idex);
            item.getItemProperty(CUENTA_PROPERTY).setValue(renglon.cuenta);
            item.getItemProperty(AREA_PROPERTY).setValue(renglon.area);
            item.getItemProperty(DESCRIPCION_PROPERTY).setValue(renglon.descripcionTarea);
            item.getItemProperty(DESCRIPCION_CUENTA_PROPERTY).setValue(renglon.descripcion);
            item.getItemProperty(CANTIDAD_PROPERTY).setValue(textoDecimal(renglon.cantidad));
            item.getItemProperty(PRECIO_PROPERTY).setValue(textoDecimal(renglon.precio));
            item.getItemProperty(TOTAL_PROPERTY).setValue(textoDecimal(renglon.total));
            item.getItemProperty(TOTALSF_PROPERTY).setValue(textoDecimal(renglon.total));
            // DCA carece de área: el saldo es del rubro y se repite en cada una de sus áreas.
            item.getItemProperty(UNIDADES_PENDIENTES_PROPERTY).setValue(renglon.unidadesPendientes == null
                    ? "No disponible" : textoDecimal(renglon.unidadesPendientes));
            item.getItemProperty(IMPORTE_PENDIENTE_PROPERTY).setValue(renglon.importePendiente == null
                    ? "No disponible" : simbolo + numberFormat.format(renglon.importePendiente));
            if (renglon.renglonesRubro > 1) {
                avisoSaldoCompartido.put(itemId, "Saldo del rubro (proyecto, centro de costo, IDEX y cuenta), compartido por "
                        + renglon.renglonesRubro + " áreas. No se suma por área.");
            }
            if (renglon.idDetalle != null) {
                guardados.add(itemId);
            }
        }
        if (!guardados.isEmpty()) {
            ((Grid.MultiSelectionModel) idccGrid.getSelectionModel()).select(guardados);
            idccGrid.scrollTo(guardados.get(0));
        }
        guardarBtn.setEnabled(!ordenCerrada);
    }

    private static String textoDecimal(BigDecimal valor) {
        return valor == null ? "" : valor.stripTrailingZeros().toPlainString();
    }

    private void buscarDIC(String idccList, String idexList) {
        // La estimación conserva el detalle agrupado por IDEX, cuenta, área y descripción.
        String q = "SELECT DITEMC.IdCC, DITEMC.Idex, PROJT.Descripcion IdexDescripcion, DITEMC.NoCuenta, DITEMC.IdArea,";
        q += " DITEMC.Descripcion DescripcionCuenta, SUM(DITEMC.Cantidad) TotalCantidad, (SUM(DITEMC.Total) / SUM(DITEMC.Cantidad)) TotalPrecio, ";
        q += "  ( (SUM(DITEMC.Total) / SUM(DITEMC.Cantidad)) * SUM(DITEMC.Cantidad) ) TotalTotal,";
        q += " PROJ.Numero";
        q += " FROM  DetalleItemsCostos DITEMC";
        q += " INNER JOIN project PROJ On PROJ.Numero = DITEMC.IdProject And PROJ.Estatus = 'ACTIVO'";
        q += " INNER JOIN project_tarea PROJT On PROJT.IdProject = PROJ.Id And PROJT.Idex = DITEMC.Idex";
        q += " LEFT JOIN proveedor_empresa Prov On Prov.IdProveedor = DITEMC.IdProveedor";
        q += " WHERE DITEMC.IdEmpresa = " + empresaId;
        if (idccList.trim().isEmpty()) {
            q += " AND DITEMC.IDCC IN " + buscarCentrosCostoDIC();
        } else {
            q += " AND DITEMC.IDCC IN " + idccList;
            q += " AND DITEMC.IDEX IN " + idexList;
        }
        q += " AND DITEMC.IdProveedor = " + proveedorCbx.getValue();
        q += " AND DITEMC.Tipo In ('INTINI','DOCA')";
        q += " And DITEMC.Moneda = '" + monedaCbx.getValue() + "'";
        q += " AND Prov.IdEmpresa = " + empresaId;
        q += " GROUP BY DITEMC.IdCC, DITEMC.Idex, PROJT.Descripcion, DITEMC.NoCuenta, DITEMC.IdArea, DITEMC.Descripcion";
        final String finalQuery = q;

        Logger.getLogger(this.getClass().getName()).log(Level.INFO,
                "TipoOrdenCompra=" + tipoOrdenCompraCbx.getValue() + " buscarDIC()Query = " + finalQuery);

        final String bgEmpresaId  = empresaId;
        final String bgProveedorId = String.valueOf(proveedorCbx.getValue());
        final String bgMoneda      = String.valueOf(monedaCbx.getValue());

        cargarGridEnSegundoPlano(bgConn -> {
            List<String[]> rows = new ArrayList<>();
            DecimalFormat formato = (DecimalFormat) numberFormat.clone();
            try (Statement bgStmt = bgConn.createStatement();
                 ResultSet bgRs = bgStmt.executeQuery(finalQuery)) {

                while (bgRs.next()) {
                    double totalTotal = bgRs.getDouble("TotalTotal");
                    if (totalTotal <= 0) continue;

                    double saldo = getSaldoDocaBg(bgConn,
                            bgRs.getString("Idex"),
                            bgRs.getString("IdCC"),
                            bgRs.getString("NoCuenta"),
                            bgEmpresaId, bgProveedorId, bgMoneda);

                    if (totalTotal - saldo <= 0) continue;

                    rows.add(new String[]{
                            bgRs.getString("IdCC"),
                            bgRs.getString("Idex"),
                            bgRs.getString("IdexDescripcion"),
                            bgRs.getString("NoCuenta"),
                            bgRs.getString("DescripcionCuenta"),
                            bgRs.getString("Numero"),
                            bgRs.getString("IdArea"),
                            bgRs.getString("TotalCantidad"),
                            formato.format(bgRs.getDouble("TotalPrecio")),
                            formato.format(bgRs.getDouble("TotalTotal")),
                            bgRs.getString("TotalTotal")
                    });
                }
            }
            return rows;
        }, rows -> {
            for (String[] r : rows) {
                Object itemId = idccContainer.addItem();
                idccContainer.getContainerProperty(itemId, IDCC_PROPERTY).setValue(r[0]);
                idccContainer.getContainerProperty(itemId, IDEX_PROPERTY).setValue(r[1]);
                idccContainer.getContainerProperty(itemId, DESCRIPCION_PROPERTY).setValue(r[2]);
                idccContainer.getContainerProperty(itemId, CUENTA_PROPERTY).setValue(r[3]);
                idccContainer.getContainerProperty(itemId, DESCRIPCION_CUENTA_PROPERTY).setValue(r[4]);
                idccContainer.getContainerProperty(itemId, PROJECT_PROPERTY).setValue(r[5]);
                idccContainer.getContainerProperty(itemId, AREA_PROPERTY).setValue(r[6]);
                idccContainer.getContainerProperty(itemId, CANTIDAD_PROPERTY).setValue(r[7]);
                idccContainer.getContainerProperty(itemId, PRECIO_PROPERTY).setValue(r[8]);
                idccContainer.getContainerProperty(itemId, TOTAL_PROPERTY).setValue(r[9]);
                idccContainer.getContainerProperty(itemId, TOTALSF_PROPERTY).setValue(r[10]);
            }
        });
    }

    @FunctionalInterface
    private interface ConsultaGrid<T> {
        T ejecutar(Connection connection) throws SQLException;
    }

    /** Ejecuta la consulta con una conexión propia y entrega el resultado al hilo de Vaadin. */
    private <T> void cargarGridEnSegundoPlano(ConsultaGrid<T> consulta, Consumer<T> mostrar) {
        Window progreso = new Window("Buscando datos");
        progreso.setModal(true);
        progreso.setResizable(false);
        progreso.setClosable(false);
        progreso.setWidth("320px");
        progreso.center();

        VerticalLayout contenido = new VerticalLayout();
        contenido.setMargin(true);
        contenido.setSpacing(true);
        contenido.setDefaultComponentAlignment(Alignment.MIDDLE_CENTER);
        contenido.setWidth("100%");
        Label mensaje = new Label("Por favor espere...");
        mensaje.addStyleName(ValoTheme.LABEL_BOLD);
        ProgressBar barra = new ProgressBar();
        barra.setIndeterminate(true);
        barra.setWidth("100%");
        contenido.addComponents(mensaje, barra);
        progreso.setContent(contenido);

        progresoCargaGrid = progreso;
        intervaloSondeoAnterior = mainUI.getPollInterval();
        mainUI.addWindow(progreso);
        // El sondeo permite que el navegador reciba la actualización encolada por UI.access().
        mainUI.setPollInterval(500);

        new Thread(() -> {
            try (Connection connection = new MyDatabaseProvider().getNewConnection()) {
                if (connection == null) {
                    throw new SQLException("No se pudo conectar a la base de datos.");
                }
                T resultado = consulta.ejecutar(connection);
                mainUI.access(() -> {
                    // La ventana identifica la carga vigente si el usuario inició otra consulta o cerró el formulario.
                    if (progresoCargaGrid == progreso) {
                        try {
                            idccContainer.removeAllContainerFilters();
                            mostrar.accept(resultado);
                        } finally {
                            cerrarProgresoCargaGrid();
                        }
                    }
                });
            } catch (Exception ex) {
                Logger.getLogger(OrdenCompraForm.class.getName()).log(Level.SEVERE, "Error al cargar el detalle", ex);
                mainUI.access(() -> {
                    if (progresoCargaGrid == progreso) {
                        cerrarProgresoCargaGrid();
                        Notification.show("Error al intentar leer detalle de integración.", Notification.Type.ERROR_MESSAGE);
                    }
                });
            }
        }, "orden-compra-detalle-bg").start();
    }

    private void cerrarProgresoCargaGrid() {
        if (progresoCargaGrid != null) {
            mainUI.removeWindow(progresoCargaGrid);
            mainUI.setPollInterval(intervaloSondeoAnterior);
            progresoCargaGrid = null;
        }
    }

    private double getSaldoDocaBg(Connection conn, String idex, String cc, String cuenta,
                                   String empId, String provId, String moneda) {
        String q = "SELECT SUM(DOCA.Total) TotalTotal";
        q += " FROM DocumentosContablesAplicados DOCA";
        q += " INNER JOIN project ON project.Numero = DOCA.IdProject AND project.Estatus = 'ACTIVO'";
        q += " WHERE DOCA.Idex = '" + idex + "'";
        q += " AND DOCA.IDCC = '" + cc + "'";
        q += " AND DOCA.IdEmpresa = " + empId;
        q += " AND DOCA.IdProveedor = " + provId;
        q += " AND DOCA.Moneda = '" + moneda + "'";
        q += " AND DOCA.NoCuenta = '" + cuenta + "'";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(q)) {
            if (rs.next()) return rs.getDouble("TotalTotal");
        } catch (Exception ex) {
            Logger.getLogger(OrdenCompraForm.class.getName()).log(Level.SEVERE, "getSaldoDocaBg", ex);
        }
        return 0.0;
    }

    private void selectGrid() {
        /**
         queryString = " SELECT ODD.Idcc, ODD.Idex, ODD.NoCuenta, PIDX.Descripcion";
         queryString += " FROM orden_compra_detalle ODD";
         queryString += " INNER JOIN project_tarea PIDX ON PIDX.IDEX = ODD.IDEX";
         queryString += " INNER JOIN project On project.Numero = PIDX.IdProject And project.Estatus = 'ACTIVO'";
         queryString += " WHERE ODD.IdOrdenCompra = " + idOrdenCompra;
         queryString += " GROUP BY ODD.Idcc, ODD.Idex, ODD.NoCuenta, PIDX.Descripcion";
         **/

        Object firstSelectedItemId = null;

        queryString = " SELECT * ";
        queryString += " FROM orden_compra_detalle";
        queryString += " WHERE IdOrdenCompra = " + idOrdenCompra;

//        Logger.getLogger(this.getClass().getName()).log(Level.INFO, "selectGrid() = " + queryString);

        try {
            Notification notif = new Notification("BUSCANDO DATOS... POR FAVOR ESPERAR!.", Notification.Type.HUMANIZED_MESSAGE);
            notif.setDelayMsec(5000);
            notif.setPosition(Position.MIDDLE_CENTER);
            notif.setIcon(FontAwesome.CLOCK_O);
            notif.show(Page.getCurrent());

//            Page.getCurrent().reload();

            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado

                do {

                    for (Object itemId : idccContainer.getItemIds()) {
                        Item item = idccContainer.getItem(itemId);

                        if (item.getItemProperty(IDCC_PROPERTY).getValue().equals(rsRecords.getString("Idcc"))
                                && item.getItemProperty(IDEX_PROPERTY).getValue().equals(rsRecords.getString("Idex"))
                                && item.getItemProperty(CUENTA_PROPERTY).getValue().equals(rsRecords.getString("NoCuenta"))
                                && item.getItemProperty(PROJECT_PROPERTY).getValue().equals(rsRecords.getString("IdProject"))
                                && item.getItemProperty(AREA_PROPERTY).getValue().equals(rsRecords.getString("IdArea"))
                        ) {
                            idccGrid.select(itemId);
                            if (firstSelectedItemId == null) {
                                firstSelectedItemId = itemId;
                            }
                        }
                    } // endfor

                } while (rsRecords.next());

                if (firstSelectedItemId != null) {
                    idccGrid.scrollTo(firstSelectedItemId);
                }
            }
        } catch (Exception ex) {
            Logger.getLogger(IntegracionItemCostos.class.getName()).log(Level.SEVERE, null, ex);
            Notification.show("Error al intentar leer detalle de integracion..!", Notification.Type.ERROR_MESSAGE);
        }
    }

    private void selectGridCCOnly() {

        queryString = " SELECT *";
        queryString += " FROM orden_compra_detalle ODD";
        queryString += " WHERE ODD.IdOrdenCompra = " + idOrdenCompra;

//        Logger.getLogger(this.getClass().getName()).log(Level.INFO, "selectGridOnly() = " + queryString);

        try {
            Notification notif = new Notification("BUSCANDO DATOS... POR FAVOR ESPERAR!.", Notification.Type.HUMANIZED_MESSAGE);
            notif.setDelayMsec(5000);
            notif.setPosition(Position.MIDDLE_CENTER);
            notif.setIcon(FontAwesome.CLOCK_O);
            notif.show(Page.getCurrent());

//            Page.getCurrent().reload();

            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado

                do {

                    for (Object itemId : idccContainer.getItemIds()) {
                        Item item = idccContainer.getItem(itemId);

                        if(   item.getItemProperty(IDCC_PROPERTY).getValue().equals(rsRecords.getString("Idcc"))) {
                            idccGrid.select(itemId);
                        }
                    }

                } while (rsRecords.next());
            }
        } catch (Exception ex) {
            Logger.getLogger(IntegracionItemCostos.class.getName()).log(Level.SEVERE, null, ex);
            Notification.show("Error al intentar leer detalle de integracion..!", Notification.Type.ERROR_MESSAGE);
        }
    }

    private void setTotal(IndexedContainer indexedContainer, Grid grid, Grid.FooterRow gridFooter) {
        BigDecimal total = new BigDecimal(0).setScale(2, RoundingMode.HALF_UP);
        for (Object rid : grid.getContainerDataSource()
                .getItemIds()) {
            total = total.add(new BigDecimal(
                    Double.parseDouble(
                            String.valueOf(indexedContainer.getContainerProperty(rid, TOTALSF_PROPERTY).getValue())
                    )));
        }
    }

    /**
     * This class creates a streamresource. This class implements
     * the StreamSource interface which defines the getStream method.
     */
    public static class ShowExcelFile implements StreamResource.StreamSource {

        private final ByteArrayOutputStream os = new ByteArrayOutputStream();

        public ShowExcelFile(File fileToOpen) {
            try {

                FileOutputStream fost = new FileOutputStream(fileToOpen);

            } catch (Exception e) {
                e.printStackTrace();
            }

        }

        @Override
        public InputStream getStream() {
            // Here we return the pdf contents as a byte-array
            return new ByteArrayInputStream(os.toByteArray());
        }
    }

    private String buscarCentrosCostoDIC() {

        StringBuilder centrosdecosto = new StringBuilder("(''");

        queryString = "SELECT DITEMC.IDCC, SUM(DITEMC.Total) TotalTotal ";
        queryString += " FROM  DetalleItemsCostos DITEMC";
        queryString += " INNER JOIN project On project.Numero = DITEMC.IdProject And project.Estatus = 'ACTIVO'";
        queryString += " LEFT JOIN proveedor_empresa Prov On Prov.IdProveedor = DITEMC.IdProveedor";
        queryString += " WHERE DITEMC.IdEmpresa = " + empresaId;
        queryString += " AND DITEMC.IdProveedor = " + proveedorCbx.getValue();
        queryString += " AND DITEMC.Tipo In ('INTINI','DOCA')";
        queryString += " AND DITEMC.Moneda = '" + monedaCbx.getValue() + "'";
        queryString += " AND Prov.IdEmpresa = " + empresaId;
        queryString += " GROUP BY DITEMC.IDCC";

        Logger.getLogger(this.getClass().getName()).log(Level.INFO, "buscarCentrosCostoDIC=" + queryString);

        try {
            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado

                do {
                    if((rsRecords.getDouble("TotalTotal") - getSaldoDocaIdcc(rsRecords.getString("IdCC"))) > 0) {
                        centrosdecosto.append(",'").append(rsRecords.getString("IdCC")).append("'");
                    }
                } while (rsRecords.next());

//                gridFooter.getCell(TOTAL_PROPERTY).setText(moneyFormat.format(totalCuentaQuetzales));
            }
        } catch (Exception ex) {
            Logger.getLogger(IntegracionItemCostos.class.getName()).log(Level.SEVERE, null, ex);
            System.out.println("Error al intentar leer registros de detalle de integracion : " + ex.getMessage());
            Notification.show("Error al intentar leer detalle de integracion..!", Notification.Type.ERROR_MESSAGE);
        }
        centrosdecosto.append(",'')");

        return centrosdecosto.toString();
    }

    private double getSaldoDoca(
            String IDEX,
            String CENTROCOSTO,
            String cuenta) {

        String
                queryString =  "SELECT SUM(DOCA.Total) TotalTotal ";
        queryString += " FROM  DocumentosContablesAplicados DOCA";
        queryString += " INNER JOIN project ON project.Numero = DOCA.IdProject AND project.Estatus = 'ACTIVO'";
        queryString += " WHERE  DOCA.Idex     = '" + IDEX + "'";
        queryString += " AND DOCA.IDCC = '" + CENTROCOSTO + "'";
        queryString += " AND DOCA.IdEmpresa   = " + empresaId;
        queryString += " AND DOCA.IdProveedor = " + proveedorCbx.getValue();
        queryString += " AND DOCA.Moneda = '" + monedaCbx.getValue() + "'";
        queryString += " ANd DOCA.NoCuenta = '" + cuenta + "'";

//        System.out.println(queryString);

        double total = 0.00;

        try {

            stQuery1 = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
            rsRecords1 = stQuery1.executeQuery (queryString);

            if(rsRecords1.next()) { //  encontrado
                total = rsRecords1.getDouble("TotalTotal");
            }
        }
        catch (Exception ex) {
            Logger.getLogger(IntegracionActual.class.getName()).log(Level.SEVERE, null, ex);
            System.out.println("Error al intentar leer registros de detalle de integracion : " + ex.getMessage());
            Notification.show("Error al intentar leer detalle de integracion..!", Notification.Type.ERROR_MESSAGE);
        }

        return total;
    }

    private double getSaldoDocaIdcc(String CENTROCOSTO) {

        String
                queryString =  "SELECT SUM(DOCA.Total) TotalTotal ";
        queryString += " FROM  DocumentosContablesAplicados DOCA ";
        queryString += " INNER JOIN project ON project.Numero = DOCA.IdProject AND project.Estatus = 'ACTIVO'";
        queryString += " WHERE DOCA.IdEmpresa   = " + empresaId;
        queryString += " AND DOCA.IdProveedor = " + proveedorCbx.getValue();
        queryString += " AND DOCA.IDCC = '" + CENTROCOSTO + "'";
        queryString += " AND DOCA.Moneda = '" + monedaCbx.getValue() + "'";

        Logger.getLogger(IntegracionItemCostos.class.getName()).log(Level.INFO, queryString);

        double total = 0.00;

        try {

            stQuery1 = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
            rsRecords1 = stQuery1.executeQuery (queryString);

            if(rsRecords1.next()) { //  encontrado
                total = rsRecords1.getDouble("TotalTotal");
            }
        }
        catch (Exception ex) {
            Logger.getLogger(IntegracionActual.class.getName()).log(Level.SEVERE, null, ex);
            System.out.println("Error al intentar leer registros de detalle de integracion  centro costo: " + ex.getMessage());
            Notification.show("Error al intentar leer detalle de integracion centro costo..!", Notification.Type.ERROR_MESSAGE);
        }

        return total;
    }

    private void buscarProductos(String cuenta) {
        queryString = "  SELECT *, proveedor_empresa.Nombre NombreProveedor";
        queryString += " FROM proveedor_plu ";
        queryString += " INNER JOIN proveedor_empresa on proveedor_plu.IdProveedor = proveedor_empresa.IdProveedor ";
        queryString += " INNER JOIN centro_costo_cuenta ON centro_costo_cuenta.IdCuentaCentroCosto = proveedor_plu.IdCuentaCentroCosto ";
        queryString += " WHERE proveedor_plu.IdProveedor = " + proveedorCbx.getValue();
        queryString += " AND centro_costo_cuenta.CodigoCuentaCentroCosto = " + cuenta;
        queryString += " AND proveedor_empresa.IdEmpresa = " + empresaId;

        Logger.getLogger(this.getClass().getName()).log(Level.INFO, queryString);

        try {
            stQuery = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) { //  encontrado
                do {
                    Object itemId = idccContainer.addItem();

                    idccGrid.getColumn(PROJECT_PROPERTY).setEditable(false).setHidden(true);
                    idccGrid.getColumn(IDEX_PROPERTY).setEditable(false).setHidden(true);

                    idccContainer.getContainerProperty(itemId, ID_PROPERTY).setValue(rsRecords.getString("Id"));
                    idccContainer.getContainerProperty(itemId, IDEX_PROPERTY).setValue(rsRecords.getString("Idex"));

                } while (rsRecords.next());
            }
        } catch (Exception ex) {
            System.out.println("Error al llenar grid productos" + ex);
            Notification.show("Error al intentar leer productos..!", Notification.Type.ERROR_MESSAGE);
            ex.printStackTrace();
        }
    }

    private void buscarCC() {
        queryString = " SELECT * FROM centro_costo ";
        queryString += " WHERE Inhabilitado = 0";
        queryString += " AND IdEmpresa = " + empresaId;
        queryString += " ORDER BY CodigoCentroCosto";

        try {
            stQuery = ((SopdiUI) UI.getCurrent()).databaseProvider.getCurrentConnection().createStatement();
            rsRecords = stQuery.executeQuery(queryString);

            if (rsRecords.next()) {
                do {
                    Object itemId = idccContainer.addItem();

                    idccContainer.getContainerProperty(itemId, IDCC_PROPERTY).setValue(rsRecords.getString("CodigoCentroCosto"));

                } while (rsRecords.next());
            }
        } catch (Exception ex1) {
            System.out.println("Error al grid centro de costos: " + ex1.getMessage());
            ex1.printStackTrace();
        }
    }

    public void guardarOrdenCompra() {
        Connection connection = null;
        String idOrdenCompraAnterior = idOrdenCompra;
        boolean ordenGuardada = false;

        try {
            String idTipo = (String) tipoOrdenCompraCbx.getValue();
            if (idTipo == null) {
                Notification.show("POR FAVOR SELECCIONE UN TIPO DE ORDEN DE COMPRA.", Notification.Type.WARNING_MESSAGE);
                tipoOrdenCompraCbx.focus();
                return;
            }

            boolean compraParcial = esCompraParcial();
            boolean detallePorCostos = usaDetalleCostos();
            if (compraParcial && idccGrid.isEditorActive()) {
                Notification.show("Confirme la edición del renglón antes de guardar la orden.", Notification.Type.WARNING_MESSAGE);
                return;
            }

            Collection<?> renglonesSeleccionados = idccGrid.getSelectedRows();
            if (compraParcial) {
                for (Object itemId : renglonesSeleccionados) {
                    Item item = idccContainer.getRenglonSinFiltro(itemId);
                    if (item.getItemProperty(ID_PROPERTY).getValue() == null
                            && decimalDetalle(item.getItemProperty(CANTIDAD_PROPERTY).getValue()).signum() == 0) {
                        Notification.show("Ingrese la cantidad de los renglones nuevos seleccionados.", Notification.Type.WARNING_MESSAGE);
                        return;
                    }
                }
            }

            if (detallePorCostos && (compraParcial ? renglonesSeleccionados.isEmpty() : idccContainer.size() == 0)) {
                Notification.show("DEBE AGREGAR PRODUCTOS A LA ORDEN DE COMPRA", Notification.Type.WARNING_MESSAGE);
                return;
            }
            if (proveedorCbx.getValue() == null) {
                Notification.show("POR FAVOR SELECCIONE UN PROVEEDOR.", Notification.Type.WARNING_MESSAGE);
                proveedorCbx.focus();
                return;
            }
            if (responsableTxt.getValue().trim().isEmpty()) {
                Notification.show("POR FAVOR INGRESE UN RESPONSABLE A LA ORDEN DE COMPRA.", Notification.Type.WARNING_MESSAGE);
                responsableTxt.focus();
                return;
            }
            if (monedaCbx.getValue() == null) {
                Notification.show("POR FAVOR INGRESE UNA MONEDA.", Notification.Type.WARNING_MESSAGE);
                monedaCbx.focus();
                return;
            }
            if (!detallePorCostos && cuentaContableCbx.getValue() == null) {
                Notification.show("POR FAVOR SELECCIONE UNA CUENTA CONTABLE.", Notification.Type.WARNING_MESSAGE);
                cuentaContableCbx.focus();
                return;
            }
//            if (cuentaContableCbx.getValue() == "0") {
//                Notification.show("POR FAVOR SELECCIONE UNA CUENTA CONTABLE.", Notification.Type.WARNING_MESSAGE);
//                cuentaContableCbx.focus();
//                return;
//            }
            if (montoTxt.getDoubleValueDoNotThrow() == 0) {
                Notification.show("POR FAVOR INGRESE EL MONTO.", Notification.Type.WARNING_MESSAGE);
                montoTxt.focus();
                return;
            }
//            if(anticipoTxt.getDoubleValueDoNotThrow() >= montoTxt.getDoubleValueDoNotThrow()) {
//                Notification.show("EL ANTICIPO NO PUEDE SER MAYOR AL MONTO DE LA ORDEN DE COMPRA.", Notification.Type.WARNING_MESSAGE);
//                anticipoTxt.focus();
//                return;
//            }
            if(anticipoTxt.getDoubleValueDoNotThrow() > (montoTxt.getDoubleValueDoNotThrow() - retencionIsr)) {
                Notification.show("EL ANTICIPO NO PUEDE SER MAYOR AL MONTO DE LA ORDEN DE COMPRA.", Notification.Type.WARNING_MESSAGE);
                anticipoTxt.focus();
                return;
            }
            // validacion de anticipo vs retencion isr solo cuando el proveedor es del regimen normal
            if(proveedorCbx.getItem(proveedorCbx.getValue()).getItemProperty("Regimen").getValue() != null) {
                if(montoTxt.getDoubleValueDoNotThrow() > ((SopdiUI)mainUI).sessionInformation.getDblMontoInicialRetencionIsr()) {
                    if (proveedorCbx.getItem(proveedorCbx.getValue()).getItemProperty("Regimen").getValue().toString().equals("SUJETO A RETENCION ISR")) {
                        if (retencionIsrTxt.getDoubleValueDoNotThrow() > 0) {
                            double montoMaximoAnticipo = montoTxt.getDoubleValueDoNotThrow() - retencionIsrTxt.getDoubleValueDoNotThrow();
                            if (anticipoTxt.getDoubleValueDoNotThrow() > montoMaximoAnticipo) {
                                Notification.show("EL ANTICIPO NO PUEDE SER MAYOR A " + numberFormat.format(montoMaximoAnticipo) + " (MONTO DE LA ORDEN DE COMPRA - LA RETENCION ISR).", Notification.Type.WARNING_MESSAGE);
                                anticipoTxt.focus();
                                return;
                            }
                        }
                    }
                }
            }

            connection = new MyDatabaseProvider().getNewConnection();
            if (connection == null) {
                throw new SQLException("No se pudo conectar para guardar la orden de compra.");
            }
            connection.setAutoCommit(false);
            stQuery = connection.createStatement();

            if(idOrdenCompra.trim().isEmpty()) {
                int siguienteOrdenCompra = 1;

                queryString =  "SELECT MAX(CorrelativoOC) UltimaOC ";
                queryString += " FROM  orden_compra ";
                queryString += " WHERE IdEmpresa = " + empresaId;
                queryString += " AND   IdProveedor = " + proveedorCbx.getValue();
                queryString += " AND   IdProyecto  = " + ((SopdiUI) mainUI).sessionInformation.getStrProjectId();

                Logger.getLogger(this.getClass().getName()).log(Level.INFO, queryString);

                try {

                    stQuery = connection.createStatement();
                    rsRecords = stQuery.executeQuery (queryString);

                    if(rsRecords.next()) { //  encontrado
                        if(rsRecords.getObject("UltimaOC") != null) {
                            siguienteOrdenCompra = rsRecords.getInt("UltimaOC") + 1;
                        }
                    }
                }
                catch (Exception ex) {
                    Logger.getLogger(EstimacionesWindow.class.getName()).log(Level.SEVERE, null, ex);
                    System.out.println("Error al obtener valor de siguiente orden de compra : " + ex.getMessage());
                    Notification.show("Error al obtener valor de siguiente orden de compra..!", Notification.Type.ERROR_MESSAGE);
                }

                queryString = "INSERT INTO orden_compra ";
                queryString += "(IdTipoOrdenCompra, NOC, CorrelativoOC, IdEmpresa, IdProyecto, IdProveedor, Fecha, ";
                queryString += " Moneda, Total, PorcentajeTolerancia, Responsable, DireccionEntrega, ReferenciaEntrega, ContactoEnObra, ";
                queryString += " Anticipo, IdNomenclatura, Nombrecheque, CotizacionReferencia, Razon, ";
                queryString += " CreadoFechaYHora, CreadoUsuario)";
                queryString += " VALUES ";
                queryString += "(" + idTipo;
                queryString += ",'NOC" + empresaId + "_" + proveedorCbx.getValue() + String.format("%04d", siguienteOrdenCompra ) + "'";
                queryString += "," + siguienteOrdenCompra;
                queryString += "," + ((SopdiUI) mainUI).sessionInformation.getStrAccountingCompanyId();
                queryString += "," + ((SopdiUI) mainUI).sessionInformation.getStrProjectId();
                queryString += "," + proveedorCbx.getValue();
                queryString += ",'" + Utileria.getFechaYYYYMMDD_1(new java.util.Date()) + "'";
                queryString += ",'" + monedaCbx.getValue() + "'";
                queryString += "," + montoTxt.getDoubleValueDoNotThrow();
                queryString += "," + porcentajeToleranciaTxt.getDoubleValueDoNotThrow();
                queryString += ",'" + responsableTxt.getValue() + "'";
                queryString += ",'" + direccionTxt.getValue() + "'";
                queryString += ",'" + referenciaEtregaTxt.getValue() + "'";
                queryString += ","  + contactoObraCbx.getValue();
                queryString += "," + anticipoTxt.getDoubleValueDoNotThrow();
                queryString += "," + cuentaContableCbx.getValue();
                queryString += ",'" + nombreChequeTxt.getValue() + "'";
                queryString += ",'" + cotizacionReferenciaTxt.getValue() + "'";
                queryString += ",'" + razonTxt.getValue() + "'";
                queryString += ",current_timestamp";
                queryString += "," + ((SopdiUI) mainUI).sessionInformation.getStrUserId();
                queryString += ")";

                Logger.getLogger(this.getClass().getName()).log(Level.INFO, queryString);

                stPreparedQuery = connection.prepareStatement(queryString, Statement.RETURN_GENERATED_KEYS);
                stPreparedQuery.executeUpdate();
                rsRecords = stPreparedQuery.getGeneratedKeys();

                rsRecords.next();

                idOrdenCompra = String.valueOf(rsRecords.getInt(1));

            } else { // actualizar orden de compra

                queryString = "UPDATE orden_compra SET ";
                queryString += " Total = " + montoTxt.getDoubleValueDoNotThrow();
                queryString += ",PorcentajeTolerancia = " + porcentajeToleranciaTxt.getDoubleValueDoNotThrow();
                queryString += ",Responsable = '" + responsableTxt.getValue() + "'";
                queryString += ",DireccionEntrega= '" + direccionTxt.getValue() + "'";
                queryString += ",ReferenciaEntrega= '" + referenciaEtregaTxt.getValue() + "'";
                queryString += ",CotizacionReferencia= '" + cotizacionReferenciaTxt.getValue() + "'";
                queryString += ",ContactoEnObra= " + contactoObraCbx.getValue();
                queryString += ",Anticipo = " + anticipoTxt.getDoubleValueDoNotThrow();
                queryString += ",Moneda = '" + monedaCbx.getValue() + "'";
                queryString += ",Razon = '" + razonTxt.getValue() + "'";
                queryString += ",IdNomenclatura = " + cuentaContableCbx.getValue();
                queryString += ",CreadoUsuario = " + ((SopdiUI) mainUI).sessionInformation.getStrUserId();
                queryString += " WHERE Id = " + idOrdenCompra;

                stQuery.executeUpdate(queryString);

            }

            try (PreparedStatement eliminarDetalle = connection.prepareStatement(
                    "DELETE FROM orden_compra_detalle WHERE IdOrdenCompra = ?")) {
                eliminarDetalle.setString(1, idOrdenCompra);
                eliminarDetalle.executeUpdate();
            }

            String insertarDetalle = "INSERT INTO orden_compra_detalle"
                    + " (IdOrdenCompra, IDCC, IDEX, NoCuenta, Descripcion, IdProject, IdArea,"
                    + " Cantidad, Precio, Total, CreadoFechaYHora, CreadoUsuario)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, ?)";
            try (PreparedStatement detalleStatement = connection.prepareStatement(insertarDetalle)) {
                for (Object itemId : compraParcial ? renglonesSeleccionados : idccContainer.getItemIds()) {
                    if (!idccGrid.isSelected(itemId)) {
                        continue;
                    }
                    Item item = idccContainer.getRenglonSinFiltro(itemId);
                    String descripcion = (String) item.getItemProperty(DESCRIPCION_CUENTA_PROPERTY).getValue();
                    if ((descripcion == null || descripcion.isEmpty())
                            && (!compraParcial || item.getItemProperty(ID_PROPERTY).getValue() == null)) {
                        descripcion = (String) item.getItemProperty(DESCRIPCION_PROPERTY).getValue();
                    }
                    detalleStatement.setString(1, idOrdenCompra);
                    detalleStatement.setString(2, (String) item.getItemProperty(IDCC_PROPERTY).getValue());
                    detalleStatement.setString(3, (String) item.getItemProperty(IDEX_PROPERTY).getValue());
                    detalleStatement.setString(4, (String) item.getItemProperty(CUENTA_PROPERTY).getValue());
                    detalleStatement.setString(5, descripcion);
                    detalleStatement.setString(6, (String) item.getItemProperty(PROJECT_PROPERTY).getValue());
                    detalleStatement.setString(7, (String) item.getItemProperty(AREA_PROPERTY).getValue());
                    detalleStatement.setBigDecimal(8, decimalDetalle(item.getItemProperty(CANTIDAD_PROPERTY).getValue()));
                    detalleStatement.setBigDecimal(9, decimalDetalle(item.getItemProperty(PRECIO_PROPERTY).getValue()));
                    detalleStatement.setBigDecimal(10, decimalDetalle(item.getItemProperty(TOTAL_PROPERTY).getValue()));
                    detalleStatement.setString(11, ((SopdiUI) mainUI).sessionInformation.getStrUserId());
                    detalleStatement.addBatch();
                }
                detalleStatement.executeBatch();
            }
            OrdenCompraDetallePlu.sincronizar(connection, idOrdenCompra,
                    ((SopdiUI) mainUI).sessionInformation.getStrUserId());
            connection.commit();
            ordenGuardada = true;


            Notification notif = new Notification("ORDEN DE COMPRA GENERADA EXITOSAMENTE!.", Notification.Type.HUMANIZED_MESSAGE);
            notif.setDelayMsec(1500);
            notif.setPosition(Position.MIDDLE_CENTER);
            notif.setIcon(FontAwesome.CHECK);
            notif.show(Page.getCurrent());

            ((OrdenCompraView) (mainUI.getNavigator().getCurrentView())).llenarTablaOrdenCompra();

            if (detallePorCostos) {
                OrdenCompraEstimacionPDF pdfOrdenCompra =
                        new OrdenCompraEstimacionPDF(
                                idOrdenCompra,
                                idTipo,
                                tipoOrdenCompraCbx.getItemCaption(idTipo),
                                (proveedorCbx.getValue() + " " + proveedorCbx.getItemCaption(proveedorCbx.getValue())),
                                anticipoTxt.getDoubleValueDoNotThrow()
                        );
                UI.getCurrent().addWindow(pdfOrdenCompra);
                pdfOrdenCompra.center();
            } else { //eventual, recurrente
                OrdenCompraPDF pdfOrdenCompra =
                        new OrdenCompraPDF(
                                idOrdenCompra,
                                idTipo,
                                tipoOrdenCompraCbx.getItemCaption(idTipo),
                                (proveedorCbx.getValue() + " " + proveedorCbx.getItemCaption(proveedorCbx.getValue())),
                                anticipoTxt.getDoubleValueDoNotThrow()
                        );
                UI.getCurrent().addWindow(pdfOrdenCompra);
                pdfOrdenCompra.center();
            }

//            close();

        } catch (Exception ex) {
            if (!ordenGuardada) {
                idOrdenCompra = idOrdenCompraAnterior;
                if (connection != null) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackException) {
                        ex.addSuppressed(rollbackException);
                    }
                }
            }
            Notification notif = new Notification("HA OCURRIDO UN ERROR DE BASE DE DATOS : " + ex.getMessage(), Notification.Type.HUMANIZED_MESSAGE);
            notif.setDelayMsec(1500);
            notif.setPosition(Position.MIDDLE_CENTER);
            notif.setIcon(FontAwesome.WARNING);
            notif.show(Page.getCurrent());
            Logger.getLogger(this.getClass().getName()).log(Level.SEVERE, null, ex);
            ex.printStackTrace();
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException closeException) {
                    Logger.getLogger(getClass().getName()).log(Level.WARNING, "Error al cerrar conexión de orden de compra", closeException);
                }
            }
        }
    }

    public void llenarDatos(String idOrdenCompra) {

        idccContainer.removeAllItems();

        queryString = " SELECT * ";
        queryString += " FROM orden_compra";
        queryString += " WHERE Id = " + idOrdenCompra;

        try {
            stQuery2 = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            stQuery3 = ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().createStatement();
            rsRecords2 = stQuery2.executeQuery(queryString);

            if (rsRecords2.next()) { //  encontrado
                tipoOrdenCompraCbx.setValue(rsRecords2.getString("IdTipoOrdenCompra"));
                proveedorCbx.select(rsRecords2.getString("IdProveedor"));
                proveedorCbx.setValue(rsRecords2.getString("IdProveedor"));
                responsableTxt.setValue(rsRecords2.getString("Responsable"));
                direccionTxt.setValue(rsRecords2.getString("DireccionEntrega"));
                referenciaEtregaTxt.setValue(rsRecords2.getString("ReferenciaEntrega"));
                cotizacionReferenciaTxt.setValue(rsRecords2.getString("CotizacionReferencia"));
                contactoObraCbx.select(rsRecords2.getString("ContactoEnObra"));
                contactoObraCbx.setValue(rsRecords2.getString("ContactoEnObra"));
                montoTxt.setReadOnly(false);
                montoTxt.setValue(rsRecords2.getDouble("Total"));
                montoTxt.setReadOnly(true);
                porcentajeToleranciaTxt.setValue(rsRecords2.getDouble("PorcentajeTolerancia"));
//                anticipoTxt.setReadOnly(false);
                anticipoTxt.setValue(rsRecords2.getDouble("Anticipo"));
//                anticipoTxt.setReadOnly(true);
                cuentaContableCbx.select(rsRecords2.getString("IdNomenclatura"));
                monedaCbx.select(rsRecords2.getString("Moneda"));
                razonTxt.setValue(rsRecords2.getString("Razon"));
                ordenCerrada = "CERRADA".equals(rsRecords2.getString("Estado"));
                if (ordenCerrada) {
                    guardarBtn.setEnabled(false);
                }
                codigoCc = rsRecords2.getString("CodigoCCAnticipo");
                documento = rsRecords2.getString("CodigoCCDocumento");
            }
        } catch (Exception ex) {
            System.out.println("Error al listar tablea orden compra detalle:" + ex);
            ex.printStackTrace();
        }
    }

    private void cargarArchivo(File planillaFile) {

        singleUpload.setEnabled(false);

        try {

            fileInputStream = new FileInputStream(planillaFile);

            workbook = new XSSFWorkbook(fileInputStream);

            sheet = workbook.getSheetAt(0);

            System.out.println("\n Total lineas en archivo=" + sheet.getLastRowNum());
            System.out.println("...INICIO...");

            Object itemId; int recordCount = 0;

            StringBuilder idccList = new StringBuilder("(''");
            StringBuilder idexList = new StringBuilder("(''");

            for (int linea = 1; linea <= sheet.getLastRowNum(); linea++) {

                try {
                    sheet.getRow(linea).getCell(0).getRawValue();
                }
                catch(Exception exNull) {
                    System.out.println("OUT...");
                    break;
                }

                idccList.append(",'").append(sheet.getRow(linea).getCell(0).getStringCellValue()).append("'");
                idexList.append(",'").append(sheet.getRow(linea).getCell(1).getStringCellValue()).append("'");

                recordCount++;

            } //endfor

            idccList.append(",'')");
            idexList.append(",'')");

            System.out.println("...FIN...");

            fillGrid(idccList.toString(), idexList.toString());

            Notification.show("Archivo cargado exitosamente! " + recordCount + " idex cargados.", Notification.Type.HUMANIZED_MESSAGE);

        } catch (Exception ex1) {
            new Notification("Error al intentar cargar archivo Excel IDEX.",
                    ex1.getMessage(),
                    Notification.Type.ERROR_MESSAGE)
                    .show(Page.getCurrent());
            ex1.printStackTrace();
            try {
                ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().rollback();
                ((SopdiUI) mainUI).databaseProvider.getCurrentConnection().setAutoCommit(true);
            } catch (java.sql.SQLException sqlE) {
                //
            }
        }
        singleUpload.setEnabled(true);
    }

}
