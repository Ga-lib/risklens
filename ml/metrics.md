# Model metrics (lr-v1)

Synthetic data: 60,000 legitimate and 1,800 fraudulent transactions, 0.5% of labels flipped
to mimic real-world label noise; 25% held out for testing. Because the data is simulated, these numbers show
that the pipeline works end to end, not how the model would perform on a real bank's traffic.

| Metric | Value |
|---|---|
| ROC AUC | 0.9033 |
| Average precision (PR AUC) | 0.5007 |

Classification report at probability threshold 0.5:

```
              precision    recall  f1-score   support

       legit      0.993     0.855     0.919     14935
       fraud      0.165     0.831     0.275       515

    accuracy                          0.854     15450
   macro avg      0.579     0.843     0.597     15450
weighted avg      0.966     0.854     0.897     15450
```

Coefficients on standardised features (larger = stronger push towards fraud):

| Feature | Coefficient |
|---|---|
| tx_last_hour | +0.668 |
| new_payee | +0.647 |
| log_amount_ratio | +0.510 |
| transfer | +0.434 |
| new_device | +0.405 |
| night | +0.247 |
| channel_atm | -0.232 |
| elderly | +0.221 |
| foreign | +0.206 |
