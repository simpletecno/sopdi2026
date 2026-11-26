package com.simpletecno.sopdi.compras;

/** Identificadores del catálogo tipo_orden_compra que usa el formulario. */
enum TipoOrdenCompra {
    ESTIMACION("1"),
    COMPRA_PARCIAL("2"),
    CONSTRUCTORA("3"),
    EVENTUAL("4"),
    RECURRENTE("5");

    private final String id;

    TipoOrdenCompra(String id) {
        this.id = id;
    }

    String getId() {
        return id;
    }

    boolean coincide(Object idTipo) {
        return id.equals(idTipo);
    }

    /** Ambos tipos toman su distribución del detalle de costos. */
    static boolean usaDetalleCostos(Object idTipo) {
        return ESTIMACION.coincide(idTipo) || COMPRA_PARCIAL.coincide(idTipo);
    }
}
