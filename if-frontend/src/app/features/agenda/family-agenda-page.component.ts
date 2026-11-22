import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../core/services/api.service';
import { FamilyStateService } from '../../core/services/family-state.service';
import {
  AGENDA_REASON_TEXT, AGENDA_SOURCE_TEXT, AgendaItem, FamilyAgenda,
  agendaLink, agendaPeopleText, isAgendaEmpty
} from '../../../domain/constants/agendaDomain';

interface Column { key: 'now' | 'thisWeek' | 'waiting'; title: string; hint: string; }

/**
 * "¿Qué me toca y qué está esperando?" (docs/metodo-cotidiano-familiar.md, paso 4).
 * Solo lectura: cada asunto lleva a la pantalla donde se actúa sobre él.
 */
@Component({
  selector: 'app-family-agenda-page',
  standalone: true,
  imports: [CommonModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="ag">
      <header class="ag-head">
        <h1>Qué me toca</h1>
        <p class="ag-sub">Lo tuyo, lo que espera a otros y lo que nadie ha asumido. Qué va primero lo deciden ustedes.</p>
      </header>

      @if (loading()) {
        <p class="ag-msg">Cargando…</p>
      } @else if (error()) {
        <p class="ag-msg ag-err">{{ error() }}</p>
      } @else {
      @if (agenda(); as a) {
        @if (a.viewerMemberId === null) {
          <p class="ag-note">No encontramos tu perfil de miembro en esta familia, así que solo ves lo que está en espera.</p>
        }
        @if (isEmpty(a)) {
          <p class="ag-msg">No hay nada pendiente en el sprint activo ni en el plan para esta semana.</p>
        }
        <div class="ag-cols">
          @for (col of columns; track col.key) {
            <div class="ag-col">
              <h2>{{ col.title }} <span class="ag-count">{{ a[col.key].length }}</span></h2>
              <p class="ag-hint">{{ col.hint }}</p>
              @for (item of a[col.key]; track item.source + item.id) {
                <a class="ag-item" [routerLink]="link(item)" [class.ag-declined]="item.reason === 'DECLINED'">
                  <span class="ag-reason">{{ reasonText[item.reason] }}</span>
                  <span class="ag-title">{{ item.title }}</span>
                  <span class="ag-meta">
                    {{ sourceText[item.source] }}@if (item.due) { · {{ item.due | date:'EEE d MMM':'':'es-CO' }} }
                  </span>
                  @if (people(item); as ppl) { <span class="ag-people">{{ ppl }}</span> }
                </a>
              } @empty {
                <p class="ag-empty">Nada aquí.</p>
              }
            </div>
          }
        </div>
        @if (a.laterCount > 0) {
          <p class="ag-later">Y {{ a.laterCount }} asunto{{ a.laterCount > 1 ? 's' : '' }} tuyo{{ a.laterCount > 1 ? 's' : '' }} para más adelante.</p>
        }
        <p class="ag-updated">Actualizado {{ a.generatedAt | date:'d MMM, HH:mm':'':'es-CO' }}. Incluye el sprint activo y las tareas con fecha del plan aceptado.</p>
      }
      }
    </section>
  `,
  styles: [`
    .ag { padding: 1.5rem; max-width: 1200px; margin: 0 auto; color: #e2e8f0; }
    .ag-head h1 { font-size: 1.5rem; font-weight: 700; margin: 0; }
    .ag-sub { color: #94a3b8; font-size: .9rem; margin: .25rem 0 1rem; }
    .ag-cols { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 1rem; }
    .ag-col { background: rgba(15, 23, 42, .6); border: 1px solid #334155; border-radius: 12px; padding: 1rem; }
    .ag-col h2 { font-size: 1rem; font-weight: 700; margin: 0; display: flex; align-items: center; gap: .5rem; }
    .ag-count { font-size: .75rem; background: #334155; border-radius: 999px; padding: 0 .5rem; }
    .ag-hint { font-size: .75rem; color: #94a3b8; margin: .25rem 0 .75rem; }
    .ag-item { display: flex; flex-direction: column; gap: .2rem; padding: .7rem; margin-bottom: .5rem;
               border: 1px solid #334155; border-radius: 10px; text-decoration: none; color: inherit; }
    .ag-item:hover { border-color: #6366f1; }
    .ag-declined { border-style: dashed; }
    .ag-reason { font-size: .7rem; color: #a5b4fc; text-transform: uppercase; letter-spacing: .03em; }
    .ag-title { font-size: .9rem; font-weight: 600; }
    .ag-meta, .ag-people { font-size: .75rem; color: #94a3b8; }
    .ag-empty, .ag-msg, .ag-later, .ag-updated { font-size: .85rem; color: #94a3b8; }
    .ag-note { font-size: .85rem; color: #fcd34d; margin-bottom: .75rem; }
    .ag-err { color: #fca5a5; }
    .ag-later { margin-top: 1rem; }
    .ag-updated { font-size: .75rem; margin-top: .5rem; }
  `]
})
export class FamilyAgendaPageComponent implements OnInit {
  private http = inject(HttpClient);
  private api = inject(ApiService);
  private familyState = inject(FamilyStateService);

  readonly columns: Column[] = [
    { key: 'now', title: 'Ahora', hint: 'Para hoy, ya vencido, o una respuesta que te toca dar.' },
    { key: 'thisWeek', title: 'Esta semana', hint: 'Lo tuyo, ya aceptado, para los próximos 7 días.' },
    { key: 'waiting', title: 'En espera', hint: 'Depende de otros o nadie lo ha asumido.' },
  ];
  readonly reasonText = AGENDA_REASON_TEXT;
  readonly sourceText = AGENDA_SOURCE_TEXT;
  readonly link = agendaLink;
  readonly people = agendaPeopleText;
  readonly isEmpty = isAgendaEmpty;

  readonly agenda = signal<FamilyAgenda | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');

  ngOnInit(): void {
    const familyId = this.familyState.getSelectedFamilyId();
    if (!familyId) {
      this.loading.set(false);
      this.error.set('Selecciona una familia para ver qué te toca.');
      return;
    }
    this.http.get<{ data: FamilyAgenda }>(`${this.api.base}/families/${familyId}/agenda`).subscribe({
      next: r => { this.agenda.set(r.data); this.loading.set(false); },
      error: err => {
        this.error.set(err?.error?.message || 'No se pudo cargar la agenda.');
        this.loading.set(false);
      }
    });
  }
}
