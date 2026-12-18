package com.simpletecno.sopdi.api.resource;

import com.simpletecno.sopdi.api.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import javax.ws.rs.*;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.core.*;
import java.sql.Connection;

@Path("/clientes")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Clientes", description = "Fichas fiscales habilitadas por empresa; no es el maestro proveedor")
@SecurityRequirement(name = "ApiKeyAuth")
public class ClienteResource {
    @GET
    @Operation(summary = "Buscar clientes por NIT exacto",
            description = "Normaliza espacios exteriores, guiones y mayúsculas. Devuelve todas las coincidencias paginadas. "
                    + "idProveedor corresponde a proveedor_empresa.IDProveedor; no a proveedor.Id. No crea ni asocia fichas.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Clientes con ese NIT (lista vacía si no hay)",
                            content = @Content(mediaType = MediaType.APPLICATION_JSON, examples = @ExampleObject(value =
                                    "[{\"idEmpresa\":101,\"idProveedor\":\"004523\",\"codigo\":\"C-004523\",\"nit\":\"123456789\","
                                            + "\"nombre\":\"Cliente S.A.\",\"email\":\"\",\"direccion\":\"Ciudad\"}]"))),
                    @ApiResponse(responseCode = "400", description = "Falta nit o idEmpresa, o pagina/tamano fuera de rango"),
                    @ApiResponse(responseCode = "401", description = "API key no válida"),
                    @ApiResponse(responseCode = "403", description = "Empresa distinta de la autorizada por la API key"),
                    @ApiResponse(responseCode = "500", description = "Error al consultar")
            })
    public Response listar(@QueryParam("idEmpresa") @Parameter(description = "Obligatorio, salvo que la API key ya esté asociada a una empresa") Long empresa,
                           @QueryParam("nit") @Parameter(description = "NIT exacto", required = true) String nit,
                           @QueryParam("pagina") @DefaultValue("1") @Parameter(description = "Desde 1") int pagina,
                           @QueryParam("tamano") @DefaultValue("50") @Parameter(description = "Entre 1 y 500") int tamano,
                           @Context ContainerRequestContext contexto) {
        try {
            long idEmpresa = PagoYFacturaResource.empresaConsulta(empresa, contexto);
            if (PagoFacturaValidacion.nit(nit).isBlank()) {
                throw new IllegalArgumentException("nit es obligatorio");
            }
            if (pagina < 1 || tamano < 1 || tamano > 500) {
                throw new IllegalArgumentException("pagina debe ser positiva y tamano entre 1 y 500");
            }
            try (Connection conexion = DbHelper.getConnection()) {
                return Response.ok(PagoFacturaBackend.clientes(conexion, idEmpresa, nit, pagina, tamano)).build();
            }
        } catch (SecurityException excepcion) {
            return PagoYFacturaResource.respuesta(PagoFacturaService.Respuesta.error(403, excepcion.getMessage()));
        } catch (IllegalArgumentException excepcion) {
            return PagoYFacturaResource.respuesta(PagoFacturaService.Respuesta.error(400, excepcion.getMessage()));
        } catch (Exception excepcion) {
            return PagoYFacturaResource.respuesta(PagoFacturaService.Respuesta.error(500, "No se pudo consultar clientes"));
        }
    }
}
