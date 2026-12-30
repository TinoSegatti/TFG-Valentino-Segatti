import { validarCambioPassword } from './cambiar-password.component';

describe('HU-004 — validarCambioPassword', () => {
  it('acepta un cambio válido', () => {
    expect(validarCambioPassword('Actual123', 'Nueva1234', 'Nueva1234')).toBeNull();
  });

  it('rechaza contraseñas que no cumplen la política', () => {
    for (const debil of ['Ab1', 'nueva1234', 'NuevaClave']) {
      expect(validarCambioPassword('Actual123', debil, debil)).toContain('mínimo 8 caracteres');
    }
  });

  it('no envía si la confirmación no coincide', () => {
    expect(validarCambioPassword('Actual123', 'Nueva1234', 'Nueva12345')).toBe('Las contraseñas no coinciden.');
  });

  it('exige la contraseña actual y que la nueva sea distinta', () => {
    expect(validarCambioPassword('', 'Nueva1234', 'Nueva1234')).not.toBeNull();
    expect(validarCambioPassword('Nueva1234', 'Nueva1234', 'Nueva1234')).not.toBeNull();
  });
});
