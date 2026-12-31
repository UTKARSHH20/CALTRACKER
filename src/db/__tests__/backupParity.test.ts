import { describe, expect, it } from 'vitest';
import { validateBackupPayload } from '../backupValidation';
import fixture from '../../../shared/backup-parity.json';

/**
 * The web half of the backup contract. A file exported on the phone has to restore on the web and
 * the other way round, so the phone's BackupCodec and this validator read one fixture of payloads.
 * Before this, the web's import validation had no test at all: it could have started rejecting a
 * phone backup and nothing would have caught it.
 */
describe('backup contract shared with the phone', () => {
  const cases = fixture.cases as Array<{ label: string; valid: boolean; payload: unknown }>;

  it('accepts every payload the phone can write', () => {
    for (const c of cases.filter((c) => c.valid)) {
      expect(() => validateBackupPayload(c.payload), c.label).not.toThrow();
    }
  });

  it('refuses every broken payload', () => {
    for (const c of cases.filter((c) => !c.valid)) {
      expect(() => validateBackupPayload(c.payload), c.label).toThrow('Invalid backup format');
    }
  });

  it('has both kinds of case, so neither list can quietly empty out', () => {
    expect(cases.filter((c) => c.valid).length).toBeGreaterThan(2);
    expect(cases.filter((c) => !c.valid).length).toBeGreaterThan(5);
  });
});
