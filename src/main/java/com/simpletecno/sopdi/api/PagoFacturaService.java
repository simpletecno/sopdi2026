package com.simpletecno.sopdi.api;

import com.simpletecno.sopdi.api.model.PagoYFactura;
import com.simpletecno.sopdi.extras.infile.CertificacionResultado;
import com.simpletecno.sopdi.api.PagoFacturaStore.Operacion;
import org.json.JSONObject;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * Coordina idempotencia, efectos remotos y finalización local sin recertificar.
 */
public final class PagoFacturaService {
    public interface Backend {
        JSONObject preparar(Connection conexion, JSONObject solicitud) throws Exception;

        String folio(Connection conexion, JSONObject solicitud) throws Exception;

        CertificacionResultado certificar(JSONObject snapshot, String codigo) throws Exception;

        void contabilizar(Connection conexion, Operacion operacion) throws Exception;

        void verificarEsquema(Connection conexion) throws Exception;

        void verificarEvidencia(JSONObject snapshot, JSONObject resultado) throws Exception;

        default String pdf(String uuid) {
            return null;
        }

        /** Permite decidir el PDF según la operación (por ejemplo, modo SIMULADO). */
        default String pdf(Operacion operacion, String uuid) {
            return pdf(uuid);
        }
    }

    public interface Candado extends AutoCloseable {
        boolean adquirido();

        void close() throws Exception;
    }

    public interface Candados {
        Candado abrir(String id) throws Exception;
    }

    public static final class Respuesta {
        public final int http;
        public final Map<String, Object> datos;

        Respuesta(int http, Map<String, Object> datos) {
            this.http = http;
            this.datos = datos;
        }

        public static Respuesta error(int http, String mensaje) {
            Map<String, Object> datosRespuesta = new LinkedHashMap<>();
            datosRespuesta.put("error", mensaje);
            return new Respuesta(http, datosRespuesta);
        }
    }

    private static final Logger LOG = Logger.getLogger(PagoFacturaService.class.getName());
    public final PagoFacturaStore store;
    private final Backend backend;
    private final Candados candados;

    public PagoFacturaService(PagoFacturaStore store, Backend backend, Candados candados) {
        this.store = store;
        this.backend = backend;
        this.candados = candados;
    }

    public static PagoFacturaService produccion() {
        PagoFacturaStore repositorio = new PagoFacturaStore(DbHelper::getConnection);
        return new PagoFacturaService(repositorio, new PagoFacturaBackend(), candadosJdbc(repositorio));
    }

    // Esta conexión conserva el bloqueo durante el envío. La contabilización
    // se confirma en otra conexión, después de que INFILE responda.
    public static Candados candadosJdbc(PagoFacturaStore repositorio) {
        return id -> {
            Connection conexion = repositorio.conexiones.abrir();
            try {
                boolean tomado;
                try (PreparedStatement sentencia = conexion.prepareStatement("SELECT GET_LOCK(?,0)")) {
                    sentencia.setString(1, "sopdi:fel:" + id);
                    try (ResultSet filas = sentencia.executeQuery()) {
                        tomado = filas.next() && filas.getInt(1) == 1;
                    }
                }
                final boolean adquirido = tomado;
                return new Candado() {
                    public boolean adquirido() {
                        return adquirido;
                    }

                    public void close() throws Exception {
                        try {
                            if (adquirido) {
                                try (PreparedStatement sentencia = conexion.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                                    sentencia.setString(1, "sopdi:fel:" + id);
                                    sentencia.executeQuery().close();
                                }
                            }
                        } finally {
                            conexion.close();
                        }
                    }
                };
            } catch (Exception excepcion) {
                conexion.close();
                throw excepcion;
            }
        };
    }

    public static long empresa(Long solicitada, Long empresaClave) {
        if (solicitada == null || solicitada <= 0) {
            throw new IllegalArgumentException("idEmpresa es obligatorio y positivo");
        }
        if (empresaClave != null && !empresaClave.equals(solicitada)) {
            throw new SecurityException("La empresa no corresponde a la API key");
        }
        return solicitada;
    }

    public Respuesta enviar(PagoYFactura pago, String claveIdempotencia, Long empresaClave) {
        try {
            if (pago == null) {
                throw new IllegalArgumentException("El cuerpo es obligatorio");
            }
            long empresa = empresa(pago.getIdEmpresa(), empresaClave);
            JSONObject solicitud = PagoFacturaValidacion.solicitud(pago);
            String hashClave = claveIdempotencia == null ? null : PagoFacturaValidacion.hash(PagoFacturaValidacion.referencia(claveIdempotencia));
            String referenciaExterna = solicitud.optString("idTransaction", null);
            String hashReferencia = referenciaExterna == null ? null : PagoFacturaValidacion.hash(referenciaExterna);
            String hashSolicitud = PagoFacturaValidacion.hash(PagoFacturaValidacion.canonico(solicitud));
            Operacion previa;
            try (Connection conexion = store.conexiones.abrir()) {
                previa = store.buscar(conexion, empresa, hashClave, hashReferencia);
            }
            if (previa == null) {
                try {
                    // La reserva del folio se revierte si no se guarda la operación.
                    previa = store.transaccion(conexion -> {
                        backend.verificarEsquema(conexion);
                        JSONObject snapshot = backend.preparar(conexion, solicitud);
                        Operacion operacion = new Operacion();
                        operacion.id = UUID.randomUUID().toString();
                        operacion.empresa = empresa;
                        operacion.clave = hashClave;
                        operacion.transactionHash = hashReferencia;
                        operacion.transaction = referenciaExterna;
                        operacion.hash = hashSolicitud;
                        operacion.solicitud = solicitud;
                        operacion.snapshot = snapshot;
                        operacion.codigo = backend.folio(conexion, solicitud);
                        operacion.estado = "PREPARADA";
                        operacion.mensaje = "Preparada para certificar";
                        store.insertar(conexion, operacion);
                        return operacion;
                    });
                } catch (SQLException errorInsercion) {
                    // Otra solicitud pudo ganar la carrera entre la consulta y la inserción.
                    try (Connection conexion = store.conexiones.abrir()) {
                        previa = store.buscar(conexion, empresa, hashClave, hashReferencia);
                    }
                    if (previa == null) {
                        throw errorInsercion;
                    }
                }
            }
            if (!previa.hash.equals(hashSolicitud) || !Objects.equals(previa.clave, hashClave)) {
                return Respuesta.error(409, "La clave o idTransaction ya existe con otra clave o datos distintos");
            }
            return procesar(empresa, previa.id);
        } catch (SecurityException excepcion) {
            return Respuesta.error(403, excepcion.getMessage());
        } catch (PagoFacturaStore.Conflicto excepcion) {
            return Respuesta.error(409, excepcion.getMessage());
        } catch (IllegalArgumentException excepcion) {
            return Respuesta.error(400, excepcion.getMessage());
        } catch (Exception excepcion) {
            LOG.warning("No se pudo preparar una operación FEL: " + excepcion.getClass().getSimpleName());
            return Respuesta.error(500, "No se pudo preparar la operación; consulte por su referencia antes de reenviar");
        }
    }

    private Operacion transicion(long empresa, String id, String estado, String mensaje, String resultado) throws Exception {
        return store.transaccion(conexion -> {
            Operacion operacion = store.obtener(conexion, empresa, id, true);
            store.estado(conexion, operacion, estado, mensaje, resultado, "SISTEMA", mensaje, resultado);
            return operacion;
        });
    }

    public Respuesta procesar(long empresa, String id) throws Exception {
        try (Candado candado = candados.abrir(id)) {
            Operacion operacion = store.obtener(empresa, id);
            if (operacion == null) {
                return Respuesta.error(404, "Operación no encontrada");
            }
            if (!candado.adquirido()) {
                return respuesta(operacion, "COMPLETADA".equals(operacion.estado) ? 200 : 202);
            }
            // Un envío interrumpido puede haber emitido el DTE. Recuperar el
            // bloqueo permite revisar el caso, pero no repetir la certificación.
            if ("ENVIANDO".equals(operacion.estado)) {
                operacion = transicion(empresa, id, "INDETERMINADA", "Envío interrumpido; requiere conciliación", operacion.resultado);
            } else if ("PREPARADA".equals(operacion.estado) || "REINTENTO_AUTORIZADO".equals(operacion.estado)) {
                operacion = transicion(empresa, id, "ENVIANDO", "Certificación en curso", null);
                final long versionEnvio = operacion.version;
                CertificacionResultado resultadoRemoto;
                try {
                    resultadoRemoto = backend.certificar(operacion.snapshot, operacion.codigo);
                } catch (Exception excepcion) {
                    resultadoRemoto = new CertificacionResultado(CertificacionResultado.Tipo.INDETERMINADA, null);
                }
                String respuestaRemota = quitarPdf(resultadoRemoto.respuesta);
                String estado;
                String mensaje;
                if (resultadoRemoto.tipo == CertificacionResultado.Tipo.CERTIFICADA) {
                    estado = "CERTIFICADA";
                    mensaje = "DTE confirmado; contabilización pendiente";
                } else if (resultadoRemoto.tipo == CertificacionResultado.Tipo.RECHAZADA) {
                    estado = "RECHAZADA";
                    mensaje = "Rechazo explícito del certificador";
                } else if (resultadoRemoto.tipo == CertificacionResultado.Tipo.LOCAL) {
                    estado = "INVALIDA";
                    mensaje = "Validación local; no se envió el DTE";
                } else {
                    estado = "INDETERMINADA";
                    mensaje = "Resultado remoto indeterminado; requiere conciliación";
                }
                // Se guarda el resultado antes de contabilizar para poder
                // recuperar las escrituras locales si alguna falla.
                operacion = store.transaccion(conexion -> {
                    Operacion actual = store.obtener(conexion, empresa, id, true);
                    if (actual.version != versionEnvio || !"ENVIANDO".equals(actual.estado)) {
                        throw new SQLException("El intento perdió su autorización");
                    }
                    store.estado(conexion, actual, estado, mensaje, respuestaRemota, "SISTEMA", mensaje, respuestaRemota);
                    return actual;
                });
            }
            if ("CERTIFICADA".equals(operacion.estado)) {
                operacion = completar(empresa, id);
            }
            return respuesta(operacion, estadoHttp(operacion.estado));
        }
    }

    private Operacion completar(long empresa, String id) throws Exception {
        try {
            return store.transaccion(conexion -> {
                Operacion operacion = store.obtener(conexion, empresa, id, true);
                if (!"CERTIFICADA".equals(operacion.estado)) {
                    return operacion;
                }
                backend.verificarEsquema(conexion);
                // El estado COMPLETADA se confirma junto con las tres escrituras.
                backend.contabilizar(conexion, operacion);
                store.estado(conexion, operacion, "COMPLETADA", "Factura certificada y contabilizada exitosamente", operacion.resultado, "SISTEMA", "Contabilización finalizada", null);
                return operacion;
            });
        } catch (Exception excepcion) {
            LOG.warning("Contabilización pendiente en operación " + id + ": " + excepcion.getClass().getSimpleName());
            return store.obtener(empresa, id);
        }
    }

    public Respuesta consultar(long empresa, String id, String transaction) throws Exception {
        Operacion operacion;
        if (id != null) {
            operacion = store.obtener(empresa, id);
        } else {
            PagoFacturaValidacion.referencia(transaction);
            if (transaction == null) {
                throw new IllegalArgumentException("idTransaction es obligatorio");
            }
            try (Connection conexion = store.conexiones.abrir()) {
                operacion = store.buscar(conexion, empresa, null, PagoFacturaValidacion.hash(transaction));
            }
        }
        return operacion == null ? Respuesta.error(404, "Operación no encontrada") : new Respuesta(200, operacion.publico());
    }

    private Respuesta respuesta(Operacion operacion, int http) {
        Map<String, Object> datosRespuesta = operacion.publico();
        if (http == 200 && "COMPLETADA".equals(operacion.estado)) {
            String pdf = backend.pdf(operacion, (String) datosRespuesta.get("uuid"));
            if (pdf != null) {
                datosRespuesta.put("pdfBase64", pdf);
            }
        }
        return new Respuesta(http, datosRespuesta);
    }

    private static int estadoHttp(String estado) {
        if ("COMPLETADA".equals(estado)) {
            return 200;
        }
        if ("RECHAZADA".equals(estado)) {
            return 422;
        }
        if ("INVALIDA".equals(estado)) {
            return 400;
        }
        return 202;
    }

    private static String quitarPdf(String respuestaRemota) {
        if (respuestaRemota == null) {
            return null;
        }
        try {
            JSONObject j = new JSONObject(respuestaRemota);
            j.remove("pdfBase64");
            return j.toString();
        } catch (RuntimeException excepcion) {
            return respuestaRemota;
        }
    }

    /**
     * Solo la interfaz administrativa invoca estas acciones; no existe ruta REST de resolución.
     */
    public void resolver(long empresa, String id, long version, String accion, String motivo, String evidencia, String usuario, String perfil) throws Exception {
        if (!"ADMINISTRADOR".equals(perfil) || usuario == null || usuario.isBlank()) {
            throw new SecurityException("Acceso exclusivo de administrador");
        }
        if (motivo == null || motivo.isBlank() || evidencia == null || evidencia.isBlank()) {
            throw new IllegalArgumentException("Motivo y evidencia son obligatorios");
        }
        if (!Arrays.asList("DTE_CONFIRMADO", "NO_EMISION", "REANUDAR").contains(accion)) {
            throw new IllegalArgumentException("Acción inválida");
        }
        try (Candado candado = candados.abrir(id)) {
            if (!candado.adquirido()) {
                throw new IllegalArgumentException("Hay un envío o resolución activo");
            }
            store.transaccion(conexion -> {
                Operacion operacion = store.obtener(conexion, empresa, id, true);
                if (operacion == null) {
                    throw new IllegalArgumentException("Operación no encontrada");
                }
                if (operacion.version != version) {
                    throw new IllegalArgumentException("La operación cambió; vuelva a consultar");
                }
                if ("ENVIANDO".equals(operacion.estado)) {
                    store.estado(conexion, operacion, "INDETERMINADA", "Envío interrumpido; revisión administrativa", operacion.resultado, usuario, motivo, evidencia);
                }
                if ("REANUDAR".equals(accion)) {
                    if (!"CERTIFICADA".equals(operacion.estado)) {
                        throw new IllegalArgumentException("Solo se reanuda una certificación confirmada");
                    }
                    store.evento(conexion, operacion, usuario, motivo, evidencia);
                } else {
                    if (!Arrays.asList("INDETERMINADA", "RECHAZADA", "INVALIDA").contains(operacion.estado)) {
                        throw new IllegalArgumentException("El estado no permite esa resolución");
                    }
                    if ("DTE_CONFIRMADO".equals(accion)) {
                        JSONObject datosDte = new JSONObject(evidencia);
                        CertificacionResultado.validarDte(datosDte);
                        backend.verificarEvidencia(operacion.snapshot, datosDte);
                        store.estado(conexion, operacion, "CERTIFICADA", "DTE confirmado por conciliación", quitarPdf(datosDte.toString()), usuario, motivo, evidencia);
                    } else {
                        // La confirmación de no emisión habilita el siguiente POST.
                        store.estado(conexion, operacion, "REINTENTO_AUTORIZADO", "No emisión confirmada; reintento explícito autorizado", null, usuario, motivo, evidencia);
                    }
                }
                return null;
            });
            Operacion operacion = store.obtener(empresa, id);
            if ("CERTIFICADA".equals(operacion.estado)) {
                completar(empresa, id);
            }
        }
    }
}
