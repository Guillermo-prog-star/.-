import { MissionAcceptanceOverall, MissionParticipant, MissionStatus } from '../../../domain/constants/missionStatusDomain';

import { AttemptStatus } from '../../../domain/constants/attemptStatusDomain';
export interface CreateSprintRequest {
  objective: string;
  riskDimension: string;
  durationDays: number;
  missions: string[];
  /** ID del PlanTask que originó este sprint (auto-creación desde misión activa) */
  missionTaskId?: number;
}

export interface CreateDailyCheckinRequest {
  yesterdayText: string;
  todayText: string;
  blockagesText: string;
  resolutionText: string;
  emotionalIndicator: string;
  memberName: string;
  attemptStatus?: AttemptStatus | null;
}

export interface CloseSprintRequest {
  whatWentWell: string;
  whatWasDifficult: string;
  whatLearned: string;
  whatToAdjust: string;
  tensionLevel: number;
  mindfulCompliance: number;
  sharedTime: number;
  positiveInteractions: number;
  emotionalPersistence: number;
}

export interface SprintMissionResponse {
  id: number;
  description: string;
  status: MissionStatus;
  completedAt?: string;
  /** ADR-019: NONE si no hay participantes declarados. */
  acceptance?: MissionAcceptanceOverall;
  participants?: MissionParticipant[];
}

export interface SprintDailyResponse {
  id: number;
  memberName: string;
  checkinDate: string;
  yesterdayText: string;
  todayText: string;
  blockagesText: string;
  resolutionText: string;
  emotionalIndicator?: string;
  attemptStatus?: AttemptStatus | null;
  createdAt: string;
}

export interface SprintRetrospectiveResponse {
  id: number;
  whatWentWell: string;
  whatWasDifficult: string;
  whatLearned: string;
  whatToAdjust: string;
  tensionLevel: number;
  mindfulCompliance: number;
  sharedTime: number;
  positiveInteractions: number;
  emotionalPersistence: number;
  consistencyScore: number;
  aiFeedback: string;
  createdAt: string;
}

export interface SprintResponse {
  id: number;
  familyId: number;
  objective: string;
  riskDimension: string;
  durationDays: number;
  startDate: string;
  endDate: string;
  status: 'ACTIVE' | 'COMPLETED' | 'CANCELLED';
  missions: SprintMissionResponse[];
  dailies: SprintDailyResponse[];
  retrospective?: SprintRetrospectiveResponse;
  createdAt: string;
  /** ID del PlanTask que originó este sprint. Null si fue creado manualmente. */
  missionTaskId?: number | null;
}
