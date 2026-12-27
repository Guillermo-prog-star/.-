import { Component, OnInit, inject, signal, computed, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/services/auth.service';
import { FamilyStateService } from '../../core/services/family-state.service';
import {
  PrivacyService, AiConsentStatus, WithdrawalResult, WITHDRAWAL_CONFIRMATION,
} from '../../core/services/privacy.service';

/**
 * Mi privacidad (IF-P01, I01/I03): la persona decide si la IA procesa lo que le
 * envía, descarga sus registros y puede retirarse del piloto. Todo actúa sobre
 * la persona que inició sesión, nunca sobre otra.
 */
@Component({
  selector: 'app-privacy-page',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule],
  styles: [`
    :host { display: block; max-width: 760px; }
    h1 { font-size: 28px; font-weight: 800; color: #fff; margin: 0 0 6px; letter-spacing: -0.02em; }
    .lead { color: rgba(255,255,255,0.55); font-size: 14px; margin: 0 0 28px; line-height: 1.5; }
    .card {
      background: rgba(255,255,255,0.03); border: 1px solid rgba(255,255,255,0.08);
      border-radius: 20px; padding: 24px; margin-bottom: 20px;
    }
    .card h2 { font-size: 17px; font-weight: 700; color: #fff; margin: 0 0 8px; }
    .card p, .card li { color: rgba(255,255,255,0.65); font-size: 14px; line-height: 1.55; }
    .card ul { margin: 8px 0 0; padding-left: 20px; list-style: disc; }
    .status { display: inline-block; font-size: 13px; font-weight: 600; padding: 4px 12px; border-radius: 999px; margin: 8px 0 16px; }
    .status.on  { background: rgba(52,211,153,0.15); color: #6ee7b7; }
    .status.off { background: rgba(255,255,255,0.08); color: rgba(255,255,255,0.7); }
    .actions { display: flex; gap: 12px; flex-wrap: wrap; margin-top: 16px; }
    button {
      border: none; border-radius: 12px; padding: 11px 18px; font-size: 14px; font-weight: 600;
      cursor: pointer; min-height: 44px;
    }
    button:disabled { opacity: 0.5; cursor: not-allowed; }
    .primary { background: #6366f1; color: #fff; }
    .secondary { background: rgba(255,255,255,0.08); color: #fff; }
    .danger { background: #dc2626; color: #fff; }
    .danger-card { border-color: rgba(220,38,38,0.35); }
    label { display: block; color: rgba(255,255,255,0.75); font-size: 14px; margin: 14px 0 6px; }
    input[type=text] {
      width: 100%; max-width: 320px; box-sizing: border-box; padding: 10px 12px; border-radius: 10px;
      border: 1px solid rgba(255,255,255,0.15); background: rgba(0,0,0,0.25); color: #fff; font-size: 15px;
    }
    .msg { font-size: 14px; margin-top: 12px; }
    .msg.ok { color: #6ee7b7; }
    .msg.err { color: #fca5a5; }
    .note { font-size: 13px; color: rgba(255,255,255,0.45); margin-top: 10px; }
  `],
  template: `
    <h1>Mi privacidad</h1>
    <p class="lead">
      Tus registros son tuyos. Aquí decides si la inteligencia artificial puede acompañarte,
      descargas lo que has registrado y, si lo deseas, te retiras del piloto. Estas opciones
      solo afectan tu propia información.
    </p>

    <!-- ── Acompañamiento con IA ── -->
    <section class="card" aria-labelledby="ai-title">
      <h2 id="ai-title">Acompañamiento con inteligencia artificial</h2>
      <p>
        Si lo autorizas, la IA puede leer lo que tú le envíes expresamente (mensajes del chat,
        notas de voz y reflexiones) para ayudarte a organizar ideas, formular preguntas y
        explorar alternativas. Sus respuestas pueden contener errores: tú decides qué tomar.
      </p>
      <p>Sin esta autorización, el chat con IA no está disponible y tus reflexiones se analizan sin enviarse a la IA. El resto de Integrity Family funciona igual.</p>

      @if (!familyId()) {
        <p class="note">Selecciona primero tu familia para ver o cambiar esta autorización.</p>
      } @else {
        @if (aiStatus(); as s) {
          <span class="status" [class.on]="s.granted" [class.off]="!s.granted">
            {{ s.granted ? 'Autorizado' : 'No autorizado' }}
          </span>
          @if (s.granted && s.grantedAt) {
            <p class="note">Autorizado el {{ s.grantedAt | date:'dd/MM/yyyy HH:mm' }}. Puedes revocarlo cuando quieras.</p>
          }
          <div class="actions">
            @if (s.granted) {
              <button class="secondary" (click)="revokeAi()" [disabled]="busy()">Revocar autorización</button>
            } @else {
              <button class="primary" (click)="grantAi()" [disabled]="busy()">Autorizar el uso de IA</button>
            }
          </div>
        } @else if (!aiError()) {
          <p class="note">Consultando…</p>
        }
        @if (isAdmin()) {
          <p class="note">Tu cuenta es administradora: no necesita esta autorización para usar la IA.</p>
        }
        @if (aiError()) { <p class="msg err">{{ aiError() }}</p> }
      }
    </section>

    <!-- ── Exportación ── -->
    <section class="card" aria-labelledby="export-title">
      <h2 id="export-title">Descargar mis datos</h2>
      <p>
        Obtén un archivo con todo lo que has registrado: tu perfil, diario, diario biográfico,
        bitácoras privadas, bienestar, reflexiones, mensajes de chat y tus autorizaciones.
        No incluye lo que escribieron otras personas de tu familia.
      </p>
      <div class="actions">
        <button class="secondary" (click)="exportData()" [disabled]="busy()">Descargar mis datos</button>
      </div>
      @if (exportMsg()) { <p class="msg" [class.ok]="!exportFailed()" [class.err]="exportFailed()">{{ exportMsg() }}</p> }
    </section>

    <!-- ── Retiro ── -->
    <section class="card danger-card" aria-labelledby="withdraw-title">
      <h2 id="withdraw-title">Retirarme del piloto</h2>
      <p>Puedes retirarte en cualquier momento, sin penalización. Al hacerlo:</p>
      <ul>
        <li>Se borra lo que escribiste: diario, diario biográfico, bitácoras privadas, bienestar, días críticos, reflexiones y tus mensajes de chat.</li>
        <li>Se revocan todas tus autorizaciones.</li>
        <li>Tu nombre, email, teléfono y documento se eliminan de tu perfil y tu cuenta deja de funcionar.</li>
        <li>Los acuerdos y planes compartidos de tu familia se conservan, sin identificarte.</li>
      </ul>
      <p><strong>No se puede deshacer.</strong> Si quieres conservar una copia, descarga tus datos antes.</p>

      @if (isAdmin()) {
        <p class="note">La cuenta administradora no puede retirarse desde aquí.</p>
      } @else {
        <label for="confirm">Para confirmar, escribe <strong>{{ confirmationWord }}</strong></label>
        <input id="confirm" type="text" autocomplete="off" [(ngModel)]="confirmation" [disabled]="busy()">
        <div class="actions">
          <button class="danger" (click)="withdraw()" [disabled]="busy() || confirmation !== confirmationWord">
            Retirarme y borrar mi información
          </button>
        </div>
      }
      @if (withdrawError()) { <p class="msg err">{{ withdrawError() }}</p> }
    </section>
  `,
})
export class PrivacyPageComponent implements OnInit {
  private readonly privacy = inject(PrivacyService);
  private readonly auth = inject(AuthService);
  private readonly familyState = inject(FamilyStateService);

  readonly confirmationWord = WITHDRAWAL_CONFIRMATION;
  confirmation = '';

  readonly familyId = computed(() => this.familyState.currentFamilyId() || null);
  readonly isAdmin = computed(() => this.auth.user()?.role === 'ADMIN');
  readonly aiStatus = signal<AiConsentStatus | null>(null);
  readonly aiError = signal<string | null>(null);
  readonly busy = signal(false);
  readonly exportMsg = signal<string | null>(null);
  readonly exportFailed = signal(false);
  readonly withdrawError = signal<string | null>(null);

  ngOnInit(): void {
    this.loadAiStatus();
  }

  private loadAiStatus(): void {
    const id = this.familyId();
    if (!id) return;
    this.privacy.getAiConsent(id).subscribe({
      next: s => this.aiStatus.set(s),
      error: () => this.aiError.set('No pudimos consultar tu autorización. Intenta de nuevo más tarde.'),
    });
  }

  grantAi(): void { this.changeAi(true); }
  revokeAi(): void { this.changeAi(false); }

  private changeAi(grant: boolean): void {
    const id = this.familyId();
    if (!id) return;
    this.busy.set(true);
    this.aiError.set(null);
    const call = grant ? this.privacy.grantAiConsent(id) : this.privacy.revokeAiConsent(id);
    call.subscribe({
      next: s => { this.aiStatus.set(s); this.busy.set(false); },
      error: () => { this.aiError.set('No se pudo guardar el cambio. Intenta de nuevo.'); this.busy.set(false); },
    });
  }

  exportData(): void {
    this.busy.set(true);
    this.exportMsg.set(null);
    this.privacy.exportMyData().subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'mis-datos-integrity-family.json';
        a.click();
        URL.revokeObjectURL(url);
        this.exportFailed.set(false);
        this.exportMsg.set('Listo: se descargó tu archivo.');
        this.busy.set(false);
      },
      error: () => {
        this.exportFailed.set(true);
        this.exportMsg.set('No se pudo generar el archivo. Intenta de nuevo.');
        this.busy.set(false);
      },
    });
  }

  withdraw(): void {
    if (this.confirmation !== this.confirmationWord) return;
    this.busy.set(true);
    this.withdrawError.set(null);
    this.privacy.withdraw(this.confirmation).subscribe({
      next: (_: WithdrawalResult) => {
        this.busy.set(false);
        this.auth.logout();
      },
      error: err => {
        this.withdrawError.set(err?.error?.message ?? 'No se pudo completar el retiro. Intenta de nuevo.');
        this.busy.set(false);
      },
    });
  }
}
