package dev.galib.risklens.common;

import jakarta.ws.rs.core.Response;
import java.util.Map;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Maps exceptions to problem-details responses. */
public class ExceptionMappers {
    private static final Logger LOG = Logger.getLogger(ExceptionMappers.class);
    private static final String PROBLEM_JSON = "application/problem+json";

    @ServerExceptionMapper
    public Response api(ApiException ex) {
        return Response.status(ex.status()).type(PROBLEM_JSON)
                .entity(Problem.of(ex.status(), ex.code(), ex.getMessage(), ex.fieldErrors())).build();
    }

    @ServerExceptionMapper
    public Response badJson(com.fasterxml.jackson.core.JsonProcessingException ex) {
        return Response.status(400).type(PROBLEM_JSON)
                .entity(Problem.of(400, "MALFORMED_JSON", "The request body is not valid JSON for this endpoint.", Map.of()))
                .build();
    }

    /**
     * The JSON reader reports unparsable bodies as a 400 WebApplicationException with the parse error as its
     * cause; turn that into the same MALFORMED_JSON problem. Every other WebApplicationException keeps its response.
     */
    @ServerExceptionMapper
    public Response webApplication(jakarta.ws.rs.WebApplicationException ex) {
        if (ex.getCause() instanceof com.fasterxml.jackson.core.JsonProcessingException jpe) {
            return badJson(jpe);
        }
        return ex.getResponse();
    }

    @ServerExceptionMapper
    public Response optimisticLock(jakarta.persistence.OptimisticLockException ex) {
        return Response.status(409).type(PROBLEM_JSON)
                .entity(Problem.of(409, "CONCURRENT_UPDATE", "Someone else changed this record. Reload and try again.", Map.of()))
                .build();
    }

    @ServerExceptionMapper
    public Response unexpected(IllegalStateException ex) {
        LOG.error("Unexpected error", ex);
        return Response.status(500).type(PROBLEM_JSON)
                .entity(Problem.of(500, "INTERNAL_ERROR", "Something went wrong on our side.", Map.of())).build();
    }
}
