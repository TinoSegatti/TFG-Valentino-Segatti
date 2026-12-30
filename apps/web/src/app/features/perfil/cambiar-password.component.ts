import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { ReformaApiService } from '../../data/api/reforma-api.service';
import { AuthStateService } from '../../core/auth/auth-state.service';
import { mensajeErrorHttp } from '../../core/http/api-error.util';

/** Misma política que el backend (CambiarPasswordRequest / RegistroRequest). */
const POLITICA = /^(?=.*[A-Z])(?=.*\d).{8,}$/;

/** HU-004: devuelve el error a mostrar o null si el formulario se puede enviar. */
export function validarCambioPassword(actual: string, nueva: string, confirmar: string): string | null {
  if (!actual) return 'Ingresá tu contraseña actual.';
  if (!POLITICA.test(nueva)) {
    return 'La nueva contraseña debe tener mínimo 8 caracteres, con al menos una mayúscula y un número.';
  }
  if (nueva !== confirmar) return 'Las contraseñas no coinciden.';
  if (nueva === actual) return 'La nueva contraseña debe ser distinta de la actual.';
  return null;
}

@Component({
  selector: 'app-cambiar-password',
  standalone: true,
  imports: [FormsModule],
  template: `
    <section class="glass-card seguridad">
      <h3 class="reforma-section-title"><i class="pi pi-lock"></i> Seguridad</h3>
      <form (ngSubmit)="guardar()">
        <label class="reforma-field">
          <span>Contraseña actual</span>
          <input class="reforma-input" type="password" name="actual" autocomplete="current-password"
                 [(ngModel)]="actual" required />
        </label>
        <label class="reforma-field">
          <span>Nueva contraseña</span>
          <input class="reforma-input" type="password" name="nueva" autocomplete="new-password"
                 aria-describedby="ayuda-password" [(ngModel)]="nueva" required />
        </label>
        <label class="reforma-field">
          <span>Repetir nueva contraseña</span>
          <input class="reforma-input" type="password" name="confirmar" autocomplete="new-password"
                 [(ngModel)]="confirmar" required />
        </label>
        <small id="ayuda-password" class="text-dim">
          Mínimo 8 caracteres, con al menos una mayúscula y un número.
        </small>
        <div class="acciones">
          <button type="submit" class="reforma-btn reforma-btn-sm" [disabled]="guardando()">
            <i class="pi pi-save"></i> Cambiar contraseña
          </button>
        </div>
      </form>
      @if (ok()) {
        <p class="reforma-alert reforma-alert-ok" role="status">
          <i class="pi pi-check"></i> Contraseña actualizada. Se cerraron las demás sesiones.
        </p>
      }
      @if (error()) {
        <p class="reforma-alert reforma-alert-error" role="alert">
          <i class="pi pi-exclamation-circle"></i> {{ error() }}
        </p>
      }
    </section>
  `,
  styles: [
    `
      .seguridad {
        padding: 1.25rem 1.5rem;
        margin-top: 1.25rem;
      }
      form {
        display: grid;
        gap: 0.9rem;
        max-width: 26rem;
      }
      .acciones {
        display: flex;
        gap: 0.6rem;
      }
    `,
  ],
})
export class CambiarPasswordComponent {
  private readonly api = inject(ReformaApiService);
  private readonly auth = inject(AuthStateService);

  actual = '';
  nueva = '';
  confirmar = '';
  readonly guardando = signal(false);
  readonly ok = signal(false);
  readonly error = signal<string | null>(null);

  guardar(): void {
    this.ok.set(false);
    const invalido = validarCambioPassword(this.actual, this.nueva, this.confirmar);
    if (invalido) {
      this.error.set(invalido);
      return;
    }
    this.guardando.set(true);
    this.error.set(null);
    this.api.cambiarPassword(this.actual, this.nueva).subscribe({
      next: (res) => {
        // El backend revocó todas las sesiones: el token viejo ya no sirve, se guarda el nuevo.
        this.auth.setSession(res.token);
        this.actual = this.nueva = this.confirmar = '';
        this.guardando.set(false);
        this.ok.set(true);
      },
      error: (err: HttpErrorResponse) => {
        this.guardando.set(false);
        this.error.set(mensajeErrorHttp(err, 'No se pudo cambiar la contraseña.'));
      },
    });
  }
}
