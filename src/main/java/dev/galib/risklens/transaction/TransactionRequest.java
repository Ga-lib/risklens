package dev.galib.risklens.transaction;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** A transaction submitted for scoring. */
public record TransactionRequest(
        @NotBlank @Size(max = 64) @Schema(example = "TX-20261210-0001") String transactionRef,
        @NotBlank @Size(max = 40) @Schema(example = "C-1003") String customerId,
        @NotNull @DecimalMin(value = "0.01", message = "must be greater than 0")
        @DecimalMax(value = "100000000", message = "must be at most 100,000,000") @Schema(example = "950000") BigDecimal amount,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO currency code")
        @Schema(example = "JPY") String currency,
        @NotNull @Schema(example = "ATM") Channel channel,
        @NotNull @Schema(example = "TRANSFER") TransactionType type,
        @Size(max = 64) @Schema(example = "P-NEW-7781") String payeeId,
        @Size(max = 64) @Schema(example = "ATM-TKY-0421") String deviceId,
        @NotBlank @Pattern(regexp = "^[A-Z]{2}$", message = "must be a 2-letter ISO country code")
        @Schema(example = "JP") String country,
        @NotNull @Schema(example = "2026-12-10T14:05:00+09:00") OffsetDateTime occurredAt) {

    /** Stable text form used to detect a reused idempotency key with a different request. */
    public String canonical() {
        return String.join("|", transactionRef, customerId, amount.stripTrailingZeros().toPlainString(), currency,
                channel.name(), type.name(), String.valueOf(payeeId), String.valueOf(deviceId), country,
                occurredAt.toInstant().toString());
    }
}
