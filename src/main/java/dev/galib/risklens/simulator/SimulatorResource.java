package dev.galib.risklens.simulator;

import dev.galib.risklens.common.ApiException;
import dev.galib.risklens.customer.Customer;
import dev.galib.risklens.scoring.Decision;
import dev.galib.risklens.transaction.Channel;
import dev.galib.risklens.transaction.Transaction;
import dev.galib.risklens.transaction.TransactionRequest;
import dev.galib.risklens.transaction.TransactionService;
import dev.galib.risklens.transaction.TransactionType;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Demo traffic generator. Builds 3 weeks of normal history per customer (once), then sends a live
 * batch that is mostly normal with four injected fraud patterns. Everything goes through the real
 * scoring path, so the dashboard and review queue fill up like in production.
 * Disable with risklens.simulator.enabled=false.
 */
@Path("/api/v1/simulator")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("admin")
@Tag(name = "Simulator", description = "Generate realistic demo traffic")
public class SimulatorResource {
    private final TransactionService service;
    private final boolean enabled;
    private final Random rnd = new Random(42);

    public SimulatorResource(TransactionService service,
                             @ConfigProperty(name = "risklens.simulator.enabled") boolean enabled) {
        this.service = service;
        this.enabled = enabled;
    }

    public record RunResult(int baselineCreated, int submitted, Map<Decision, Integer> decisions) {
    }

    @POST
    @Path("/run")
    @Operation(summary = "Send a batch of demo transactions (about 15% suspicious)")
    public RunResult run(@QueryParam("count") @DefaultValue("40") int count) {
        if (!enabled) {
            throw ApiException.notFound("Simulator is disabled.");
        }
        int n = Math.min(Math.max(count, 1), 500);
        List<Customer> customers = Customer.listAll();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int baseline = 0;
        for (Customer c : customers) {
            if (Transaction.count("customerId", c.id) == 0) {
                baseline += buildHistory(c, now);
            }
        }
        Map<Decision, Integer> decisions = new EnumMap<>(Decision.class);
        // Spread the batch over the last 24 hours like real traffic; only the card-testing pattern bursts.
        long gapSeconds = 24 * 3600L / n;
        for (int i = 0; i < n; i++) {
            OffsetDateTime at = now.minusSeconds((n - i) * gapSeconds - rnd.nextInt((int) Math.max(gapSeconds / 2, 1)));
            Customer c = customers.get(rnd.nextInt(customers.size()));
            double r = rnd.nextDouble();
            if (r < 0.05) {
                c = elderly(customers);
                decisions.merge(send(c, TransactionType.TRANSFER, Channel.ATM, amount(c) * (6 + rnd.nextInt(15)),
                        "P-NEW-" + rnd.nextInt(9999), atmFor(c), c.homeCountry, at), 1, Integer::sum);
            } else if (r < 0.09) {
                decisions.merge(send(c, TransactionType.TRANSFER, Channel.WEB, amount(c) * (4 + rnd.nextInt(8)),
                        "P-NEW-" + rnd.nextInt(9999), "D-UNKNOWN-" + rnd.nextInt(999), "RU", at), 1, Integer::sum);
            } else if (r < 0.12) {
                for (int k = 0; k < 6; k++) {
                    decisions.merge(send(c, TransactionType.PAYMENT, Channel.WEB, 300 + rnd.nextInt(700),
                            "M-SHOP-" + rnd.nextInt(50), "D-UNKNOWN-77", c.homeCountry, at.plusSeconds(k * 40L)),
                            1, Integer::sum);
                }
            } else if (r < 0.15) {
                decisions.merge(send(c, TransactionType.TRANSFER, Channel.MOBILE, amount(c) * (2 + rnd.nextInt(3)),
                        "P-MULE-" + rnd.nextInt(9999), "D-" + c.id + "-1", c.homeCountry, at), 1, Integer::sum);
            } else {
                decisions.merge(normal(c, at), 1, Integer::sum);
            }
        }
        int submitted = decisions.values().stream().mapToInt(Integer::intValue).sum();
        return new RunResult(baseline, submitted, decisions);
    }

    private int buildHistory(Customer c, OffsetDateTime now) {
        int made = 0;
        for (int day = 21; day >= 1; day--) {
            if (rnd.nextDouble() < 0.6) {
                OffsetDateTime at = now.minusDays(day).withHour(1 + rnd.nextInt(12)).withMinute(rnd.nextInt(60));
                normal(c, at);
                made++;
            }
        }
        return made;
    }

    private Decision normal(Customer c, OffsetDateTime at) {
        TransactionType type = rnd.nextDouble() < 0.5 ? TransactionType.PAYMENT
                : rnd.nextBoolean() ? TransactionType.WITHDRAWAL : TransactionType.TRANSFER;
        Channel channel = type == TransactionType.WITHDRAWAL ? Channel.ATM
                : rnd.nextBoolean() ? Channel.MOBILE : Channel.WEB;
        String payee = type == TransactionType.WITHDRAWAL ? null : "P-" + c.id + "-" + rnd.nextInt(3);
        String device = channel == Channel.ATM ? atmFor(c) : "D-" + c.id + "-1";
        return send(c, type, channel, amount(c) * (0.5 + rnd.nextDouble()), payee, device, c.homeCountry, at);
    }

    private Decision send(Customer c, TransactionType type, Channel channel, double amount, String payee,
                          String device, String country, OffsetDateTime at) {
        String ref = "SIM-" + UUID.randomUUID().toString().substring(0, 13).toUpperCase();
        TransactionRequest req = new TransactionRequest(ref, c.id, BigDecimal.valueOf(Math.round(amount)), currency(c),
                channel, type, payee, device, country, at);
        return service.submit("sim-" + ref, req, "simulator").response().decision();
    }

    /** Typical spend per customer, in their currency. */
    private static double amount(Customer c) {
        return switch (c.homeCountry) {
            case "JP" -> 18_000;
            case "BD" -> 6_000;
            case "US", "SG" -> 120;
            default -> 100;
        };
    }

    private static String currency(Customer c) {
        return switch (c.homeCountry) {
            case "JP" -> "JPY";
            case "BD" -> "BDT";
            case "SG" -> "SGD";
            default -> "USD";
        };
    }

    private static String atmFor(Customer c) {
        return "ATM-" + c.homeCountry + "-" + Math.abs(c.id.hashCode() % 40);
    }

    private Customer elderly(List<Customer> all) {
        List<Customer> old = all.stream().filter(c -> c.birthYear < 1956).toList();
        return old.isEmpty() ? all.get(0) : old.get(rnd.nextInt(old.size()));
    }
}
