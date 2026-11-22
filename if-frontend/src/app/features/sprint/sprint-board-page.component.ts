import {
  Component, OnInit, ChangeDetectionStrategy,
  signal, computed, inject
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { ApiService } from '../../core/services/api.service';
import {
  MissionParticipantsComponent, ParticipantOption, ParticipationResponse
} from '../../shared/components/mission-participants.component';
import {
  SprintService, Sprint, CreateSprintRequest,
  CreateDailyRequest, CloseSprintRequest
} from '../../core/services/sprint.service';
import { FamilyStateService } from '../../core/services/family-state.service';
import { AuthService } from '../../core/services/auth.service';
import { AttemptStatus, ATTEMPT_STATUS_OPTIONS } from '../../../domain/constants/attemptStatusDomain';
import {
  MissionStatus, MISSION_STATUS_TEXT, countMissions, isMissionActive, missionProgressPercent
} from '../../../domain/constants/missionStatusDomain';

type View = 'board' | 'daily-form' | 'close-form' | 'create-form' | 'history' | 'retro';

@Component({
  selector: 'app-sprint-board-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, MissionParticipantsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './sprint-board-page.component.html',
  styleUrls: ['./sprint-board-page.component.css']
})
export class SprintBoardPageComponent implements OnInit {
  private sprintSvc  = inject(SprintService);
  private familySvc  = inject(FamilyStateService);
  private http       = inject(HttpClient);
  private api        = inject(ApiService);
  private auth       = inject(AuthService);
  router = inject(Router);

  // ── State ──────────────────────────────────────────────────────────────
  sprint    = signal<Sprint | null>(null);
  history   = signal<Sprint[]>([]);
  loading   = signal(true);
  view      = signal<View>('board');
  actionMsg = signal('');
  actionErr = signal('');
  busy      = signal(false);
  /** ADR-019: miembros de la familia que pueden proponerse como participantes. */
  members   = signal<ParticipantOption[]>([]);

  // ── Computed ───────────────────────────────────────────────────────────
  familyId = computed(() => this.familySvc.getSelectedFamilyId());

  missionCounts     = computed(() => countMissions(this.sprint()?.missions));
  completedMissions = computed(() => this.missionCounts().completed);
  // Cambiadas por acuerdo y pospuestas no cuentan como incumplimiento.
  totalMissions     = computed(() => this.missionCounts().committed);
  missionPct        = computed(() => missionProgressPercent(this.sprint()?.missions));
  missionStatusText = MISSION_STATUS_TEXT as Record<string, string>;
  /** Miembro propio de quien mira, resuelto por email (fallback: el guardado en FamilyState). */
  private ownMemberId = signal<number | null>(null);
  currentMemberId   = computed(() => this.ownMemberId() ?? this.familySvc.currentMemberId());
  readonly isMissionActive = isMissionActive;

  daysLeft = computed(() => {
    const s = this.sprint();
    if (!s?.endDate) return null;
    const diff = Math.ceil(
      (new Date(s.endDate).getTime() - Date.now()) / 86_400_000
    );
    return Math.max(0, diff);
  });

  todayCheckin = computed(() => {
    const today = new Date().toISOString().slice(0, 10);
    return (this.sprint()?.dailies ?? []).some(d => d.checkinDate === today);
  });

  recentDailies = computed(() =>
    [...(this.sprint()?.dailies ?? [])]
      .sort((a, b) => b.checkinDate.localeCompare(a.checkinDate))
      .slice(0, 5)
  );

  // ── Forms ──────────────────────────────────────────────────────────────
  // Create sprint
  createObj      = '';
  createRisk     = 'emociones';
  createDuration = 14;
  createMissions = ['', '', ''];

  // Daily
  dailyYesterday = '';
  dailyToday     = '';
  dailyBlockage  = '';
  dailyResolution = '';
  dailyEmotion   = 'BIEN';
  dailyMember    = '';
  dailyAttempt: AttemptStatus | '' = '';
  readonly attemptStatusOptions = ATTEMPT_STATUS_OPTIONS;

  // Close sprint
  closeWell       = '';
  closeDifficult  = '';
  closeLearn      = '';
  closeAdjust     = '';
  closeTension    = 5;
  closeMindful    = 5;
  closeShared     = 5;
  closePositive   = 5;
  closePersist    = 5;

  // ── Lifecycle ──────────────────────────────────────────────────────────
  ngOnInit() {
    const fid = this.familyId();
    if (!fid) { this.router.navigate(['/families']); return; }
    this.loadSprint(fid);
    this.loadMembers(fid);
  }

  private loadMembers(fid: number) {
    this.http.get<any>(`${this.api.base}/members/family/${fid}`).subscribe({
      next: r => {
        const list: any[] = (r?.data ?? []).filter((m: any) => m.active !== false);
        this.members.set(list.map(m => ({ id: m.id, name: m.firstName || m.fullName })));
        const email = (this.auth.currentUserValue?.email ?? '').toLowerCase();
        const me = email ? list.find(m => (m.email ?? '').toLowerCase() === email) : null;
        if (me) this.ownMemberId.set(me.id);
      },
      error: () => this.members.set([])
    });
  }

  /** Mensaje del backend o uno genérico; el 409 MISSION_NOT_ACCEPTED explica por qué no se puede cumplir. */
  private showError(err: any, fallback: string) {
    this.actionErr.set(err?.error?.message || fallback);
  }

  setParticipants(missionId: number, memberIds: number[]) {
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    this.sprintSvc.setParticipants(s.id, missionId, memberIds).subscribe({
      next: updated => { this.sprint.set(updated); this.busy.set(false); },
      error: err => { this.showError(err, 'No se pudieron guardar los participantes.'); this.busy.set(false); }
    });
  }

  respondParticipation(missionId: number, r: ParticipationResponse) {
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    this.sprintSvc.respondParticipation(s.id, missionId, r.memberId, r.acceptance).subscribe({
      next: updated => { this.sprint.set(updated); this.busy.set(false); },
      error: err => { this.showError(err, 'No se pudo registrar la respuesta.'); this.busy.set(false); }
    });
  }

  private loadSprint(fid: number) {
    this.loading.set(true);
    this.sprintSvc.getActive(fid).subscribe({
      next: s => { this.sprint.set(s); this.loading.set(false); },
      error: () => { this.sprint.set(null); this.loading.set(false); }
    });
  }

  // ── Actions ────────────────────────────────────────────────────────────
  toggle(missionId: number) {
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    this.sprintSvc.toggleMission(s.id, missionId).subscribe({
      next: updated => { this.sprint.set(updated); this.busy.set(false); },
      error: err => { this.showError(err, 'No se pudo actualizar la misión.'); this.busy.set(false); }
    });
  }

  setStatus(missionId: number, status: MissionStatus, event: Event) {
    event.stopPropagation();
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    this.sprintSvc.setMissionStatus(s.id, missionId, status).subscribe({
      next: updated => { this.sprint.set(updated); this.busy.set(false); },
      error: err => { this.showError(err, 'No se pudo actualizar la misión.'); this.busy.set(false); }
    });
  }

  submitDaily() {
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    const req: CreateDailyRequest = {
      yesterdayText:    this.dailyYesterday,
      todayText:        this.dailyToday,
      blockagesText:    this.dailyBlockage,
      resolutionText:   this.dailyResolution,
      emotionalIndicator: this.dailyEmotion,
      memberName:       this.dailyMember,
      attemptStatus:    this.dailyAttempt || null
    };
    this.sprintSvc.submitDaily(s.id, req).subscribe({
      next: () => {
        this.actionMsg.set('Daily registrado. ¡Gracias por tu conciencia!');
        this.busy.set(false);
        this.view.set('board');
        this.loadSprint(this.familyId()!);
        this.resetDailyForm();
        setTimeout(() => this.actionMsg.set(''), 4000);
      },
      error: e => {
        this.actionErr.set(e?.error?.message ?? 'Error al guardar el daily.');
        this.busy.set(false);
      }
    });
  }

  submitClose() {
    const s = this.sprint();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    const req: CloseSprintRequest = {
      whatWentWell:         this.closeWell,
      whatWasDifficult:     this.closeDifficult,
      whatLearned:          this.closeLearn,
      whatToAdjust:         this.closeAdjust,
      tensionLevel:         this.closeTension,
      mindfulCompliance:    this.closeMindful,
      sharedTime:           this.closeShared,
      positiveInteractions: this.closePositive,
      emotionalPersistence: this.closePersist
    };
    this.sprintSvc.closeSprint(s.id, req).subscribe({
      next: updated => {
        this.sprint.set(updated);
        this.actionMsg.set('Sprint cerrado. ¡Excelente trabajo en equipo!');
        this.busy.set(false);
        this.view.set('retro');
        setTimeout(() => this.actionMsg.set(''), 5000);
      },
      error: e => {
        this.actionErr.set(e?.error?.message ?? 'Error al cerrar el sprint.');
        this.busy.set(false);
      }
    });
  }

  submitCreate() {
    const fid = this.familyId();
    if (!fid || this.busy()) return;
    this.busy.set(true);
    this.actionErr.set('');
    const missions = this.createMissions.map(m => m.trim()).filter(Boolean);
    const req: CreateSprintRequest = {
      objective:    this.createObj,
      riskDimension: this.createRisk,
      durationDays: this.createDuration,
      missions
    };
    this.sprintSvc.create(fid, req).subscribe({
      next: s => {
        this.sprint.set(s);
        this.actionMsg.set('Sprint creado. ¡El equipo está en marcha!');
        this.busy.set(false);
        this.view.set('board');
        setTimeout(() => this.actionMsg.set(''), 4000);
      },
      error: e => {
        this.actionErr.set(e?.error?.message ?? 'Error al crear el sprint.');
        this.busy.set(false);
      }
    });
  }

  loadHistory() {
    const fid = this.familyId();
    if (!fid) return;
    this.view.set('history');
    this.sprintSvc.getHistory(fid).subscribe({
      next: h => this.history.set(h),
      error: () => this.history.set([])
    });
  }

  addMissionField()    { this.createMissions.push(''); }
  removeMission(i: number) { this.createMissions.splice(i, 1); }

  private resetDailyForm() {
    this.dailyYesterday = ''; this.dailyToday = '';
    this.dailyBlockage  = ''; this.dailyResolution = '';
    this.dailyEmotion = 'BIEN'; this.dailyMember = ''; this.dailyAttempt = '';
  }

  statusLabel(status: string): string {
    return ({ ACTIVE: 'Activo', CLOSED: 'Cerrado', CANCELLED: 'Cancelado' } as any)[status] ?? status;
  }

  emotionEmoji(e: string): string {
    return ({ BIEN: '😊', REGULAR: '😐', MAL: '😔', EXCELENTE: '🤩', MUY_MAL: '😢' } as any)[e] ?? '•';
  }

  trackByMission(_: number, m: any) { return m.id; }
  trackByDaily(_: number, d: any)   { return d.id; }
  trackBySprint(_: number, s: any)  { return s.id; }
}
