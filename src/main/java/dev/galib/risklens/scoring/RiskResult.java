package dev.galib.risklens.scoring;

import java.util.List;

/** In-memory scoring result before it is stored. */
public record RiskResult(Decision decision, int score, int modelScore, List<Reason> reasons, String modelVersion) {
}
