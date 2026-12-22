-- Configuración de pruebas FEL del API. Solo para ambientes locales/de prueba.
-- NO ejecutar en producción.
-- Sin fila para la empresa = modo REAL (comportamiento actual).
CREATE TABLE IF NOT EXISTS api_fel_prueba (
    IdEmpresa     INT          NOT NULL PRIMARY KEY,
    Modo          VARCHAR(10)  NOT NULL DEFAULT 'SIMULADO'  COMMENT 'SIMULADO o PRUEBA',
    Nit           VARCHAR(16)  NULL COMMENT 'NIT emisor de prueba (modo PRUEBA)',
    UsuarioApi    VARCHAR(64)  NULL,
    LlaveApi      VARCHAR(64)  NULL,
    UsuarioFirma  VARCHAR(64)  NULL,
    LlaveFirma    VARCHAR(64)  NULL,
    Actualizado   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
