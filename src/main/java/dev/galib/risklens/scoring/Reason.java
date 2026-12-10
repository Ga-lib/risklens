package dev.galib.risklens.scoring;

/**
 * Why a transaction got its score.
 *
 * @param code    stable machine-readable code, e.g. NEW_PAYEE
 * @param message plain-language explanation for analysts and customers
 * @param weight  how much this reason pushed the score up (0-1)
 * @param source  RULE or MODEL
 */
public record Reason(String code, String message, double weight, String source) {
}
