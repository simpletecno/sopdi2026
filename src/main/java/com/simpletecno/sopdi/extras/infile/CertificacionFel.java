package com.simpletecno.sopdi.extras.infile;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Envia un documento a Infile dejando registro de cada intento en certificado_fel_infile:
 * revisa bloqueos, registra el envio (ENVIANDO), envia, clasifica y guarda el resultado.
 */
public final class CertificacionFel {

    private static final Logger LOG = Logger.getLogger(CertificacionFel.class.getName());

    public enum Estado { CERTIFICADA, RECHAZADA, NO_ENVIADA, INDETERMINADA, BLOQUEADA }

    /** Llamada generar* de cada pantalla. */
    public interface EnvioFel {
        boolean enviar(InfileClient cliente);
    }

    public static final class Resultado {
        public final Estado estado;
        /** Id de la fila en certificado_fel_infile; 0 si se bloqueo. */
        public final long idRegistro;
        /** CodigoPartida del envio que bloquea; null si no se bloqueo. */
        public final String identificadorBloqueante;
        /** false si el resultado no se pudo guardar (la fila queda ENVIANDO). */
        public final boolean registrado;
        /** UUID certificado; null si no se certifico. */
        public final String uuid;

        private Resultado(Estado estado, long idRegistro, String identificadorBloqueante, boolean registrado, String uuid) {
            this.estado = estado;
            this.idRegistro = idRegistro;
            this.identificadorBloqueante = identificadorBloqueante;
            this.registrado = registrado;
            this.uuid = uuid;
        }
    }

    private CertificacionFel() {
    }

    /**
     * Certifica un documento dejando registro del intento.
     *
     * <p>Requiere una conexion en autocommit y un {@link InfileClient} nuevo, sin usar; si no, lanza
     * {@link IllegalStateException} antes de registrar o enviar nada.
     *
     * <p><b>Limitacion conocida (carrera entre sesiones):</b> la revision de bloqueo ({@code SELECT}) y el
     * registro {@code ENVIANDO} ({@code INSERT}) no son atomicos. Dos sesiones distintas que certifiquen el
     * mismo documento al mismo tiempo pueden pasar ambas la revision y enviar los dos, con lo que Infile
     * emitiria un DTE duplicado. Dentro de una misma sesion Vaadin no ocurre: el bloqueo de sesion serializa
     * las peticiones y la pantalla deshabilita el boton mientras procesa. Arreglo futuro posible: un
     * {@code GET_LOCK} de MariaDB con clave empresa + tipo + NIT + monto + referencia alrededor de la revision y
     * el registro, o un {@code SELECT ... FOR UPDATE} en una transaccion corta que incluya el {@code INSERT}.
     *
     * <p>El bloqueo considera filas {@code ENVIANDO} o {@code INDETERMINADA} y documentos certificados desde una
     * pantalla ({@code INGRESADO}/{@code ANULADO}) cuya contabilidad sigue pendiente ({@code ContabilizadoEn} nulo);
     * <b>no</b> considera documentos certificados y ya contabilizados. Cada pantalla tiene que conservar su propia
     * revision de "ya certificado" antes de llamar a este metodo.
     */
    public static Resultado certificar(Connection cnx, IntentoFel intento, InfileClient cliente, EnvioFel envio)
            throws SQLException {
        // 1. Con una transaccion abierta el registro ENVIANDO no seria visible ni durable.
        if (!cnx.getAutoCommit()) {
            throw new IllegalStateException("La conexión tiene una transacción abierta; no se envía a Infile");
        }
        // Un cliente usado conserva el resultado anterior: si generar* sale antes de reiniciarlo
        // (tipo no soportado), se registraria como certificado un documento que no se envio.
        if (cliente.getRespuesta() != null || cliente.getUltimoHttp() != 0 || cliente.getUltimoXml() != null) {
            throw new IllegalStateException("El InfileClient ya fue usado; cree uno nuevo por cada certificación");
        }

        // 2. Un envio en curso o incierto del mismo documento impide reenviarlo.
        String bloqueante = CertificadoFelRepositorio.bloqueante(cnx, intento);
        if (bloqueante != null) {
            return new Resultado(Estado.BLOQUEADA, 0, bloqueante, false, null);
        }

        // 3. Si falla, la SQLException sale sin haber enviado nada.
        long id = CertificadoFelRepositorio.registrarEnvio(cnx, intento);

        // 4. El resultado lo decide el estado del cliente, no el boolean ni la excepcion.
        try {
            envio.enviar(cliente);
        } catch (RuntimeException ex) {
            LOG.log(Level.SEVERE, "Error en el envio FEL " + intento.identificador, ex);
        }
        CertificacionResultado clasificado = cliente.getUltimoResultado();
        Estado estado = estado(clasificado.tipo);
        String uuid = null;
        if (estado == Estado.CERTIFICADA) {
            uuid = cliente.getUUID();
            if (uuid != null && uuid.isEmpty()) {
                uuid = null;
            }
        }

        // 5 y 6. Si no se puede guardar, la fila queda ENVIANDO (bloquea un reenvio) y no se relanza:
        // la pantalla tiene que mostrar el UUID.
        try {
            CertificadoFelRepositorio.registrarResultado(cnx, id, intento, clasificado, cliente);
        } catch (SQLException | RuntimeException ex) {
            LOG.log(Level.SEVERE, "DTE " + intento.tipoDocumento + " UUID=" + cliente.getUUID()
                    + " serie=" + cliente.getSerie() + " numero=" + cliente.getNumero()
                    + " sin registrar. Respuesta: " + cliente.getRespuesta(), ex);
            return new Resultado(estado, id, null, false, uuid);
        }
        return new Resultado(estado, id, null, true, uuid);
    }

    private static Estado estado(CertificacionResultado.Tipo tipo) {
        switch (tipo) {
            case CERTIFICADA:
                return Estado.CERTIFICADA;
            case RECHAZADA:
                return Estado.RECHAZADA;
            case LOCAL:
                return Estado.NO_ENVIADA;
            default:
                return Estado.INDETERMINADA;
        }
    }
}
