package com.integrityfamily.privacy.controller;

import com.integrityfamily.common.dto.ApiResponse;
import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.common.security.SecurityValidator;
import com.integrityfamily.privacy.dto.PrivacyDtos.AiConsentRequest;
import com.integrityfamily.privacy.dto.PrivacyDtos.AiConsentStatus;
import com.integrityfamily.privacy.dto.PrivacyDtos.WithdrawalRequest;
import com.integrityfamily.privacy.dto.PrivacyDtos.WithdrawalResult;
import com.integrityfamily.privacy.service.AiConsentService;
import com.integrityfamily.privacy.service.PersonalDataExportService;
import com.integrityfamily.privacy.service.WithdrawalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Map;

/**
 * Derechos de la persona sobre sus propios datos (IF-P01, I01/I03). Todo se resuelve
 * desde el usuario autenticado: ningún endpoint acepta el id de otra persona.
 */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
@Tag(name = "Privacidad personal", description = "Consentimiento de IA, exportación de mis datos y retiro del piloto.")
public class PrivacyController {

    private final AiConsentService aiConsentService;
    private final PersonalDataExportService exportService;
    private final WithdrawalService withdrawalService;
    private final SecurityValidator securityValidator;

    @GetMapping("/ai-consent")
    @Operation(summary = "Estado de mi consentimiento de IA en una familia")
    public ApiResponse<AiConsentStatus> aiConsentStatus(@RequestParam Long familyId, Principal principal) {
        securityValidator.validateFamilyOwnership(familyId, principal);
        return ApiResponse.ok(aiConsentService.status(familyId, principal.getName()));
    }

    @PostMapping("/ai-consent")
    @Operation(summary = "Autorizar que la IA procese lo que yo le envíe (chat, reflexiones)")
    public ApiResponse<AiConsentStatus> grantAiConsent(@RequestBody AiConsentRequest request, Principal principal) {
        if (request == null || request.familyId() == null) {
            throw new BusinessException("Falta la familia.", "INVALID_PARAMETER", HttpStatus.BAD_REQUEST);
        }
        securityValidator.validateFamilyOwnership(request.familyId(), principal);
        return ApiResponse.ok(aiConsentService.grant(request.familyId(), principal.getName()));
    }

    @DeleteMapping("/ai-consent")
    @Operation(summary = "Revocar mi consentimiento de IA")
    public ApiResponse<AiConsentStatus> revokeAiConsent(@RequestParam Long familyId, Principal principal) {
        securityValidator.validateFamilyOwnership(familyId, principal);
        return ApiResponse.ok(aiConsentService.revoke(familyId, principal.getName()));
    }

    @GetMapping(value = "/data-export", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Descargar mis registros personales en JSON")
    public ResponseEntity<Map<String, Object>> exportMyData(Principal principal) {
        requireAuthenticated(principal);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"mis-datos-integrity-family.json\"")
                .body(exportService.export(principal.getName()));
    }

    @PostMapping("/withdrawal")
    @Operation(summary = "Retirarme del piloto y borrar mi información personal",
            description = "Irreversible. Requiere {\"confirmation\": \"RETIRARME\"}.")
    public ApiResponse<WithdrawalResult> withdraw(@RequestBody WithdrawalRequest request, Principal principal) {
        requireAuthenticated(principal);
        return ApiResponse.ok(withdrawalService.withdraw(principal.getName(),
                request != null ? request.confirmation() : null));
    }

    private static void requireAuthenticated(Principal principal) {
        if (principal == null) {
            throw new BusinessException("No autenticado.", "UNAUTHENTICATED", HttpStatus.UNAUTHORIZED);
        }
    }
}
