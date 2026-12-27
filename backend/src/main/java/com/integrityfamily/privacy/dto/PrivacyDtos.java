package com.integrityfamily.privacy.dto;

import java.time.LocalDateTime;
import java.util.Map;

public final class PrivacyDtos {

    private PrivacyDtos() {}

    public record AiConsentRequest(Long familyId) {}

    public record AiConsentStatus(Long familyId, boolean granted, Long consentId, LocalDateTime grantedAt) {}

    /** Confirmación explícita: el texto debe ser exactamente {@code RETIRARME}. */
    public record WithdrawalRequest(String confirmation) {}

    public record WithdrawalResult(Long userId, int membersAnonymized, int consentsRevoked,
                                   Map<String, Long> recordsDeleted, LocalDateTime withdrawnAt) {}
}
