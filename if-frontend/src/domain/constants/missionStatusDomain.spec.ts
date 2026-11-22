import { countMissions, isMissionActive, missionProgressPercent } from './missionStatusDomain';

describe('missionStatusDomain', () => {
  const missions = [
    { status: 'COMPLETED' }, { status: 'PENDING' },
    { status: 'CHANGED_BY_AGREEMENT' }, { status: 'POSTPONED' },
  ];

  it('cuenta cada estado por separado', () => {
    expect(countMissions(missions)).toEqual(
      { completed: 1, pending: 1, changed: 1, postponed: 1, proposed: 0, committed: 2 });
  });

  it('el porcentaje excluye cambiadas por acuerdo y pospuestas', () => {
    expect(missionProgressPercent(missions)).toBe(50);
  });

  it('sin misiones comprometidas devuelve 0', () => {
    expect(missionProgressPercent([{ status: 'POSTPONED' }])).toBe(0);
    expect(missionProgressPercent(null)).toBe(0);
  });

  describe('aceptación por participante (ADR-019)', () => {
    it('sin participantes o con todos aceptados la misión está activa', () => {
      expect(isMissionActive({ status: 'PENDING' })).toBeTrue();
      expect(isMissionActive({ status: 'PENDING', acceptance: 'NONE' })).toBeTrue();
      expect(isMissionActive({ status: 'PENDING', acceptance: 'ACCEPTED' })).toBeTrue();
      expect(isMissionActive({ status: 'PENDING', acceptance: 'PROPOSED' })).toBeFalse();
      expect(isMissionActive({ status: 'PENDING', acceptance: 'DECLINED' })).toBeFalse();
    });

    it('una propuesta sin aceptar o rechazada no entra al porcentaje ni cuenta como pendiente', () => {
      const ms = [
        { status: 'COMPLETED', acceptance: 'NONE' as const },
        { status: 'PENDING', acceptance: 'PROPOSED' as const },
        { status: 'PENDING', acceptance: 'DECLINED' as const },
      ];
      expect(countMissions(ms)).toEqual(
        { completed: 1, pending: 0, changed: 0, postponed: 0, proposed: 2, committed: 1 });
      expect(missionProgressPercent(ms)).toBe(100);
    });

    it('una misión rechazada y luego cambiada por acuerdo cuenta como cambiada', () => {
      expect(countMissions([{ status: 'CHANGED_BY_AGREEMENT', acceptance: 'DECLINED' }]).changed).toBe(1);
    });
  });
});
