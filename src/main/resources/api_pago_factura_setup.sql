-- Ejecutar explícitamente en el esquema de la aplicación antes de desplegar.
-- No se convierte ningún motor ni se alteran tablas de negocio.
DELIMITER //
CREATE PROCEDURE sopdi_preflight_pago_factura()
BEGIN
    IF (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE()
          AND table_name IN ('folio_codigo_partida','proveedor_cuentacorriente',
                             'contabilidad_partida','certificado_fel_infile')
          AND table_type = 'BASE TABLE' AND UPPER(engine) = 'INNODB') <> 4 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Faltan tablas de negocio InnoDB; detener despliegue';
    END IF;
END//
DELIMITER ;
CALL sopdi_preflight_pago_factura();
DROP PROCEDURE sopdi_preflight_pago_factura;

CREATE TABLE IF NOT EXISTS api_pago_factura_operacion (
    IdOperacion CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    IdEmpresa BIGINT NOT NULL,
    ClaveHash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    TransactionHash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    IdTransaction VARCHAR(128) NULL,
    RequestHash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    Solicitud LONGTEXT NOT NULL,
    Snapshot LONGTEXT NOT NULL,
    CodigoPartida VARCHAR(64) NOT NULL,
    Estado VARCHAR(40) NOT NULL,
    Resultado LONGTEXT NULL,
    Uuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    Mensaje VARCHAR(512) NOT NULL DEFAULT '',
    Version BIGINT NOT NULL DEFAULT 0,
    Creado TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    Actualizado TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_api_pago_clave (IdEmpresa, ClaveHash),
    UNIQUE KEY uq_api_pago_transaccion (IdEmpresa, TransactionHash),
    UNIQUE KEY uq_api_pago_uuid (IdEmpresa, Uuid),
    KEY ix_api_pago_estado (IdEmpresa, Estado, Actualizado)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS api_pago_factura_evento (
    IdEvento BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    IdOperacion CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    Estado VARCHAR(40) NOT NULL,
    Usuario VARCHAR(64) NOT NULL,
    Motivo TEXT NOT NULL,
    Evidencia LONGTEXT NULL,
    Creado TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_api_pago_evento (IdOperacion, IdEvento),
    CONSTRAINT fk_api_pago_evento FOREIGN KEY (IdOperacion)
        REFERENCES api_pago_factura_operacion (IdOperacion)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
