package dev.galib.risklens.review;

import dev.galib.risklens.review.ReviewDtos.DecisionRequest;
import dev.galib.risklens.review.ReviewDtos.ReviewView;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/reviews")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("analyst")
@Tag(name = "Review queue", description = "Analysts approve or block held transactions")
public class ReviewResource {
    private final ReviewService reviews;
    private final SecurityIdentity identity;

    public ReviewResource(ReviewService reviews, SecurityIdentity identity) {
        this.reviews = reviews;
        this.identity = identity;
    }

    @GET
    @Operation(summary = "Review cases by status, oldest first")
    public List<ReviewView> list(@QueryParam("status") @DefaultValue("PENDING") ReviewStatus status,
                                 @QueryParam("limit") @DefaultValue("50") int limit) {
        return reviews.list(status, limit);
    }

    @POST
    @Path("/{id}/decision")
    @Operation(summary = "Approve or block a held transaction")
    public ReviewView decide(@PathParam("id") Long id, DecisionRequest request) {
        return reviews.decide(id, request, identity.getPrincipal().getName());
    }
}
