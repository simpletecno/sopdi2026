package com.simpletecno.sopdi.api;

import com.fasterxml.jackson.databind.*;
import com.simpletecno.sopdi.extras.infile.*;
import com.simpletecno.sopdi.utilerias.Utileria;
import org.json.*;
import org.w3c.dom.*;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.sql.*;
import java.time.*;
import java.util.*;

/**
 * Adaptador JDBC/INFILE. El snapshot fiscal no contiene credenciales.
 */
public final class PagoFacturaBackend implements PagoFacturaService.Backend {
    private static final ObjectMapper JSON = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private static final BigDecimal CERO = new BigDecimal("0.00");

    private static JSONObject leerFila(ResultSet resultado) throws Exception {
        JSONObject registro = new JSONObject();
        for (int i = 1; i <= resultado.getMetaData().getColumnCount(); i++) {
            registro.put(resultado.getMetaData().getColumnLabel(i), resultado.getObject(i) == null ? "" : resultado.getObject(i));
        }
        return registro;
    }

    private static JSONObject consultarRegistroUnico(Connection conexion, String sql, Object... valores) throws Exception {
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            for (int i = 0; i < valores.length; i++) {
                sentencia.setObject(i + 1, valores[i]);
            }
            try (ResultSet resultado = sentencia.executeQuery()) {
                if (!resultado.next()) {
                    throw new IllegalArgumentException("No existe la configuración o ficha requerida");
                }
                JSONObject registro = leerFila(resultado);
                if (resultado.next()) {
                    throw new IllegalArgumentException("Configuración o ficha duplicada");
                }
                return registro;
            }
        }
    }

    private static String texto(JSONObject registro, String nombreCampo) {
        return registro.optString(nombreCampo, "").trim();
    }

    private static Emisor emisor(JSONObject datosEmpresa) {
        return new Emisor(texto(datosEmpresa, "Nit"), texto(datosEmpresa, "Empresa"), texto(datosEmpresa, "CorreoContacto"),
                new Direccion(texto(datosEmpresa, "DireccionFactura"), texto(datosEmpresa, "CodigoPostal"), texto(datosEmpresa, "NombreDepartamento"), texto(datosEmpresa, "NombreMunicipio"), texto(datosEmpresa, "Pais")),
                texto(datosEmpresa, "AfiliacionIVA"), "1", texto(datosEmpresa, "NombreCorto"), texto(datosEmpresa, "InfileUsuarioApi"), texto(datosEmpresa, "InfileLlaveApi"),
                texto(datosEmpresa, "InfileUsuarioFirma"), texto(datosEmpresa, "InfileLlaveFirma"), texto(datosEmpresa, "TipoPersoneria"));
    }

    public void verificarEsquema(Connection conexion) throws Exception {
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT COUNT(*)"
                        + " FROM information_schema.tables"
                        + " WHERE table_schema=DATABASE() AND table_type='BASE TABLE' AND UPPER(engine)='INNODB'"
                        + " AND table_name IN ('folio_codigo_partida','proveedor_cuentacorriente',"
                        + "'contabilidad_partida','certificado_fel_infile','api_pago_factura_operacion','api_pago_factura_evento')");
             ResultSet filas = sentencia.executeQuery()) {
            if (!filas.next() || filas.getInt(1) != 6) {
                throw new SQLException("Ejecute api_pago_factura_setup.sql y verifique los motores InnoDB antes de certificar");
            }
        }
        verificarIndice(conexion, "api_pago_factura_operacion", Arrays.asList("idoperacion"));
        verificarIndice(conexion, "api_pago_factura_operacion", Arrays.asList("idempresa", "clavehash"));
        verificarIndice(conexion, "api_pago_factura_operacion", Arrays.asList("idempresa", "transactionhash"));
        verificarIndice(conexion, "api_pago_factura_operacion", Arrays.asList("idempresa", "uuid"));
        verificarIndice(conexion, "folio_codigo_partida", Arrays.asList("idempresa", "fecha", "tipo"));
    }

    private static void verificarIndice(Connection conexion, String tabla, List<String> columnas) throws Exception {
        Map<String, SortedMap<Short, String>> indices = new HashMap<>();
        try (ResultSet resultado = conexion.getMetaData().getIndexInfo(conexion.getCatalog(), null, tabla, true, false)) {
            while (resultado.next()) {
                String nombre = resultado.getString("INDEX_NAME");
                String columna = resultado.getString("COLUMN_NAME");
                if (nombre != null && columna != null && !resultado.getBoolean("NON_UNIQUE")) {
                    indices.computeIfAbsent(nombre, propiedad -> new TreeMap<>()).put(resultado.getShort("ORDINAL_POSITION"), columna.toLowerCase(Locale.ROOT));
                }
            }
        }
        for (SortedMap<Short, String> indice : indices.values()) {
            if (new ArrayList<>(indice.values()).equals(columnas)) {
                return;
            }
        }
        throw new SQLException("Falta índice único requerido en " + tabla + ": " + columnas);
    }

    private static void cuenta(Connection conexion, long empresa, String idNomenclatura) throws Exception {
        if (idNomenclatura == null || idNomenclatura.isBlank()) {
            throw new IllegalArgumentException("Cuenta contable no configurada");
        }
        consultarRegistroUnico(conexion,
                "SELECT IdNomenclatura"
                        + " FROM contabilidad_nomenclatura_empresa"
                        + " WHERE IdEmpresa=? AND CAST(IdNomenclatura AS CHAR)=? AND Estatus='HABILITADA'", empresa, idNomenclatura);
    }

    public static JSONObject cliente(Connection conexion, long empresa, String id) throws Exception {
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT IdEmpresa,IDProveedor,Codigo,NIT,Nombre,Email,Direccion,EsCliente,Inhabilitado"
                        + " FROM proveedor_empresa"
                        + " WHERE IdEmpresa=?"
                        + " AND BINARY CAST(IDProveedor AS CHAR)=BINARY ?")) {
            sentencia.setLong(1, empresa);
            sentencia.setString(2, id);
            try (ResultSet resultado = sentencia.executeQuery()) {
                if (!resultado.next()) {
                    throw new IllegalArgumentException("Cliente no asociado a esta empresa");
                }
                if (resultado.getInt("EsCliente") != 1 || resultado.getInt("Inhabilitado") != 0) {
                    throw new IllegalArgumentException("La ficha no es un cliente habilitado");
                }
                JSONObject registro = clienteJson(resultado);
                if (resultado.next()) {
                    throw new IllegalArgumentException("Cliente duplicado dentro de la empresa");
                }
                if (registro.getString("nit").isBlank() || registro.getString("nombre").isBlank()) {
                    throw new IllegalArgumentException("NIT y nombre fiscal son obligatorios");
                }
                return registro;
            }
        }
    }

    private static JSONObject clienteJson(ResultSet resultado) throws Exception {
        return new JSONObject().put("idEmpresa", resultado.getLong("IdEmpresa")).put("idProveedor", resultado.getString("IDProveedor"))
                .put("codigo", resultado.getString("Codigo")).put("nit", resultado.getString("NIT") == null ? "" : resultado.getString("NIT"))
                .put("nombre", resultado.getString("Nombre") == null ? "" : resultado.getString("Nombre"))
                .put("email", resultado.getString("Email") == null ? "" : resultado.getString("Email"))
                .put("direccion", resultado.getString("Direccion") == null ? "" : resultado.getString("Direccion"));
    }

    public static List<Map<String, Object>> clientes(Connection conexion, long empresa, String nit, int pagina, int tamano) throws Exception {
        List<Map<String, Object>> salida = new ArrayList<>();
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT IdEmpresa,IDProveedor,Codigo,NIT,Nombre,Email,Direccion"
                        + " FROM proveedor_empresa"
                        + " WHERE IdEmpresa=? AND EsCliente=1 AND Inhabilitado=0 AND UPPER(REPLACE(TRIM(NIT),'-',''))=?"
                        + " ORDER BY IDProveedor"
                        + " LIMIT ? OFFSET ?")) {
            sentencia.setLong(1, empresa);
            sentencia.setString(2, PagoFacturaValidacion.nit(nit));
            sentencia.setInt(3, tamano);
            sentencia.setLong(4, (long) (pagina - 1) * tamano);
            try (ResultSet resultado = sentencia.executeQuery()) {
                while (resultado.next()) {
                    salida.add(clienteJson(resultado).toMap());
                }
            }
        }
        return salida;
    }

    // Se guarda la configuración fiscal usada en el envío para poder completar
    // el asiento aunque más adelante cambien el cliente o el catálogo.
    public JSONObject preparar(Connection conexion, JSONObject solicitud) throws Exception {
        long id = solicitud.getLong("idEmpresa");
        JSONObject datosEmpresa = consultarRegistroUnico(conexion, "SELECT * FROM contabilidad_empresa WHERE IdEmpresa=?", id);
        // Modo de certificación (api_fel_prueba). Queda congelado en el snapshot.
        FelPrueba.Configuracion prueba = FelPrueba.leer(conexion, id);
        List<String> obligatorios = new ArrayList<>(Arrays.asList("Nit", "Empresa"));
        if (prueba.modo == FelPrueba.Modo.REAL) {
            obligatorios.addAll(0, Arrays.asList("InfileUsuarioApi", "InfileLlaveApi", "InfileUsuarioFirma", "InfileLlaveFirma"));
        } else if (prueba.modo == FelPrueba.Modo.PRUEBA) {
            prueba.exigirCompleta();
        }
        for (String nombreCampo : obligatorios) {
            if (texto(datosEmpresa, nombreCampo).isBlank()) {
                throw new IllegalArgumentException("Configuración FEL incompleta: " + nombreCampo);
            }
        }
        JSONObject cliente = cliente(conexion, id, solicitud.getString("idProveedor"));
        if (!solicitud.getString("nit").isBlank() && !solicitud.getString("nit").equals(PagoFacturaValidacion.nit(cliente.getString("nit")))) {
            throw new IllegalArgumentException("El NIT recibido no coincide con la ficha fiscal de la empresa");
        }
        JSONObject cuentas = consultarRegistroUnico(conexion, "SELECT Clientes,IvaPorPagar FROM cuentas_contables_default WHERE IdEmpresa=?", id);
        cuenta(conexion, id, texto(cuentas, "Clientes"));
        String tipo = "EXENTA".equalsIgnoreCase(texto(datosEmpresa, "Regimen")) ? "RDON" : "FACT";
        JSONObject datosEmisor = new JSONObject(JSON.writeValueAsString(emisor(datosEmpresa)));
        for (String propiedad : Arrays.asList("usuarioApi", "llaveApi", "usuarioFirma", "llaveFirma")) {
            datosEmisor.remove(propiedad);
        }
        if (prueba.modo == FelPrueba.Modo.PRUEBA) {
            // Las credenciales de prueba están registradas con su propio NIT emisor.
            datosEmisor.put("nit", prueba.nit);
        }
        JSONObject datosFiscales = new JSONObject().put("idEmpresa", id).put("modoFel", prueba.modo.name()).put("emisor", datosEmisor).put("cliente", cliente)
                .put("tipoFel", tipo).put("tipoContable", "RDON".equals(tipo) ? "RECIBO CONTABLE VENTA" : "FACTURA VENTA")
                .put("cuentaClientes", texto(cuentas, "Clientes")).put("cuentaIva", texto(cuentas, "IvaPorPagar"))
                .put("fecha", solicitud.getString("fecha")).put("monto", solicitud.getBigDecimal("monto"))
                .put("numeroComprobante", solicitud.getString("numeroComprobante"));
        JSONArray entradas = solicitud.getJSONArray("cuotas");
        if (entradas.length() == 0) {
            entradas = new JSONArray().put(new JSONObject().put("concepto", "Pago")
                    .put("monto", solicitud.getBigDecimal("monto")).put("comentario", solicitud.getString("numeroComprobante")));
        }
        JSONArray lineas = new JSONArray();
        JSONObject frasesComun = null;
        BigDecimal iva = CERO;
        for (int i = 0; i < entradas.length(); i++) {
            JSONObject entrada = entradas.getJSONObject(i);
            JSONObject configuracion = producto(conexion, id, entrada.has("correlativoProducto") ? entrada.getInt("correlativoProducto") : null);
            String idNomenclatura = configuracion.getString("idNomenclatura");
            cuenta(conexion, id, idNomenclatura);
            JSONObject frases = configuracion.getJSONObject("frases");
            if (frasesComun != null && !PagoFacturaValidacion.canonico(frasesComun).equals(PagoFacturaValidacion.canonico(frases))) {
                throw new IllegalArgumentException("Las líneas requieren las mismas frases FEL");
            }
            frasesComun = frases;
            boolean exento = "RDON".equals(tipo) || frases.has("4");
            BigDecimal monto = entrada.getBigDecimal("monto");
            BigDecimal base = CalculoFiscal.base(monto, exento);
            BigDecimal impuesto = CalculoFiscal.iva(monto, exento);
            lineas.put(new JSONObject(PagoFacturaValidacion.canonico(entrada)).put("idNomenclatura", idNomenclatura)
                    .put("idProducto", configuracion.opt("idProducto")).put("nombreProducto", configuracion.optString("nombreProducto", ""))
                    .put("bienOServicio", configuracion.getString("bienOServicio"))
                    .put("frases", frases).put("base", base).put("iva", impuesto));
            iva = iva.add(impuesto);
        }
        if (iva.signum() > 0) {
            cuenta(conexion, id, texto(cuentas, "IvaPorPagar"));
        }
        return datosFiscales.put("lineas", lineas).put("iva", iva);
    }

    // Con correlativoProducto se usa ese producto; sin cuotas, el único producto de venta de la empresa.
    private static JSONObject producto(Connection conexion, long empresa, Integer correlativoProducto) throws Exception {
        String sql =
                "SELECT pve.CorrelativoProducto,pve.IdProducto,pve.NombreProducto,pve.IdNomenclatura,pve.InfileTipo,pvf.Frase,pvf.Escenario"
                        + " FROM producto_venta_empresa pve"
                        + " LEFT"
                        + " JOIN producto_venta_frases pvf ON pvf.CorrelativoProducto=pve.CorrelativoProducto"
                        + " WHERE pve.IdEmpresa=? AND pve.Especial=0"
                + (correlativoProducto == null ? "" : " AND pve.CorrelativoProducto=?");
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setLong(1, empresa);
            if (correlativoProducto != null) {
                sentencia.setInt(2, correlativoProducto);
            }
            try (ResultSet resultado = sentencia.executeQuery()) {
                JSONObject configuracion = null;
                JSONObject frases = new JSONObject();
                String correlativo = null;
                while (resultado.next()) {
                    String configuracionActual = resultado.getString("CorrelativoProducto");
                    if (configuracion != null && !Objects.equals(correlativo, configuracionActual)) {
                        throw new IllegalArgumentException("Producto ambiguo: envíe cuotas con correlativoProducto");
                    }
                    if (configuracion == null) {
                        correlativo = configuracionActual;
                        String bien = resultado.getString("InfileTipo");
                        if (!Arrays.asList("B", "S").contains(bien)) {
                            throw new IllegalArgumentException("Tipo de producto FEL no configurado");
                        }
                        String idNomenclatura = resultado.getString("IdNomenclatura");
                        if (idNomenclatura == null || idNomenclatura.isBlank()) {
                            throw new IllegalArgumentException("Producto sin nomenclatura");
                        }
                        configuracion = new JSONObject().put("idNomenclatura", idNomenclatura).put("idProducto", resultado.getObject("IdProducto")).put("bienOServicio", bien)
                                .put("nombreProducto", resultado.getString("NombreProducto") == null ? "" : resultado.getString("NombreProducto"));
                    }
                    int frase = resultado.getInt("Frase");
                    int escenario = resultado.getInt("Escenario");
                    if (frase > 0) {
                        String nombreCampo = String.valueOf(frase);
                        if (frases.has(nombreCampo) && frases.getInt(nombreCampo) != escenario) {
                            throw new IllegalArgumentException("Frases contradictorias en el producto");
                        }
                        frases.put(nombreCampo, escenario);
                    }
                }
                if (configuracion == null) {
                    throw new IllegalArgumentException(correlativoProducto == null
                            ? "Producto FEL no configurado"
                            : "Producto FEL no configurado: correlativoProducto " + correlativoProducto);
                }
                return configuracion.put("frases", frases);
            }
        }
    }

    // Descripción de la línea del DTE: nombre del producto antes del concepto enviado por el cliente de la API.
    static String descripcionLinea(String nombreProducto, String concepto) {
        String nombre = nombreProducto == null ? "" : nombreProducto.trim();
        return nombre.isEmpty() ? concepto : nombre + " - " + concepto;
    }

    public String folio(Connection conexion, JSONObject solicitud) {
        return Utileria.nextCodigoPartida(conexion, String.valueOf(solicitud.getLong("idEmpresa")), java.sql.Date.valueOf(solicitud.getString("fecha")), 0);
    }

    public CertificacionResultado certificar(JSONObject datosFiscales, String codigo) throws Exception {
        String modo = datosFiscales.optString("modoFel", "REAL");
        if ("SIMULADO".equals(modo)) {
            // Sin ninguna comunicación con INFILE.
            return FelPrueba.certificadoSimulado(codigo);
        }
        Emisor emisor = JSON.readValue(datosFiscales.getJSONObject("emisor").toString(), Emisor.class);
        // Las credenciales quedan fuera del registro de la operación.
        if ("PRUEBA".equals(modo)) {
            FelPrueba.Configuracion prueba;
            try (Connection conexion = DbHelper.getConnection()) {
                prueba = FelPrueba.leer(conexion, datosFiscales.getLong("idEmpresa"));
            }
            if (prueba.modo != FelPrueba.Modo.PRUEBA) {
                return new CertificacionResultado(CertificacionResultado.Tipo.LOCAL, null);
            }
            try {
                prueba.exigirCompleta();
            } catch (IllegalArgumentException incompleta) {
                return new CertificacionResultado(CertificacionResultado.Tipo.LOCAL, null);
            }
            emisor.setUsuarioApi(prueba.usuarioApi);
            emisor.setLlaveApi(prueba.llaveApi);
            emisor.setUsuarioFirma(prueba.usuarioFirma);
            emisor.setLlaveFirma(prueba.llaveFirma);
        } else {
            JSONObject configuracionActual;
            try (Connection conexion = DbHelper.getConnection()) {
                configuracionActual = consultarRegistroUnico(conexion,
                        "SELECT InfileUsuarioApi,InfileLlaveApi,InfileUsuarioFirma,InfileLlaveFirma"
                                + " FROM contabilidad_empresa"
                                + " WHERE IdEmpresa=?", datosFiscales.getLong("idEmpresa"));
            }
            for (String nombreCampo : Arrays.asList("InfileUsuarioApi", "InfileLlaveApi", "InfileUsuarioFirma", "InfileLlaveFirma")) {
                if (texto(configuracionActual, nombreCampo).isBlank()) {
                    return new CertificacionResultado(CertificacionResultado.Tipo.LOCAL, null);
                }
            }
            emisor.setUsuarioApi(texto(configuracionActual, "InfileUsuarioApi"));
            emisor.setLlaveApi(texto(configuracionActual, "InfileLlaveApi"));
            emisor.setUsuarioFirma(texto(configuracionActual, "InfileUsuarioFirma"));
            emisor.setLlaveFirma(texto(configuracionActual, "InfileLlaveFirma"));
        }
        List<Producto> productos = new ArrayList<>();
        JSONArray lineas = datosFiscales.getJSONArray("lineas");
        for (int i = 0; i < lineas.length(); i++) {
            JSONObject linea = lineas.getJSONObject(i);
            Producto producto = new Producto(descripcionLinea(linea.optString("nombreProducto", ""), linea.getString("concepto")), linea.getBigDecimal("monto"), 1, linea.optString("comentario", ""), linea.getString("bienOServicio"));
            JSONObject frases = linea.getJSONObject("frases");
            for (String nombreCampo : frases.keySet()) {
                producto.agregarFrase(Integer.parseInt(nombreCampo), frases.getInt(nombreCampo));
            }
            productos.add(producto);
        }
        JSONObject cliente = datosFiscales.getJSONObject("cliente");
        return new InfileClient(emisor).generarDocumentoBaseDetallado(new Receptor(PagoFacturaValidacion.nit(cliente.getString("nit")), cliente.getString("nombre"), cliente.getString("email"), cliente.getString("direccion")),
                codigo, productos, datosFiscales.getString("tipoFel"), "", java.sql.Date.valueOf(datosFiscales.getString("fecha")), "GTQ", 1.0);
    }

    public void contabilizar(Connection conexion, PagoFacturaStore.Operacion operacion) throws Exception {
        JSONObject datosFiscales = operacion.snapshot;
        JSONObject resultado = new JSONObject(operacion.resultado);
        JSONObject cliente = datosFiscales.getJSONObject("cliente");
        CertificacionResultado.validarDte(resultado);
        // Este flujo escribe todo o nada. Filas previas indican otro flujo o un
        // documento histórico: no duplicarlas durante una conciliación.
        for (String tabla : Arrays.asList("contabilidad_partida", "certificado_fel_infile")) {
            try (PreparedStatement sentencia = conexion.prepareStatement("SELECT COUNT(*) FROM " + tabla + " WHERE IdEmpresa=? AND UUID=?")) {
                sentencia.setLong(1, operacion.empresa);
                sentencia.setString(2, resultado.getString("uuid"));
                try (ResultSet filas = sentencia.executeQuery()) {
                    if (filas.next() && filas.getLong(1) > 0) {
                        throw new SQLException("El DTE ya tiene registros locales; requiere revisión del documento existente");
                    }
                }
            }
        }
        String serie = resultado.getString("serie").replace("*", "").toUpperCase(Locale.ROOT);
        String numero = String.valueOf(resultado.getLong("numero"));
        Timestamp certificacion = Timestamp.valueOf(OffsetDateTime.parse(resultado.getString("fecha")).atZoneSameInstant(ZoneId.of("America/Guatemala")).toLocalDateTime());
        BigDecimal monto = datosFiscales.getBigDecimal("monto");
        insertarRegistro(conexion, "proveedor_cuentacorriente", crearRegistro(
                "IdEmpresa", operacion.empresa,
                "IdProveedor", cliente.getString("idProveedor"),
                "Fecha", datosFiscales.getString("fecha"),
                "TipoDocumento", datosFiscales.getString("tipoContable"),
                "SerieDocumento", serie,
                "NumeroDocumento", numero,
                "MonedaDocumento", "QUETZALES",
                "Monto", monto,
                "MontoQuetzales", monto,
                "TipoCambio", BigDecimal.ONE,
                "IdUsuarioAutorizoPago", 0,
                "CreadoFechayHora", Timestamp.from(Instant.now()),
                "CreadoUsuario", 0
        ));
        JSONArray lineas = datosFiscales.getJSONArray("lineas");
        Map<String, Object> comun = crearRegistro(
                "IdEmpresa", operacion.empresa,
                "Estatus", "INGRESADO",
                "CodigoPartida", operacion.codigo,
                "CodigoCC", operacion.codigo,
                "TipoDocumento", datosFiscales.getString("tipoContable"),
                "TipoVenta", lineas.getJSONObject(0).getString("bienOServicio"),
                "Fecha", datosFiscales.getString("fecha"),
                "IdProveedor", cliente.getString("idProveedor"),
                "NitProveedor", cliente.getString("nit"),
                "NombreProveedor", cliente.getString("nombre"),
                "SerieDocumento", serie,
                "NumeroDocumento", numero,
                "MonedaDocumento", "QUETZALES",
                "MontoDocumento", monto,
                "TipoCambio", BigDecimal.ONE,
                "Descripcion", datosFiscales.getString("tipoContable") + " " + cliente.getString("nombre"),
                "Referencia", "NO",
                "IdCentroCosto", null,
                "CodigoCentroCosto", null,
                "CreadoUsuario", 0,
                "CreadoFechaYHora", Timestamp.from(Instant.now()),
                "Archivo", "",
                "ArchivoTipo", "application/pdf",
                "ArchivoPeso", 0,
                "ArchivoNombre", "",
                "UUID", resultado.getString("uuid"),
                "FechaYHoraCertificacion", certificacion,
                "XmlRequest", "",
                "XmlResponse", ""
        );
        insertarPartida(conexion, comun, datosFiscales.getString("cuentaClientes"), monto, CERO, monto, null);
        BigDecimal haber = CERO;
        for (int i = 0; i < lineas.length(); i++) {
            JSONObject linea = lineas.getJSONObject(i);
            BigDecimal base = linea.getBigDecimal("base");
            haber = haber.add(base);
            Map<String, Object> datos = new LinkedHashMap<>(comun);
            datos.put("TipoVenta", linea.getString("bienOServicio"));
            insertarPartida(conexion, datos, linea.getString("idNomenclatura"), CERO, base, CERO, linea.opt("idProducto"));
        }
        BigDecimal iva = datosFiscales.getBigDecimal("iva");
        haber = haber.add(iva);
        if (iva.signum() > 0) {
            insertarPartida(conexion, comun, datosFiscales.getString("cuentaIva"), CERO, iva, CERO, null);
        }
        if (haber.compareTo(monto) != 0) {
            throw new SQLException("Asiento descuadrado");
        }
        insertarRegistro(conexion, "certificado_fel_infile", crearRegistro(
                "FechaCertificacion", certificacion,
                "Origen", resultado.optString("origen", ""),
                "Descripcion", resultado.optString("descripcion", ""),
                "Saldo", resultado.optJSONObject("control_emision") == null ? "" : resultado.getJSONObject("control_emision").optString("Saldo", ""),
                "Creditos", resultado.optJSONObject("control_emision") == null ? "" : resultado.getJSONObject("control_emision").optString("Creditos", ""),
                "AlertasInfile", resultado.optBoolean("alertas_infile", false),
                "AlertasSat", resultado.optBoolean("alertas_sat", false),
                "InformacionAdicional", resultado.optString("informacion_adicional", ""),
                "UUID", resultado.getString("uuid"),
                "Serie", serie,
                "Numero", numero,
                "JsonResponse", operacion.resultado,
                "CodigoPartida", operacion.codigo,
                "IdEmpresa", operacion.empresa,
                "Estado", "INGRESADO"
        ));
    }

    private static void insertarPartida(Connection conexion, Map<String, Object> comun, String idNomenclatura, BigDecimal debe, BigDecimal haber, BigDecimal saldo, Object producto) throws Exception {
        Map<String, Object> registroPartida = new LinkedHashMap<>(comun);
        registroPartida.putAll(crearRegistro(
                "IdNomenclatura", idNomenclatura,
                "Debe", debe,
                "Haber", haber,
                "DebeQuetzales", debe,
                "HaberQuetzales", haber,
                "Saldo", saldo,
                "IdProducto", producto == JSONObject.NULL ? null : producto
        ));
        insertarRegistro(conexion, "contabilidad_partida", registroPartida);
    }

    private static Map<String, Object> crearRegistro(Object... valores) {
        Map<String, Object> registro = new LinkedHashMap<>();
        for (int i = 0; i < valores.length; i += 2) {
            registro.put((String) valores[i], valores[i + 1]);
        }
        return registro;
    }

    private static void insertarRegistro(Connection conexion, String tabla, Map<String, Object> datos) throws Exception {
        // Tabla y columnas provienen exclusivamente de constantes de este adaptador.
        String sql = "INSERT INTO " + tabla + " (" + String.join(",", datos.keySet()) + ") VALUES (" + String.join(",", Collections.nCopies(datos.size(), "?")) + ")";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            int i = 1;
            for (Object value : datos.values()) {
                sentencia.setObject(i++, value);
            }
            sentencia.executeUpdate();
        }
    }

    @Override
    public String pdf(PagoFacturaStore.Operacion operacion, String uuid) {
        JSONObject datosFiscales = operacion.snapshot;
        if (datosFiscales != null && "SIMULADO".equals(datosFiscales.optString("modoFel"))) {
            // No se descarga de INFILE: se genera un PDF marcado como simulado.
            return FelPrueba.pdfSimulado(operacion.codigo, uuid,
                    datosFiscales.getJSONObject("cliente").optString("nombre", ""), datosFiscales.optBigDecimal("monto", null));
        }
        return pdf(uuid);
    }

    public String pdf(String uuid) {
        HttpURLConnection conexion = null;
        try {
            conexion = (HttpURLConnection) new URL(InfileClient.PDF_URL + UUID.fromString(uuid)).openConnection();
            conexion.setConnectTimeout(15000);
            conexion.setReadTimeout(30000);
            String tipoContenido = conexion.getContentType();
            if (conexion.getResponseCode() != 200 || tipoContenido == null || !tipoContenido.split(";")[0].trim().equalsIgnoreCase("application/pdf")) {
                return null;
            }
            try (InputStream in = conexion.getInputStream(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int cantidadLeida;
                while ((cantidadLeida = in.read(buffer)) != -1) {
                    if (salida.size() + cantidadLeida > 20 * 1024 * 1024) {
                        return null;
                    }
                    salida.write(buffer, 0, cantidadLeida);
                }
                byte[] contenidoPdf = salida.toByteArray();
                if (contenidoPdf.length < 5 || contenidoPdf[0] != '%' || contenidoPdf[1] != 'P' || contenidoPdf[2] != 'D' || contenidoPdf[3] != 'F' || contenidoPdf[4] != '-') {
                    return null;
                }
                return Base64.getEncoder().encodeToString(contenidoPdf);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conexion != null) {
                conexion.disconnect();
            }
        }
    }

    public void verificarEvidencia(JSONObject datosFiscales, JSONObject resultado) throws Exception {
        CertificacionResultado.validarDte(resultado);
        byte[] xmlCertificado = Base64.getDecoder().decode(resultado.getString("xml_certificado"));
        // La evidencia la aporta el operador. La lectura del XML compara sus
        // datos con la operación y se realiza sin cargar recursos externos.
        DocumentBuilderFactory fabricaXml = DocumentBuilderFactory.newInstance();
        fabricaXml.setNamespaceAware(true);
        fabricaXml.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        fabricaXml.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        fabricaXml.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        fabricaXml.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        fabricaXml.setXIncludeAware(false);
        fabricaXml.setExpandEntityReferences(false);
        Document documentoXml = fabricaXml.newDocumentBuilder().parse(new ByteArrayInputStream(xmlCertificado));
        Element emisorXml = buscarElementoUnico(documentoXml, "Emisor");
        Element receptorXml = buscarElementoUnico(documentoXml, "Receptor");
        Element datos = buscarElementoUnico(documentoXml, "DatosGenerales");
        Element autorizacionXml = buscarElementoUnico(documentoXml, "NumeroAutorizacion");
        boolean valido = PagoFacturaValidacion.nit(emisorXml.getAttribute("NITEmisor")).equals(PagoFacturaValidacion.nit(datosFiscales.getJSONObject("emisor").getString("nit")))
                && PagoFacturaValidacion.nit(receptorXml.getAttribute("IDReceptor")).equals(PagoFacturaValidacion.nit(datosFiscales.getJSONObject("cliente").getString("nit")))
                && "GTQ".equals(datos.getAttribute("CodigoMoneda")) && datosFiscales.getString("tipoFel").equals(datos.getAttribute("Tipo"))
                && new BigDecimal(buscarElementoUnico(documentoXml, "GranTotal").getTextContent().trim()).compareTo(datosFiscales.getBigDecimal("monto")) == 0
                && autorizacionXml.getTextContent().trim().equalsIgnoreCase(resultado.getString("uuid"))
                && autorizacionXml.getAttribute("Serie").replace("*", "").equals(resultado.getString("serie").replace("*", ""))
                && new BigDecimal(autorizacionXml.getAttribute("Numero")).compareTo(resultado.getBigDecimal("numero")) == 0;
        if (!valido) {
            throw new IllegalArgumentException("La evidencia no corresponde al emisor, receptor, importe o DTE de la operación");
        }
    }

    private static Element buscarElementoUnico(Document documentoXml, String nombre) {
        NodeList nodes = documentoXml.getElementsByTagNameNS("*", nombre);
        if (nodes.getLength() != 1) {
            throw new IllegalArgumentException("XML certificado ambiguo o incompleto: " + nombre);
        }
        return (Element) nodes.item(0);
    }
}
