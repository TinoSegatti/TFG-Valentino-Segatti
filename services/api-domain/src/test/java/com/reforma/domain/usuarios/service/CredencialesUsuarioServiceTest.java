package com.reforma.domain.usuarios.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.reforma.domain.auditoria.domain.AccionAuditoria;
import com.reforma.domain.auditoria.dto.AuditoriaEvento;
import com.reforma.domain.auditoria.service.AuditoriaService;
import com.reforma.domain.auth.jwt.TokenJwtServicio;
import com.reforma.domain.auth.jwt.TokenVersionCache;
import com.reforma.domain.usuarios.dto.CambiarPasswordRequest;
import com.reforma.domain.usuarios.dto.LoginRequest;
import com.reforma.domain.usuarios.dto.RegistroRequest;
import com.reforma.domain.usuarios.email.EmailNotificacionService;
import com.reforma.domain.usuarios.entity.Usuario;
import com.reforma.domain.usuarios.repository.UsuarioRepository;
import com.reforma.domain.usuarios.token.domain.TipoToken;
import com.reforma.domain.usuarios.token.service.TokenSeguridadService;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CredencialesUsuarioServiceTest {

    @Mock private UsuarioRepository usuarioRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private TokenJwtServicio tokenJwtServicio;
    @Mock private AuditoriaService auditoriaService;
    @Mock private TokenSeguridadService tokenSeguridadService;
    @Mock private EmailNotificacionService emailNotificacionService;
    @Mock private TokenVersionCache tokenVersionCache;

    @InjectMocks private CredencialesUsuarioService servicio;

    @Captor private ArgumentCaptor<AuditoriaEvento> eventoCaptor;

    // ---------- registro ----------

    @Test
    @DisplayName("registro: persiste con saveAndFlush, audita REGISTRO y emite token + email de verificación")
    void registro_auditaAlta() {
        var request = new RegistroRequest("Nuevo@Reforma.com ", "Clave123", "Ana", "Pérez", null);
        when(usuarioRepository.existsByEmailIgnoreCase("Nuevo@Reforma.com ")).thenReturn(false);
        when(passwordEncoder.encode("Clave123")).thenReturn("hash");
        when(tokenSeguridadService.emitir(
                        any(Usuario.class), eq(TipoToken.VERIFICACION_EMAIL), any()))
                .thenReturn("token-plano");

        var resultado = servicio.registrarUsuario(request);

        assertThat(resultado.get("requiereVerificacion")).isEqualTo(true);
        assertThat(resultado.get("emailEnviado")).isEqualTo(true);
        verify(usuarioRepository).saveAndFlush(any(Usuario.class));
        verify(auditoriaService).registrar(eventoCaptor.capture());
        AuditoriaEvento evento = eventoCaptor.getValue();
        assertThat(evento.accion()).isEqualTo(AccionAuditoria.REGISTRO);
        assertThat(evento.tablaOrigen()).isEqualTo("t_usuarios");
        assertThat(evento.idUsuario()).isNotBlank();
        assertThat(evento.datosNuevos()).isNotNull();
        verify(emailNotificacionService).enviarVerificacionEmail(any(Usuario.class), eq("token-plano"));
    }

    @Test
    @DisplayName("registro: email ya existente → 409 sin persistir ni auditar")
    void registro_emailDuplicado() {
        var request = new RegistroRequest("dup@reforma.com", "Clave123", "Ana", "Pérez", null);
        when(usuarioRepository.existsByEmailIgnoreCase("dup@reforma.com")).thenReturn(true);

        assertThatThrownBy(() -> servicio.registrarUsuario(request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));

        verify(usuarioRepository, never()).saveAndFlush(any());
        verify(auditoriaService, never()).registrar(any());
    }

    // ---------- login ----------

    @Test
    @DisplayName("login: credenciales válidas y verificado → token + auditoría LOGIN")
    void login_exitoAuditaLogin() {
        var usuario = usuarioActivoVerificado();
        when(usuarioRepository.findByEmailIgnoreCase("u@reforma.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("Clave123", "hash")).thenReturn(true);
        when(tokenJwtServicio.generarToken(usuario)).thenReturn("jwt-token");

        var response = servicio.iniciarSesion(new LoginRequest("u@reforma.com", "Clave123"));

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(usuario.getUltimoAcceso()).isNotNull();
        verify(auditoriaService).registrar(eventoCaptor.capture());
        assertThat(eventoCaptor.getValue().accion()).isEqualTo(AccionAuditoria.LOGIN);
    }

    @Test
    @DisplayName("login: contraseña inválida → 401 sin auditar (no se almacenan logins fallidos)")
    void login_passwordInvalida() {
        var usuario = usuarioActivoVerificado();
        when(usuarioRepository.findByEmailIgnoreCase("u@reforma.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("mala", "hash")).thenReturn(false);

        assertThatThrownBy(() -> servicio.iniciarSesion(new LoginRequest("u@reforma.com", "mala")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(auditoriaService, never()).registrarIndependiente(any());
        verify(auditoriaService, never()).registrar(any());
        verify(tokenJwtServicio, never()).generarToken(any());
    }

    @Test
    @DisplayName("login: email no verificado → 403 sin auditar")
    void login_noVerificado() {
        var usuario = usuarioActivoVerificado();
        usuario.setEmailVerificado(false);
        when(usuarioRepository.findByEmailIgnoreCase("u@reforma.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("Clave123", "hash")).thenReturn(true);

        assertThatThrownBy(() -> servicio.iniciarSesion(new LoginRequest("u@reforma.com", "Clave123")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(auditoriaService, never()).registrarIndependiente(any());
        verify(auditoriaService, never()).registrar(any());
    }

    @Test
    @DisplayName("login: empleado desactivado → 403 sin auditar")
    void login_empleadoDesactivado() {
        var usuario = usuarioActivoVerificado();
        usuario.setEsUsuarioEmpleado(true);
        usuario.setActivoComoEmpleado(false);
        when(usuarioRepository.findByEmailIgnoreCase("u@reforma.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("Clave123", "hash")).thenReturn(true);

        assertThatThrownBy(() -> servicio.iniciarSesion(new LoginRequest("u@reforma.com", "Clave123")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(auditoriaService, never()).registrarIndependiente(any());
        verify(auditoriaService, never()).registrar(any());
        verify(tokenJwtServicio, never()).generarToken(any());
    }

    @Test
    @DisplayName("login: email inexistente → 401 sin auditoría (no hay usuario referenciable)")
    void login_emailInexistente() {
        when(usuarioRepository.findByEmailIgnoreCase("nadie@reforma.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.iniciarSesion(new LoginRequest("nadie@reforma.com", "x")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(auditoriaService, never()).registrar(any());
        verify(auditoriaService, never()).registrarIndependiente(any());
    }

    // ---------- cambiarPassword (HU-004) ----------

    @Test
    @DisplayName("cambiarPassword: actual correcta → nuevo hash, revoca sesiones, audita y devuelve JWT nuevo")
    void cambiarPassword_ok() {
        var usuario = usuarioActivoVerificado();
        when(usuarioRepository.findById("u_1")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("Actual123", "hash")).thenReturn(true);
        when(passwordEncoder.encode("Nueva1234")).thenReturn("hash-nuevo");
        when(tokenJwtServicio.generarToken(usuario)).thenReturn("jwt-nuevo");

        var respuesta = servicio.cambiarPassword(
                "u_1", new CambiarPasswordRequest("Actual123", "Nueva1234"));

        assertThat(usuario.getPasswordHash()).isEqualTo("hash-nuevo");
        assertThat(usuario.getTokenVersion()).isEqualTo(1);
        assertThat(respuesta.token()).isEqualTo("jwt-nuevo");
        verify(tokenVersionCache).invalidar("u_1");
        verify(auditoriaService).registrar(eventoCaptor.capture());
        assertThat(eventoCaptor.getValue().accion()).isEqualTo(AccionAuditoria.CAMBIO_PASSWORD);
        assertThat(eventoCaptor.getValue().datosNuevos()).isNull();
    }

    @Test
    @DisplayName("cambiarPassword: actual incorrecta → 400 y no toca nada")
    void cambiarPassword_actualIncorrecta() {
        var usuario = usuarioActivoVerificado();
        when(usuarioRepository.findById("u_1")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("Mala1234", "hash")).thenReturn(false);

        assertThatThrownBy(() -> servicio.cambiarPassword(
                        "u_1", new CambiarPasswordRequest("Mala1234", "Nueva1234")))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(usuario.getPasswordHash()).isEqualTo("hash");
        verify(tokenVersionCache, never()).invalidar(anyString());
        verify(auditoriaService, never()).registrar(any());
    }

    @Test
    @DisplayName("cambiarPassword: nueva igual a la actual → 400")
    void cambiarPassword_igualALaActual() {
        when(usuarioRepository.findById("u_1")).thenReturn(Optional.of(usuarioActivoVerificado()));
        when(passwordEncoder.matches("Actual123", "hash")).thenReturn(true);

        assertThatThrownBy(() -> servicio.cambiarPassword(
                        "u_1", new CambiarPasswordRequest("Actual123", "Actual123")))
                .isInstanceOf(ResponseStatusException.class);
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    @DisplayName("cambiarPassword: cuenta solo con Google (sin hash) → 400")
    void cambiarPassword_cuentaGoogle() {
        var usuario = usuarioActivoVerificado();
        usuario.setPasswordHash(null);
        when(usuarioRepository.findById("u_1")).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> servicio.cambiarPassword(
                        "u_1", new CambiarPasswordRequest("Actual123", "Nueva1234")))
                .isInstanceOf(ResponseStatusException.class);
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    private static Usuario usuarioActivoVerificado() {
        return Usuario.builder()
                .id("u_1")
                .email("u@reforma.com")
                .passwordHash("hash")
                .nombreUsuario("Ana")
                .apellidoUsuario("Pérez")
                .tipoUsuario(com.reforma.domain.common.domain.TipoUsuario.CLIENTE)
                .planSuscripcion(com.reforma.domain.common.domain.PlanSuscripcion.DEMO)
                .maxGranjas(1)
                .activo(true)
                .emailVerificado(true)
                .build();
    }
}
