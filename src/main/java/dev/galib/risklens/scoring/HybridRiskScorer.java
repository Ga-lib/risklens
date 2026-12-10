package dev.galib.risklens.scoring;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Combines the ML model with business rules.
 * <pre>
 *   risk  = 1 - (1 - modelProbability) x product(1 - ruleWeight)
 *   score = round(risk x 100)
 *   score >= block-threshold  -> BLOCK
 *   score >= review-threshold -> REVIEW (analyst checks it)
 *   otherwise                 -> APPROVE
 * </pre>
 * Thresholds come from configuration so the business can tune the review workload.
 */
@ApplicationScoped
public class HybridRiskScorer implements RiskScorer {
    private final RiskModel model;
    private final List<Rule> rules;
    private final int reviewThreshold;
    private final int blockThreshold;

    @Inject
    public HybridRiskScorer(RiskModel model,
                            @ConfigProperty(name = "risklens.review-threshold") int reviewThreshold,
                            @ConfigProperty(name = "risklens.block-threshold") int blockThreshold) {
        this(model, Rules.defaults(), reviewThreshold, blockThreshold);
    }

    HybridRiskScorer(RiskModel model, List<Rule> rules, int reviewThreshold, int blockThreshold) {
        if (reviewThreshold >= blockThreshold) {
            throw new IllegalArgumentException("review-threshold must be below block-threshold");
        }
        this.model = model;
        this.rules = rules;
        this.reviewThreshold = reviewThreshold;
        this.blockThreshold = blockThreshold;
    }

    @Override
    public RiskResult score(TransactionContext ctx) {
        RiskModel.Prediction prediction = model.predict(ctx.features());
        List<Reason> reasons = new ArrayList<>();
        double keep = 1.0 - prediction.probability();
        for (Rule rule : rules) {
            Optional<Reason> fired = rule.evaluate(ctx);
            if (fired.isPresent()) {
                reasons.add(fired.get());
                keep *= 1.0 - fired.get().weight();
            }
        }
        reasons.addAll(prediction.topReasons());
        reasons.sort(Comparator.comparingDouble(Reason::weight).reversed());

        int score = (int) Math.round((1.0 - keep) * 100);
        Decision decision = score >= blockThreshold ? Decision.BLOCK
                : score >= reviewThreshold ? Decision.REVIEW : Decision.APPROVE;
        return new RiskResult(decision, score, (int) Math.round(prediction.probability() * 100),
                List.copyOf(reasons), model.version());
    }
}
