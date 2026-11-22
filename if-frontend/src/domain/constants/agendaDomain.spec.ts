import { AgendaItem, agendaLink, agendaPeopleText, isAgendaEmpty } from './agendaDomain';

describe('agendaDomain', () => {
  const mission: AgendaItem = {
    source: 'SPRINT_MISSION', id: 10, sprintId: 9, title: 'Cena sin pantallas', due: '2026-11-25',
    reason: 'WAITING_FOR_OTHERS',
    people: [
      { memberId: 1, name: 'Ana', acceptance: 'ACCEPTED' },
      { memberId: 3, name: 'Sofía', acceptance: 'PROPOSED' },
    ],
  };
  const task: AgendaItem = {
    source: 'PLAN_TASK', id: 42, sprintId: null, title: 'Revisar la póliza', due: '2026-11-22',
    reason: 'DUE_TODAY', people: [{ memberId: 1, name: 'Vera', acceptance: null }],
  };

  it('lleva cada asunto a donde se actúa sobre él', () => {
    expect(agendaLink(mission)).toEqual(['/sprint']);
    expect(agendaLink(task)).toEqual(['/plans/mission', '42']);
  });

  it('en misiones muestra la respuesta de cada participante', () => {
    expect(agendaPeopleText(mission)).toBe('Ana (aceptó) · Sofía (sin responder)');
  });

  it('en tareas de plan el responsable se presenta como propuesto, no como compromiso', () => {
    expect(agendaPeopleText(task)).toBe('Responsable propuesto: Vera');
    expect(agendaPeopleText({ ...task, people: [] })).toBe('');
  });

  it('detecta la agenda vacía', () => {
    expect(isAgendaEmpty(null)).toBeTrue();
    expect(isAgendaEmpty({ generatedAt: '', viewerMemberId: 1, now: [], thisWeek: [], waiting: [], laterCount: 3 })).toBeTrue();
    expect(isAgendaEmpty({ generatedAt: '', viewerMemberId: 1, now: [task], thisWeek: [], waiting: [], laterCount: 0 })).toBeFalse();
  });
});
