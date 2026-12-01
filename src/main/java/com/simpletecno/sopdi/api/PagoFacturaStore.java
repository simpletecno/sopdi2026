package com.simpletecno.sopdi.api;

import org.json.JSONObject;

import java.sql.*;
import java.util.*;

/**
 * Persistencia de operaciones; cada transición y su evento comparten transacción.
 */
public final class PagoFacturaStore {
    public static final class Conflicto extends IllegalArgumentException {
        public Conflicto(String mensaje) {
            super(mensaje);
        }
    }

    public interface Conexiones {
        Connection abrir() throws Exception;
    }

    public interface Trabajo<T> {
        T ejecutar(Connection conexion) throws Exception;
    }

    public final Conexiones conexiones;

    public PagoFacturaStore(Conexiones conexiones) {
        this.conexiones = conexiones;
    }

    public <T> T transaccion(Trabajo<T> trabajo) throws Exception {
        try (Connection conexion = conexiones.abrir()) {
            conexion.setAutoCommit(false);
            try {
                T resultadoTrabajo = trabajo.ejecutar(conexion);
                conexion.commit();
                return resultadoTrabajo;
            } catch (Exception excepcion) {
                try {
                    conexion.rollback();
                } catch (Exception errorRollback) {
                    excepcion.addSuppressed(errorRollback);
                }
                throw excepcion;
            }
        }
    }

    public static final class Operacion {
        public String id;
        public String estado;
        public String codigo;
        public String hash;
        public String clave;
        public String transactionHash;
        public String transaction;
        public String resultado;
        public String mensaje;
        public long empresa;
        public long version;
        public JSONObject solicitud;
        public JSONObject snapshot;

        public Map<String, Object> publico() {
            Map<String, Object> registros = new LinkedHashMap<>();
            registros.put("idOperacion", id);
            registros.put("estado", estado);
            registros.put("codigoPartida", codigo);
            registros.put("codigo", "COMPLETADA".equals(estado) ? 1 : 0);
            String modo = snapshot == null ? "REAL" : snapshot.optString("modoFel", "REAL");
            registros.put("mensaje", "PRUEBA".equals(modo) || "SIMULADO".equals(modo) ? "[" + modo + "] " + mensaje : mensaje);
            if (transaction != null) {
                registros.put("idTransaction", transaction);
            }
            if (resultado != null && ("CERTIFICADA".equals(estado) || "COMPLETADA".equals(estado))) {
                JSONObject json = new JSONObject(resultado);
                registros.put("uuid", json.getString("uuid"));
                registros.put("serie", json.getString("serie").replace("*", ""));
                registros.put("numero", json.getLong("numero"));
            }
            return registros;
        }
    }

    private Operacion leerOperacion(ResultSet fila) throws Exception {
        Operacion operacion = new Operacion();
        operacion.id = fila.getString("IdOperacion");
        operacion.empresa = fila.getLong("IdEmpresa");
        operacion.clave = fila.getString("ClaveHash");
        operacion.transactionHash = fila.getString("TransactionHash");
        operacion.transaction = fila.getString("IdTransaction");
        operacion.hash = fila.getString("RequestHash");
        operacion.codigo = fila.getString("CodigoPartida");
        operacion.estado = fila.getString("Estado");
        operacion.resultado = fila.getString("Resultado");
        operacion.mensaje = fila.getString("Mensaje");
        operacion.version = fila.getLong("Version");
        operacion.solicitud = new JSONObject(fila.getString("Solicitud"));
        operacion.snapshot = new JSONObject(fila.getString("Snapshot"));
        return operacion;
    }

    public Operacion buscar(Connection conexion, long empresa, String clave, String transactionHash) throws Exception {
        String sql = "SELECT * FROM api_pago_factura_operacion"
                + " WHERE IdEmpresa=? AND (ClaveHash=? OR TransactionHash=?)";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setLong(1, empresa);
            sentencia.setString(2, clave);
            sentencia.setString(3, transactionHash);
            try (ResultSet filas = sentencia.executeQuery()) {
                if (!filas.next()) {
                    return null;
                }
                Operacion operacion = leerOperacion(filas);
                if (filas.next()) {
                    throw new Conflicto("La clave y la transacción identifican operaciones distintas");
                }
                return operacion;
            }
        }
    }

    public Operacion obtener(Connection conexion, long empresa, String id, boolean bloquearFila) throws Exception {
        String sql = "SELECT * FROM api_pago_factura_operacion WHERE IdEmpresa=? AND IdOperacion=?"
                + (bloquearFila ? " FOR UPDATE" : "");
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setLong(1, empresa);
            sentencia.setString(2, id);
            try (ResultSet filas = sentencia.executeQuery()) {
                return filas.next() ? leerOperacion(filas) : null;
            }
        }
    }

    public Operacion obtener(long empresa, String id) throws Exception {
        try (Connection conexion = conexiones.abrir()) {
            return obtener(conexion, empresa, id, false);
        }
    }

    public List<Operacion> listar(long empresa, String estado) throws Exception {
        try (Connection conexion = conexiones.abrir(); PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT * FROM api_pago_factura_operacion WHERE IdEmpresa=?"
                        + (estado == null || estado.isBlank() ? "" : " AND Estado=?")
                        + " ORDER BY Actualizado DESC LIMIT 200")) {
            sentencia.setLong(1, empresa);
            if (estado != null && !estado.isBlank()) {
                sentencia.setString(2, estado);
            }
            List<Operacion> registros = new ArrayList<>();
            try (ResultSet filas = sentencia.executeQuery()) {
                while (filas.next()) {
                    registros.add(leerOperacion(filas));
                }
            }
            return registros;
        }
    }

    public void insertar(Connection conexion, Operacion operacion) throws Exception {
        try (PreparedStatement sentencia = conexion.prepareStatement("INSERT INTO api_pago_factura_operacion "
                + "(IdOperacion,IdEmpresa,ClaveHash,TransactionHash,IdTransaction,"
                + "RequestHash,Solicitud,Snapshot,CodigoPartida,Estado,Mensaje)"
                + " VALUES (?,?,?,?,?,?,?,?,?,?,?)")) {
            Object[] valores = {operacion.id, operacion.empresa, operacion.clave, operacion.transactionHash, operacion.transaction, operacion.hash,
                    PagoFacturaValidacion.canonico(operacion.solicitud), PagoFacturaValidacion.canonico(operacion.snapshot), operacion.codigo, operacion.estado, operacion.mensaje};
            for (int i = 0; i < valores.length; i++) {
                sentencia.setObject(i + 1, valores[i]);
            }
            sentencia.executeUpdate();
        }
        evento(conexion, operacion, "SISTEMA", "Operación validada y folio reservado", null);
    }

    public void estado(Connection conexion, Operacion operacion, String estado, String mensaje, String resultado, String usuario, String motivo, String evidencia) throws Exception {
        String uuid = null;
        if (resultado != null && ("CERTIFICADA".equals(estado) || "COMPLETADA".equals(estado))) {
            uuid = new JSONObject(resultado).getString("uuid").toLowerCase(Locale.ROOT);
        }
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "UPDATE api_pago_factura_operacion"
                        + " SET Estado=?,Mensaje=?,Resultado=?,Uuid=?,Version=Version+1,Actualizado=CURRENT_TIMESTAMP"
                        + " WHERE IdEmpresa=? AND IdOperacion=? AND Version=?")) {
            sentencia.setString(1, estado);
            sentencia.setString(2, mensaje);
            sentencia.setString(3, resultado);
            sentencia.setString(4, uuid);
            sentencia.setLong(5, operacion.empresa);
            sentencia.setString(6, operacion.id);
            sentencia.setLong(7, operacion.version);
            if (sentencia.executeUpdate() != 1) {
                throw new SQLException("La operación cambió; vuelva a consultar");
            }
        }
        // El UPDATE y el evento usan la transacción de quien solicita el cambio.
        operacion.estado = estado;
        operacion.mensaje = mensaje;
        operacion.resultado = resultado;
        operacion.version++;
        evento(conexion, operacion, usuario, motivo, evidencia);
    }

    public void evento(Connection conexion, Operacion operacion, String usuario, String motivo, String evidencia) throws Exception {
        String sql = "INSERT INTO api_pago_factura_evento (IdOperacion,Estado,Usuario,Motivo,Evidencia)"
                + " VALUES (?,?,?,?,?)";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, operacion.id);
            sentencia.setString(2, operacion.estado);
            sentencia.setString(3, usuario);
            sentencia.setString(4, motivo);
            sentencia.setString(5, evidencia);
            sentencia.executeUpdate();
        }
    }

    public List<Map<String, Object>> eventos(long empresa, String id) throws Exception {
        try (Connection conexion = conexiones.abrir(); PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT e.IdEvento,e.Estado,e.Usuario,e.Motivo,e.Evidencia,e.Creado"
                        + " FROM api_pago_factura_evento e"
                        + " JOIN api_pago_factura_operacion o ON o.IdOperacion=e.IdOperacion"
                        + " WHERE o.IdEmpresa=? AND o.IdOperacion=?"
                        + " ORDER BY e.IdEvento")) {
            sentencia.setLong(1, empresa);
            sentencia.setString(2, id);
            List<Map<String, Object>> registros = new ArrayList<>();
            try (ResultSet filas = sentencia.executeQuery()) {
                while (filas.next()) {
                    Map<String, Object> registroEvento = new LinkedHashMap<>();
                    for (int i = 1; i <= 6; i++) {
                        registroEvento.put(filas.getMetaData().getColumnLabel(i), filas.getString(i));
                    }
                    registros.add(registroEvento);
                }
            }
            return registros;
        }
    }
}
