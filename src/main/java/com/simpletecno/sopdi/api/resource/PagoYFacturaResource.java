package com.simpletecno.sopdi.api.resource;

import com.simpletecno.sopdi.api.*;
import com.simpletecno.sopdi.api.model.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import javax.ws.rs.*;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.core.*;

@Path("/pagoyfactura")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Pago y Factura", description = "Certificación FEL y contabilización con consulta e idempotencia")
@SecurityRequirement(name = "ApiKeyAuth")
public class PagoYFacturaResource {
    private final PagoFacturaService service;

    public PagoYFacturaResource() {
        this(PagoFacturaService.produccion());
    }

    public PagoYFacturaResource(PagoFacturaService service) {
        this.service = service;
    }

    @POST
    @Operation(summary = "Certificar y contabilizar una factura FEL",
            description = "Idempotency-Key es una clave estable generada y guardada por el consumidor antes del primer envío. "
                    + "Sin ella se conserva compatibilidad, pero no se garantiza deduplicación. Un 202 exige consultar la operación; "
                    + "no demuestra rechazo ni autoriza recertificar. pdfBase64 es opcional, incluso con éxito.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Operación completada; PDF opcional", content = @Content(schema = @Schema(implementation = PagoYFacturaResponse.class))),
            @ApiResponse(responseCode = "202", description = "En curso, certificada pendiente de contabilizar o indeterminada", content = @Content(schema = @Schema(implementation = PagoYFacturaResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validación local fallida"),
            @ApiResponse(responseCode = "401", description = "API key no válida"),
            @ApiResponse(responseCode = "403", description = "Empresa distinta de la autorizada"),
            @ApiResponse(responseCode = "409", description = "Referencia o clave utilizada con otros datos"),
            @ApiResponse(responseCode = "422", description = "Rechazo explícito y válido del certificador"),
            @ApiResponse(responseCode = "500", description = "Error de preparación o persistencia; consultar antes de reenviar")
    })
    public Response pagoYFactura(PagoYFactura pago,
                                 @HeaderParam("Idempotency-Key") @Parameter(description = "Máximo 128 caracteres; reutilizar la misma clave y solicitud") String claveIdempotencia,
                                 @Context ContainerRequestContext contexto) {
        return respuesta(service.enviar(pago, claveIdempotencia, empresaClave(contexto)));
    }

    @GET
    @Path("/operaciones/{id}")
    @Operation(summary = "Consultar una operación sin certificar ni contabilizar")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actual de la operación (sin pdfBase64)", content = @Content(schema = @Schema(implementation = PagoYFacturaResponse.class))),
            @ApiResponse(responseCode = "400", description = "Falta idEmpresa"),
            @ApiResponse(responseCode = "401", description = "API key no válida"),
            @ApiResponse(responseCode = "403", description = "Empresa distinta de la autorizada"),
            @ApiResponse(responseCode = "404", description = "Operación no encontrada"),
            @ApiResponse(responseCode = "500", description = "Error al consultar")
    })
    public Response operacion(@PathParam("id") String id,
                              @QueryParam("idEmpresa") @Parameter(description = "Obligatorio, salvo que la API key ya esté asociada a una empresa") Long empresa,
                              @Context ContainerRequestContext contexto) {
        return consultar(id, null, empresa, contexto);
    }

    @GET
    @Path("/operaciones")
    @Operation(summary = "Consultar por idTransaction exacto dentro de una empresa")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actual de la operación (sin pdfBase64)", content = @Content(schema = @Schema(implementation = PagoYFacturaResponse.class))),
            @ApiResponse(responseCode = "400", description = "Falta idTransaction o idEmpresa, o idTransaction mayor de 128 caracteres"),
            @ApiResponse(responseCode = "401", description = "API key no válida"),
            @ApiResponse(responseCode = "403", description = "Empresa distinta de la autorizada"),
            @ApiResponse(responseCode = "404", description = "Operación no encontrada"),
            @ApiResponse(responseCode = "500", description = "Error al consultar")
    })
    public Response referencia(@QueryParam("idTransaction") @Parameter(description = "Máximo 128 caracteres", required = true) String referenciaExterna,
                               @QueryParam("idEmpresa") @Parameter(description = "Obligatorio, salvo que la API key ya esté asociada a una empresa") Long empresa,
                               @Context ContainerRequestContext contexto) {
        return consultar(null, referenciaExterna, empresa, contexto);
    }

    private Response consultar(String id, String referenciaExterna, Long empresa, ContainerRequestContext contexto) {
        try {
            return respuesta(service.consultar(empresaConsulta(empresa, contexto), id, referenciaExterna));
        } catch (SecurityException excepcion) {
            return respuesta(PagoFacturaService.Respuesta.error(403, excepcion.getMessage()));
        } catch (IllegalArgumentException excepcion) {
            return respuesta(PagoFacturaService.Respuesta.error(400, excepcion.getMessage()));
        } catch (Exception excepcion) {
            return respuesta(PagoFacturaService.Respuesta.error(500, "No se pudo consultar la operación"));
        }
    }

    static Long empresaClave(ContainerRequestContext contexto) {
        return contexto == null ? null : (Long) contexto.getProperty(ApiKeyFilter.EMPRESA_PROPERTY);
    }

    static long empresaConsulta(Long empresa, ContainerRequestContext contexto) {
        Long claveIdempotencia = empresaClave(contexto);
        return PagoFacturaService.empresa(empresa == null ? claveIdempotencia : empresa, claveIdempotencia);
    }

    static Response respuesta(PagoFacturaService.Respuesta respuestaServicio) {
        return Response.status(respuestaServicio.http).entity(respuestaServicio.datos).build();
    }
}
