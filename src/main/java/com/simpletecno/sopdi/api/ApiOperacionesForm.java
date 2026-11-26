package com.simpletecno.sopdi.api;

import com.simpletecno.sopdi.SopdiUI;
import com.simpletecno.sopdi.api.PagoFacturaStore.Operacion;
import com.vaadin.data.util.IndexedContainer;
import com.vaadin.ui.Button;
import com.vaadin.ui.CheckBox;
import com.vaadin.ui.Grid;
import com.vaadin.ui.HorizontalLayout;
import com.vaadin.ui.Label;
import com.vaadin.ui.NativeSelect;
import com.vaadin.ui.Notification;
import com.vaadin.ui.TextArea;
import com.vaadin.ui.TextField;
import com.vaadin.ui.UI;
import com.vaadin.ui.VerticalLayout;
import com.vaadin.ui.Window;
import com.vaadin.ui.themes.ValoTheme;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Revisión y conciliación de operaciones FEL de la empresa seleccionada. */
public final class ApiOperacionesForm extends Window {
    private final long idEmpresa;
    private final PagoFacturaService servicio = PagoFacturaService.produccion();
    private final IndexedContainer filas = new IndexedContainer();
    private final Grid operacionesGrid;
    private final NativeSelect filtroEstado = new NativeSelect("Estado");
    private final NativeSelect tipoResolucion = new NativeSelect("Resolución");
    private final TextArea detalle = new TextArea("Detalle y auditoría");
    private final TextArea evidencia = new TextArea("Evidencia");
    private final TextField motivo = new TextField("Motivo");
    private final CheckBox resultadoVerificado = new CheckBox(
            "Verifiqué con INFILE la emisión o la no emisión de esta operación");
    private final Map<String, Operacion> operaciones = new HashMap<>();
    private Operacion seleccionada;

    public ApiOperacionesForm(String empresa, String nombre) {
        idEmpresa = Long.parseLong(empresa);
        setCaption("Operaciones API — " + nombre);
        setModal(true);
        setWidth("1100px");
        setHeight("92%");
        center();

        operacionesGrid = construirTabla();
        if (!esAdministrador()) {
            setContent(new Label("Acceso exclusivo de administradores."));
            return;
        }

        HorizontalLayout filtros = construirFiltros();
        configurarCamposResolucion();

        Button registrar = new Button("Registrar resolución", evento -> registrarResolucion());
        registrar.addStyleName(ValoTheme.BUTTON_PRIMARY);
        operacionesGrid.addSelectionListener(evento -> cargarDetalle());

        VerticalLayout contenido = new VerticalLayout(
                filtros, operacionesGrid, detalle, tipoResolucion, motivo, evidencia, resultadoVerificado, registrar);
        contenido.setSpacing(true);
        contenido.setMargin(true);
        setContent(contenido);
        cargarOperaciones();
    }

    private Grid construirTabla() {
        filas.addContainerProperty("Transacción", String.class, "");
        filas.addContainerProperty("Estado", String.class, "");
        filas.addContainerProperty("Mensaje", String.class, "");

        Grid tabla = new Grid("Operaciones recientes", filas);
        tabla.setSizeFull();
        tabla.setHeight("220px");
        tabla.setSelectionMode(Grid.SelectionMode.SINGLE);
        return tabla;
    }

    private HorizontalLayout construirFiltros() {
        filtroEstado.addItems(
                "TODOS", "PREPARADA", "ENVIANDO", "INDETERMINADA", "CERTIFICADA",
                "COMPLETADA", "RECHAZADA", "INVALIDA", "REINTENTO_AUTORIZADO");
        filtroEstado.setNullSelectionAllowed(false);
        filtroEstado.setValue("TODOS");

        Button actualizar = new Button("Actualizar", evento -> cargarOperaciones());
        filtroEstado.addValueChangeListener(evento -> cargarOperaciones());

        HorizontalLayout filtros = new HorizontalLayout(filtroEstado, actualizar);
        filtros.setSpacing(true);
        return filtros;
    }

    private void configurarCamposResolucion() {
        detalle.setWidth("100%");
        detalle.setHeight("210px");
        detalle.setReadOnly(true);

        evidencia.setWidth("100%");
        evidencia.setHeight("150px");
        evidencia.setDescription(
                "DTE confirmado: respuesta JSON de INFILE con xml_certificado. No emisión: confirmación explícita de INFILE y referencia del caso.");
        motivo.setWidth("100%");

        tipoResolucion.addItems("DTE_CONFIRMADO", "NO_EMISION", "REANUDAR");
        tipoResolucion.setItemCaption("DTE_CONFIRMADO", "Registrar DTE confirmado y completar contabilidad");
        tipoResolucion.setItemCaption("NO_EMISION", "Registrar no emisión confirmada y habilitar reintento");
        tipoResolucion.setItemCaption("REANUDAR", "Completar contabilización de un DTE ya confirmado");
        tipoResolucion.setNullSelectionAllowed(false);
        tipoResolucion.setValue("DTE_CONFIRMADO");
    }

    private boolean esAdministrador() {
        return "ADMINISTRADOR".equals(((SopdiUI) UI.getCurrent()).sessionInformation.getStrUserProfile());
    }

    private void cargarOperaciones() {
        if (!esAdministrador()) {
            return;
        }

        try {
            seleccionada = null;
            operacionesGrid.deselectAll();
            filas.removeAllItems();
            operaciones.clear();

            String estado = (String) filtroEstado.getValue();
            for (Operacion operacion : servicio.store.listar(idEmpresa, "TODOS".equals(estado) ? null : estado)) {
                operaciones.put(operacion.id, operacion);
                filas.addItem(operacion.id);
                filas.getContainerProperty(operacion.id, "Transacción")
                        .setValue(operacion.transaction == null ? operacion.id : operacion.transaction);
                filas.getContainerProperty(operacion.id, "Estado").setValue(operacion.estado);
                filas.getContainerProperty(operacion.id, "Mensaje").setValue(operacion.mensaje);
            }

            detalle.setReadOnly(false);
            detalle.setValue("");
            detalle.setReadOnly(true);
        } catch (Exception excepcion) {
            Notification.show(
                    "No se pudieron cargar operaciones. Verifique la instalación y consulte soporte.",
                    Notification.Type.ERROR_MESSAGE);
        }
    }

    private void cargarDetalle() {
        if (!esAdministrador()) {
            return;
        }

        seleccionada = operaciones.get(operacionesGrid.getSelectedRow());
        if (seleccionada == null) {
            return;
        }

        try {
            JSONObject datos = new JSONObject(seleccionada.publico())
                    .put("version", seleccionada.version)
                    .put("solicitud", seleccionada.solicitud)
                    .put("datosFiscales", seleccionada.snapshot)
                    .put("eventos", new JSONArray(servicio.store.eventos(idEmpresa, seleccionada.id)));

            detalle.setReadOnly(false);
            detalle.setValue(datos.toString(2));
            detalle.setReadOnly(true);
            motivo.setValue("");
            evidencia.setValue("");
            resultadoVerificado.setValue(false);
        } catch (Exception excepcion) {
            Notification.show("No se pudo consultar el detalle.", Notification.Type.ERROR_MESSAGE);
        }
    }

    private void registrarResolucion() {
        if (!esAdministrador()) {
            Notification.show("Acceso exclusivo de administradores.");
            return;
        }
        if (seleccionada == null) {
            Notification.show("Seleccione una operación.");
            return;
        }

        String resolucion = (String) tipoResolucion.getValue();
        if (!"REANUDAR".equals(resolucion) && !resultadoVerificado.getValue()) {
            Notification.show("Debe verificar el resultado y su evidencia con INFILE.");
            return;
        }

        try {
            // La versión permite detectar si otro proceso modificó la operación
            // desde que el administrador la cargó en pantalla.
            servicio.resolver(
                    idEmpresa,
                    seleccionada.id,
                    seleccionada.version,
                    resolucion,
                    motivo.getValue(),
                    evidencia.getValue(),
                    ((SopdiUI) UI.getCurrent()).sessionInformation.getStrUserId(),
                    ((SopdiUI) UI.getCurrent()).sessionInformation.getStrUserProfile());

            Notification.show(
                    "Resolución registrada. Consulte el estado actualizado.",
                    Notification.Type.TRAY_NOTIFICATION);
            cargarOperaciones();
        } catch (IllegalArgumentException | SecurityException excepcion) {
            Notification.show(excepcion.getMessage(), Notification.Type.WARNING_MESSAGE);
        } catch (Exception excepcion) {
            Notification.show(
                    "No se pudo registrar la resolución. Actualice y consulte el estado antes de repetir.",
                    Notification.Type.ERROR_MESSAGE);
        }
    }
}
