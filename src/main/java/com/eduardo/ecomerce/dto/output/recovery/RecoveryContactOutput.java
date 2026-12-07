package com.eduardo.ecomerce.dto.output.recovery;

import com.eduardo.ecomerce.domain.recovery.RecoveryChannel;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RecoveryContactOutput(
        UUID id,
        RecoveryChannel channel,
        String note,
        OffsetDateTime contactedAt
) {
}
