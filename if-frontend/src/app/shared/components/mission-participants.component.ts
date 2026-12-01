import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  ACCEPTANCE_OVERALL_TEXT, ACCEPTANCE_TEXT, MissionAcceptance, MissionAcceptanceOverall, MissionParticipant
} from '../../../domain/constants/missionStatusDomain';

export interface ParticipantOption { id: number; name: string; }
export interface ParticipationResponse { memberId: number; acceptance: Exclude<MissionAcceptance, 'PROPOSED'>; }

/**
 * Participantes de una misión de sprint y su aceptación individual (ADR-019).
 *
 * Proponer a alguien no lo compromete: entra "sin responder". Cada persona responde por
 * la suya. Por alguien sin cuenta (p. ej. un niño) otro miembro registra lo que dijo, y
 * queda marcado como tal. "No aceptó" no se presenta como falta.
 */
@Component({
  selector: 'app-mission-participants',
  standalone: true,
  imports: [CommonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mp" (click)="$event.stopPropagation()">
      <div class="mp-row" *ngIf="participants.length || editable">
        <span *ngFor="let p of participants; trackBy: trackById" class="mp-chip"
              [class.ok]="p.acceptance === 'ACCEPTED'" [class.no]="p.acceptance === 'DECLINED'"
              [attr.title]="p.recordedSource === 'TOLD_BY_OTHER' ? 'Registrado por otra persona' : null">
          {{ p.memberName }} · {{ acceptanceText[p.acceptance] }}<ng-container *ngIf="p.recordedSource === 'TOLD_BY_OTHER'"> (registrado por otro)</ng-container>
        </span>
        <span *ngIf="overall && overall !== 'NONE'" class="mp-overall" [class.no]="overall === 'DECLINED'">
          {{ overallText[overall] }}
        </span>
        <button *ngIf="editable && !editing" type="button" class="mp-btn mp-link" (click)="startEditing()">
          {{ participants.length ? 'Cambiar participantes' : 'Proponer participantes' }}
        </button>
      </div>

      <ng-container *ngIf="editable">
        <ng-container *ngFor="let p of participants; trackBy: trackById">
          <div class="mp-row" *ngIf="canRespondFor(p) as mode">
            <span class="mp-ask">{{ mode === 'self' ? '¿Participas en esta misión?' : '¿Qué dijo ' + p.memberName + '?' }}</span>
            <button type="button" class="mp-btn" [class.on]="p.acceptance === 'ACCEPTED'"
                    (click)="respond.emit({ memberId: p.memberId, acceptance: 'ACCEPTED' })">
              {{ mode === 'self' ? 'Acepto' : 'Dijo que sí' }}
            </button>
            <button type="button" class="mp-btn" [class.on]="p.acceptance === 'DECLINED'"
                    (click)="respond.emit({ memberId: p.memberId, acceptance: 'DECLINED' })">
              {{ mode === 'self' ? 'No acepto' : 'Dijo que no' }}
            </button>
          </div>
        </ng-container>

        <div class="mp-edit" *ngIf="editing">
          <span class="mp-ask">¿Quiénes participan? Cada persona aceptará o no la suya.</span>
          <label *ngFor="let m of members; trackBy: trackOption" class="mp-check">
            <input type="checkbox" [checked]="selected.has(m.id)" (change)="toggleSelected(m.id)">
            {{ m.name }}
          </label>
          <div class="mp-row">
            <button type="button" class="mp-btn on" (click)="save()">Guardar</button>
            <button type="button" class="mp-btn" (click)="editing = false">Cancelar</button>
          </div>
        </div>
      </ng-container>
    </div>
  `,
  styles: [`
    .mp { display: flex; flex-direction: column; gap: .35rem; width: 100%; margin-top: .35rem; }
    .mp-row { display: flex; flex-wrap: wrap; align-items: center; gap: .35rem; }
    .mp-chip { font-size: .7rem; padding: .1rem .5rem; border-radius: 999px;
               border: 1px solid #475569; color: #94a3b8; }
    .mp-chip.ok { border-color: #10b981; color: #6ee7b7; }
    .mp-chip.no { border-color: #94a3b8; color: #cbd5e1; }
    .mp-overall { font-size: .7rem; color: #a5b4fc; }
    .mp-overall.no { color: #cbd5e1; }
    .mp-ask { font-size: .75rem; color: #cbd5e1; }
    .mp-btn { font-size: .7rem; padding: .2rem .6rem; border-radius: 6px; cursor: pointer;
              border: 1px solid #475569; background: transparent; color: #cbd5e1; }
    .mp-btn.on { border-color: #6366f1; background: #6366f1; color: #fff; }
    .mp-link { border: none; text-decoration: underline; padding: 0; color: #a5b4fc; }
    .mp-edit { display: flex; flex-direction: column; gap: .3rem; padding: .5rem;
               border: 1px dashed #475569; border-radius: 8px; }
    .mp-check { font-size: .75rem; color: #cbd5e1; display: flex; gap: .4rem; align-items: center; }
  `]
})
export class MissionParticipantsComponent {
  @Input() participants: MissionParticipant[] = [];
  @Input() overall: MissionAcceptanceOverall | null | undefined = 'NONE';
  @Input() members: ParticipantOption[] = [];
  /** Miembro de quien mira; null si no tiene perfil de miembro (no puede responder). */
  @Input() currentMemberId: number | null = null;
  /** Sprint activo y misión no completada. */
  @Input() editable = false;

  @Output() participantsChange = new EventEmitter<number[]>();
  @Output() respond = new EventEmitter<ParticipationResponse>();

  readonly acceptanceText = ACCEPTANCE_TEXT;
  readonly overallText = ACCEPTANCE_OVERALL_TEXT;

  editing = false;
  selected = new Set<number>();

  /** 'self' si es la propia persona; 'proxy' si no tiene cuenta y quien mira es miembro; null si no corresponde. */
  canRespondFor(p: MissionParticipant): 'self' | 'proxy' | null {
    if (this.currentMemberId == null) return null;
    if (p.memberId === this.currentMemberId) return 'self';
    return p.hasAccount ? null : 'proxy';
  }

  startEditing(): void {
    this.selected = new Set(this.participants.map(p => p.memberId));
    this.editing = true;
  }

  toggleSelected(id: number): void {
    if (this.selected.has(id)) this.selected.delete(id); else this.selected.add(id);
  }

  save(): void {
    this.participantsChange.emit([...this.selected]);
    this.editing = false;
  }

  trackById(_: number, p: MissionParticipant) { return p.memberId; }
  trackOption(_: number, m: ParticipantOption) { return m.id; }
}
