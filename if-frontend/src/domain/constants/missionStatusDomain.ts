/**
 * Estado de una misión de sprint (espejo de SprintMissionStatus en backend).
 *
 * "Cambiada por acuerdo" y "pospuesta" NO son incumplimiento: la familia
 * decidió ajustar el plan. Se muestran aparte y no entran al porcentaje.
 */
export type MissionStatus = 'PENDING' | 'COMPLETED' | 'CHANGED_BY_AGREEMENT' | 'POSTPONED';

export const MISSION_STATUS_TEXT: Record<MissionStatus, string> = {
  PENDING: 'Pendiente',
  COMPLETED: 'Completada',
  CHANGED_BY_AGREEMENT: 'Cambiada por acuerdo',
  POSTPONED: 'Pospuesta',
};

/**
 * Aceptación por participante (ADR-019, backend: MissionAcceptance, V116). Es un eje
 * separado del estado: cada persona acepta o no SU participación. Rechazar no es
 * incumplimiento ni se reprocha.
 */
export type MissionAcceptance = 'PROPOSED' | 'ACCEPTED' | 'DECLINED';

/** Estado agregado de una misión. NONE = sin participantes declarados (como antes de V116). */
export type MissionAcceptanceOverall = 'NONE' | 'PROPOSED' | 'ACCEPTED' | 'DECLINED';

export interface MissionParticipant {
  memberId: number;
  memberName: string;
  acceptance: MissionAcceptance;
  /** OBSERVED si respondió la propia persona; TOLD_BY_OTHER si otro registró lo que dijo. */
  recordedSource: 'OBSERVED' | 'TOLD_BY_OTHER' | null;
  recordedByMemberId: number | null;
  respondedAt: string | null;
  /** false: la persona no puede iniciar sesión (p. ej. un niño); otro miembro registra lo que dijo. */
  hasAccount: boolean;
}

export const ACCEPTANCE_TEXT: Record<MissionAcceptance, string> = {
  PROPOSED: 'Sin responder',
  ACCEPTED: 'Aceptó',
  DECLINED: 'No aceptó',
};

export const ACCEPTANCE_OVERALL_TEXT: Record<MissionAcceptanceOverall, string> = {
  NONE: '',
  PROPOSED: 'Propuesta: falta que todos acepten',
  ACCEPTED: 'Aceptada por todos',
  DECLINED: 'Alguien no aceptó: ajustarla o retirar a esa persona',
};

type MissionLike = { status: string; acceptance?: MissionAcceptanceOverall | null };

/** Activa = sin participantes o con todos aceptados. Solo una misión activa puede cumplirse. */
export function isMissionActive(m: MissionLike): boolean {
  return !m.acceptance || m.acceptance === 'NONE' || m.acceptance === 'ACCEPTED';
}

export interface MissionCounts {
  completed: number;
  pending: number;
  changed: number;
  postponed: number;
  /** Con participantes que aún no aceptaron todos (o alguien no aceptó): todavía no es un compromiso. */
  proposed: number;
  /** Completadas + pendientes activas: lo que sigue comprometido. */
  committed: number;
}

export function countMissions(missions: MissionLike[] | null | undefined): MissionCounts {
  const c: MissionCounts = { completed: 0, pending: 0, changed: 0, postponed: 0, proposed: 0, committed: 0 };
  for (const m of missions ?? []) {
    if (m.status === 'CHANGED_BY_AGREEMENT') c.changed++;
    else if (m.status === 'POSTPONED') c.postponed++;
    else if (!isMissionActive(m)) c.proposed++;
    else if (m.status === 'COMPLETED') c.completed++;
    else c.pending++;
  }
  c.committed = c.completed + c.pending;
  return c;
}

/** Porcentaje de cumplimiento sobre lo comprometido (excluye cambiadas, pospuestas y propuestas sin aceptar). */
export function missionProgressPercent(missions: MissionLike[] | null | undefined): number {
  const c = countMissions(missions);
  return c.committed === 0 ? 0 : Math.round((c.completed / c.committed) * 100);
}
