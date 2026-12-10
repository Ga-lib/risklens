package dev.galib.risklens.transaction;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/transactions")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Transactions", description = "Submit transactions for real-time risk scoring")
public class TransactionResource {
    private final TransactionService service;
    private final SecurityIdentity identity;

    public TransactionResource(TransactionService service, SecurityIdentity identity) {
        this.service = service;
        this.identity = identity;
    }

    @POST
    @RolesAllowed("client")
    @Operation(summary = "Score a transaction",
            description = "Returns APPROVE, REVIEW or BLOCK with a 0-100 score and plain-language reasons. "
                    + "Retrying with the same Idempotency-Key and body returns the stored result (200).")
    public Response submit(@HeaderParam("Idempotency-Key") String idempotencyKey, TransactionRequest request) {
        TransactionService.Outcome outcome = service.submit(idempotencyKey, request, identity.getPrincipal().getName());
        if (outcome.replay()) {
            return Response.ok(outcome.response()).header("Idempotent-Replay", "true").build();
        }
        return Response.status(Response.Status.CREATED).entity(outcome.response()).build();
    }

    @GET
    @Path("/{transactionRef}/assessment")
    @RolesAllowed({"client", "analyst"})
    @Operation(summary = "Get the stored assessment of a transaction")
    public AssessmentResponse get(@PathParam("transactionRef") String transactionRef) {
        return service.findByRef(transactionRef);
    }
}
