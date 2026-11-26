package com.simpletecno.sopdi.utilerias;

import java.sql.Connection;
import java.sql.SQLException;

/** Ejecuta un trabajo de base de datos como una sola transacción: todo se confirma o todo se revierte. */
public final class Transaccion {

    @FunctionalInterface
    public interface Trabajo<T> {
        T ejecutar(Connection cnx) throws Exception;
    }

    private Transaccion() {
    }

    /** Los avisos y cambios de UI van después de esta llamada, nunca dentro del trabajo. */
    public static <T> T ejecutar(Connection cnx, Trabajo<T> trabajo) throws Exception {
        // Una transacción anidada confirmaría a medias el trabajo externo.
        if (!cnx.getAutoCommit()) {
            throw new SQLException("Ya existe una transacción en esta conexión.");
        }
        cnx.setAutoCommit(false);
        try {
            T resultado = trabajo.ejecutar(cnx);
            cnx.commit();
            return resultado;
        } catch (Exception ex) {
            try {
                cnx.rollback();
            } catch (SQLException errorRollback) {
                ex.addSuppressed(errorRollback);
            }
            throw ex;
        } finally {
            cnx.setAutoCommit(true);
        }
    }
}
