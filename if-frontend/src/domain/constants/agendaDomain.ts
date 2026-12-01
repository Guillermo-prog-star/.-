import { MissionAcceptance } from './missionStatusDomain';

/**
 * Vista "Ahora / Esta semana / En espera" (docs/metodo-cotidiano-familiar.md, paso 4).
 * Espejo de AgendaDtos en backend (GET /api/families/{id}/agenda).
 */
export type AgendaSource = 'SPRINT_MISSION' | 'PLAN_TASK';

export type AgendaReason =
  | 'OVERDUE' | 'DUE_TODAY' | 'YOUR_RESPONSE' | 'PROXY_RESPONSE'
  | 'DUE_THIS_WEEK'
  | 'WAITING_FOR_OTHERS' | 'DECLINED' | 'NO_OWNER';

export interface AgendaPerson { memberId: number; name: string; acceptance: MissionAcceptance | null; }

export interface AgendaItem {
  source: AgendaSource;
  id: number;
  sprintId: number | null;
  title: string;
  due: string | null;
  reason: AgendaReason;
  people: AgendaPerson[];
}

export interface FamilyAgenda {
  generatedAt: string;
  viewerMemberId: number | null;
  now: AgendaItem[];
  thisWeek: AgendaItem[];
  waiting: AgendaItem[];
  laterCount: number;
}

/** Texto visible de cada razón. Describe la situación, no reprocha. */
export const AGENDA_REASON_TEXT: Record<AgendaReason, string> = {
  OVERDUE: 'Ya pasó la fecha',
  DUE_TODAY: 'Es para hoy',
  YOUR_RESPONSE: 'Te propusieron: ¿participas?',
  PROXY_RESPONSE: 'Falta lo que dijo alguien sin cuenta',
  DUE_THIS_WEEK: 'En los próximos días',
  WAITING_FOR_OTHERS: 'Falta que otros respondan',
  DECLINED: 'Alguien no aceptó: ajustarla o retirar a esa persona',
  NO_OWNER: 'Nadie la ha asumido todavía',
};

export const AGENDA_SOURCE_TEXT: Record<AgendaSource, string> = {
  SPRINT_MISSION: 'Misión del sprint',
  PLAN_TASK: 'Tarea del plan',
};

/** A dónde lleva cada asunto para actuar sobre él. */
export function agendaLink(item: AgendaItem): string[] {
  return item.source === 'SPRINT_MISSION' ? ['/sprint'] : ['/plans/mission', String(item.id)];
}

/** Personas en una línea. En tareas de plan el responsable es propuesto (ADR-019), no aceptado. */
export function agendaPeopleText(item: AgendaItem): string {
  if (!item.people.length) return '';
  if (item.source === 'PLAN_TASK') return `Responsable propuesto: ${item.people[0].name}`;
  const label: Record<MissionAcceptance, string> = { PROPOSED: 'sin responder', ACCEPTED: 'aceptó', DECLINED: 'no aceptó' };
  return item.people.map(p => `${p.name} (${p.acceptance ? label[p.acceptance] : 'sin responder'})`).join(' · ');
}

export function isAgendaEmpty(a: FamilyAgenda | null | undefined): boolean {
  return !a || (!a.now.length && !a.thisWeek.length && !a.waiting.length);
}
