package dev.galib.risklens.scoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.galib.risklens.features.FeatureVector;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Logistic-regression fraud model trained in ml/train_model.py and exported as JSON.
 * Runs in plain Java in microseconds, and explains itself: each feature's contribution
 * is coefficient x standardised value, so the top positive contributions become reasons.
 */
@ApplicationScoped
public class RiskModel {

    /** Shape of model/risk-model-v1.json (training metrics in the file are ignored here). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ModelFile(String version, String type, String[] features, double[] mean, double[] std,
                     double[] coefficients, double intercept) {
    }

    public record Prediction(double probability, List<Reason> topReasons) {
    }

    private static final double MIN_CONTRIBUTION = 0.25;
    private final ModelFile model;

    @Inject
    public RiskModel(@ConfigProperty(name = "risklens.model-path") String path, ObjectMapper mapper) {
        this(load(path, mapper));
    }

    RiskModel(ModelFile model) {
        if (!Arrays.equals(model.features(), FeatureVector.NAMES)) {
            throw new IllegalStateException("Model features " + Arrays.toString(model.features())
                    + " do not match FeatureVector.NAMES " + Arrays.toString(FeatureVector.NAMES));
        }
        this.model = model;
    }

    private static ModelFile load(String path, ObjectMapper mapper) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Model file not found on classpath: " + path);
            }
            return mapper.readValue(in, ModelFile.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read model " + path, ex);
        }
    }

    public String version() {
        return model.version();
    }

    public Prediction predict(FeatureVector fv) {
        double[] x = fv.values();
        double z = model.intercept();
        List<double[]> contributions = new ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            double c = model.coefficients()[i] * (x[i] - model.mean()[i]) / model.std()[i];
            z += c;
            contributions.add(new double[] {i, c});
        }
        double p = 1.0 / (1.0 + Math.exp(-z));
        List<Reason> reasons = contributions.stream()
                .filter(c -> c[1] >= MIN_CONTRIBUTION)
                .sorted(Comparator.comparingDouble((double[] c) -> c[1]).reversed())
                .limit(3)
                .map(c -> explain((int) c[0], c[1], fv))
                .toList();
        return new Prediction(p, reasons);
    }

    /** Turns a feature contribution into a sentence an analyst can read. */
    private static Reason explain(int feature, double contribution, FeatureVector fv) {
        double weight = Math.min(1.0, contribution / 4.0);
        String message = switch (feature) {
            case 0 -> String.format("Amount is %.1fx this customer's 30-day average", fv.amountRatio());
            case 1 -> fv.txLastHour() + " other transactions in the past hour";
            case 2 -> "First payment to this payee";
            case 3 -> "Made between midnight and 5 am local time";
            case 4 -> "Made outside the customer's home country";
            case 5 -> "First time this device is used by the customer";
            case 6 -> "Customer is " + fv.age() + " (higher scam exposure)";
            case 7 -> "Made at an ATM";
            default -> "Transfer to another account";
        };
        return new Reason("MODEL_" + FeatureVector.NAMES[feature].toUpperCase(), message,
                Math.round(weight * 100) / 100.0, "MODEL");
    }
}
