package com.simpletecno.sopdi.utilerias;

import com.vaadin.data.util.IndexedContainer;
import com.vaadin.data.util.filter.SimpleStringFilter;
import com.vaadin.ui.ComboBox;
import com.vaadin.ui.Grid;
import com.vaadin.ui.TextField;
import com.vaadin.ui.themes.ValoTheme;

import java.util.HashSet;
import java.util.Set;

/**
 * Filtros de cabecera para Grid de Vaadin. Movido sin cambios desde {@link Utileria};
 * los métodos de {@link Utileria} con el mismo nombre delegan aquí.
 */
public final class FiltrosGrid {

    private FiltrosGrid() {
    }

    /**
     * Agreaga un filtro de Texto a una columna de un Grid
     *
     * @param filterRow fila de Filto
     * @param property  propiedad de la columna
     * @param container container del grid
     * @param size      largo del input del filtro
     */
    public static void addTextFilter(Grid.HeaderRow filterRow, String property, IndexedContainer container, int size) {

        Grid.HeaderCell cell1 = filterRow.getCell(property);

        TextField filterField1 = new TextField();

        filterField1.addStyleName(ValoTheme.TEXTFIELD_TINY);

        filterField1.setInputPrompt("Filtrar por " + property);
        if (0 < size) {
            filterField1.setColumns(size);
        } else {
            filterField1.setWidth("85%");
        }
        filterField1.addTextChangeListener(change -> {
                    container.removeContainerFilters(property);
                    // (Re)create the filter if necessary
                    if (!change.getText().isEmpty()) {
                        container.addContainerFilter(
                                new SimpleStringFilter(property,
                                        change.getText(), true, false));
                    }
                }
        );
        cell1.setComponent(filterField1);
    }

    /**
     * Agreaga un ComboBox de filtro a una columna de un Grid
     *
     * @param filterRow fila de Filto
     * @param property  propiedad de la columna
     * @param container container del grid
     */
    public static void addComboFilter(Grid.HeaderRow filterRow, String property, IndexedContainer container) {

        Grid.HeaderCell cell = filterRow.getCell(property);

        ComboBox comboFilter = new ComboBox();
        comboFilter.setInputPrompt("Filtrar por " + property);
        comboFilter.setNullSelectionAllowed(true);
        comboFilter.setTextInputAllowed(false); // Opcional: evita que escriban valores libres
        comboFilter.addStyleName(ValoTheme.COMBOBOX_TINY);
        comboFilter.setWidth("100%");

        // Agrega valores únicos de la columna al ComboBox
        Set<Object> uniqueValues = new HashSet<>();
        for (Object itemId : container.getItemIds()) {
            Object value = container.getContainerProperty(itemId, property).getValue();
            if (value != null && !uniqueValues.contains(value)) {
                uniqueValues.add(value);
                comboFilter.addItem(value);
            }
        }

        // Listener para aplicar el filtro cuando el valor cambia
        comboFilter.addValueChangeListener(event -> {
            container.removeContainerFilters(property);
            Object selected = comboFilter.getValue();
            if (selected != null) {
                container.addContainerFilter(new SimpleStringFilter(property, selected.toString(), true, false));
            }
        });

        // Colocar el ComboBox en la cabecera
        cell.setComponent(comboFilter);
    }
}
