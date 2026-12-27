import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiResponse } from '../models/api-response.model';

/** Estado del consentimiento de IA de la persona en una familia (IF-P01, I03). */
export interface AiConsentStatus {
  familyId: number;
  granted: boolean;
  consentId: number | null;
  grantedAt: string | null;
}

export interface WithdrawalResult {
  userId: number;
  membersAnonymized: number;
  consentsRevoked: number;
  recordsDeleted: Record<string, number>;
  withdrawnAt: string;
}

/** Texto exacto que el backend exige para confirmar el retiro. */
export const WITHDRAWAL_CONFIRMATION = 'RETIRARME';

/** Código que devuelve el backend cuando la persona no autorizó la IA. */
export const AI_CONSENT_REQUIRED = 'AI_CONSENT_REQUIRED';

/**
 * Derechos de la persona sobre sus propios datos. El backend resuelve siempre
 * a la persona desde la sesión: aquí nunca se envía el id de otra persona.
 */
@Injectable({ providedIn: 'root' })
export class PrivacyService {
  private readonly http = inject(HttpClient);

  getAiConsent(familyId: number): Observable<AiConsentStatus> {
    return this.http.get<ApiResponse<AiConsentStatus>>(`/api/me/ai-consent?familyId=${familyId}`)
      .pipe(map(r => r.data));
  }

  grantAiConsent(familyId: number): Observable<AiConsentStatus> {
    return this.http.post<ApiResponse<AiConsentStatus>>(`/api/me/ai-consent`, { familyId })
      .pipe(map(r => r.data));
  }

  revokeAiConsent(familyId: number): Observable<AiConsentStatus> {
    return this.http.delete<ApiResponse<AiConsentStatus>>(`/api/me/ai-consent?familyId=${familyId}`)
      .pipe(map(r => r.data));
  }

  exportMyData(): Observable<Blob> {
    return this.http.get(`/api/me/data-export`, { responseType: 'blob' });
  }

  withdraw(confirmation: string): Observable<WithdrawalResult> {
    return this.http.post<ApiResponse<WithdrawalResult>>(`/api/me/withdrawal`, { confirmation })
      .pipe(map(r => r.data));
  }
}

/** true si el error HTTP es el rechazo por falta de consentimiento de IA. */
export function isAiConsentRequired(err: any): boolean {
  return err?.status === 403 && err?.error?.code === AI_CONSENT_REQUIRED;
}
