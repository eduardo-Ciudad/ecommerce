package com.eduardo.ecomerce.dto.output.recovery;

public record RecoveryTemplateOutput(
        String whatsappNumber,
        String whatsappText,
        String emailTo,
        String emailSubject,
        String emailBody,
        String reorderLink
) {
}
