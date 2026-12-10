"""
Trains the RiskLens fraud model and exports it as JSON for the Java service.

The data is synthetic: real card or bank fraud data is private, so this script simulates
customers with normal habits and injects known fraud patterns (account takeover, social-
engineering scams that target elderly customers, card testing bursts, mule transfers).

Model: logistic regression on 9 standardised features. It is fast to run in pure Java and
every score can be explained as per-feature contributions (coefficient x standardised value).

Usage:  python train_model.py   ->  ../src/main/resources/model/risk-model-v1.json + metrics.md
"""
import json
import math
from pathlib import Path

import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import average_precision_score, classification_report, roc_auc_score
from sklearn.model_selection import train_test_split

RNG = np.random.default_rng(7)
N_LEGIT = 60_000
FRAUD_RATE = 0.03
LABEL_NOISE = 0.005

# Feature order is a contract with dev.galib.risklens.features.FeatureVector
FEATURES = [
    "log_amount_ratio",  # ln(amount / customer's 30-day average amount); 0 when no history
    "tx_last_hour",      # number of the customer's transactions in the previous 60 minutes
    "new_payee",         # 1 if the customer never paid this payee before
    "night",             # 1 if local time is 00:00-04:59
    "foreign",           # 1 if the transaction country differs from the customer's home country
    "new_device",        # 1 if the device was never used by this customer before
    "elderly",           # 1 if the customer is 70 or older
    "channel_atm",       # 1 for ATM transactions
    "transfer",          # 1 for TRANSFER transactions
]


def legit(n):
    ratio = RNG.lognormal(mean=0.0, sigma=0.7, size=n)
    big = RNG.random(n) < 0.06                      # occasional big purchases (rent, travel, electronics)
    ratio[big] = RNG.uniform(3, 12, big.sum())
    new_payee = RNG.binomial(1, 0.12, n)
    new_payee[big] = RNG.binomial(1, 0.55, big.sum())
    return np.column_stack([
        np.log(ratio),
        RNG.poisson(0.6, n),
        new_payee,
        RNG.binomial(1, 0.06, n),
        RNG.binomial(1, 0.05, n),
        RNG.binomial(1, 0.10, n),
        RNG.binomial(1, 0.15, n),
        RNG.binomial(1, 0.30, n),
        RNG.binomial(1, 0.35, n),
    ])


def fraud(n):
    rows = []
    patterns = RNG.choice(["takeover", "elderly_scam", "card_testing", "mule"], size=n, p=[0.35, 0.25, 0.2, 0.2])
    for p in patterns:
        if p == "takeover":       # stolen credentials: often a new device, sometimes foreign/night, larger transfer
            rows.append([math.log(RNG.uniform(1.2, 10)), RNG.poisson(1.0), RNG.binomial(1, 0.75),
                         RNG.binomial(1, 0.3), RNG.binomial(1, 0.3), RNG.binomial(1, 0.7),
                         RNG.binomial(1, 0.1), 0, RNG.binomial(1, 0.8)])
        elif p == "elderly_scam":  # phone scam: elderly customer sends a large sum to a new payee, often at an ATM
            rows.append([math.log(RNG.uniform(2, 20)), RNG.poisson(0.5), RNG.binomial(1, 0.85),
                         RNG.binomial(1, 0.08), 0, RNG.binomial(1, 0.1), RNG.binomial(1, 0.85),
                         RNG.binomial(1, 0.6), RNG.binomial(1, 0.9)])
        elif p == "card_testing":  # several small attempts in a short burst
            rows.append([math.log(RNG.uniform(0.05, 0.8)), RNG.poisson(3) + 1, RNG.binomial(1, 0.4),
                         RNG.binomial(1, 0.25), RNG.binomial(1, 0.3), RNG.binomial(1, 0.5), 0, 0, 0])
        else:                      # mule: transfers to new payees, moderately sized
            rows.append([math.log(RNG.uniform(1.0, 5)), RNG.poisson(1.5), RNG.binomial(1, 0.85),
                         RNG.binomial(1, 0.15), RNG.binomial(1, 0.1), RNG.binomial(1, 0.3), 0,
                         RNG.binomial(1, 0.2), 1])
    return np.array(rows, dtype=float)


def main():
    n_fraud = int(N_LEGIT * FRAUD_RATE)
    X = np.vstack([legit(N_LEGIT), fraud(n_fraud)]).astype(float)
    y = np.concatenate([np.zeros(N_LEGIT), np.ones(n_fraud)])
    flip = RNG.random(len(y)) < LABEL_NOISE              # real labels are noisy (late chargebacks, mistakes)
    y[flip] = 1 - y[flip]
    X_train, X_test, y_train, y_test = train_test_split(X, y, test_size=0.25, stratify=y, random_state=7)

    mean = X_train.mean(axis=0)
    std = X_train.std(axis=0)
    std[std == 0] = 1.0
    model = LogisticRegression(max_iter=2000, class_weight="balanced", C=1.0)
    model.fit((X_train - mean) / std, y_train)

    proba = model.predict_proba((X_test - mean) / std)[:, 1]
    auc = roc_auc_score(y_test, proba)
    ap = average_precision_score(y_test, proba)
    report = classification_report(y_test, (proba >= 0.5).astype(int), target_names=["legit", "fraud"], digits=3)

    out = Path(__file__).resolve().parent.parent / "src/main/resources/model/risk-model-v1.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps({
        "version": "lr-v1",
        "type": "logistic_regression",
        "features": FEATURES,
        "mean": [round(v, 6) for v in mean],
        "std": [round(v, 6) for v in std],
        "coefficients": [round(v, 6) for v in model.coef_[0]],
        "intercept": round(float(model.intercept_[0]), 6),
        "metrics": {"roc_auc": round(auc, 4), "average_precision": round(ap, 4),
                    "test_rows": int(len(y_test)), "fraud_rate": FRAUD_RATE},
    }, indent=2))

    metrics = Path(__file__).resolve().parent / "metrics.md"
    coef_lines = "\n".join(f"| {f} | {c:+.3f} |" for f, c in sorted(zip(FEATURES, model.coef_[0]), key=lambda t: -abs(t[1])))
    metrics.write_text(f"""# Model metrics (lr-v1)

Synthetic data: {N_LEGIT:,} legitimate and {n_fraud:,} fraudulent transactions, {LABEL_NOISE:.1%} of labels flipped\nto mimic real-world label noise; 25% held out for testing. Because the data is simulated, these numbers show\nthat the pipeline works end to end, not how the model would perform on a real bank's traffic.

| Metric | Value |
|---|---|
| ROC AUC | {auc:.4f} |
| Average precision (PR AUC) | {ap:.4f} |

Classification report at probability threshold 0.5:

```
{report}```

Coefficients on standardised features (larger = stronger push towards fraud):

| Feature | Coefficient |
|---|---|
{coef_lines}
""")
    print(f"ROC AUC {auc:.4f}  PR AUC {ap:.4f}")
    print(report)
    print("wrote", out)


if __name__ == "__main__":
    main()
