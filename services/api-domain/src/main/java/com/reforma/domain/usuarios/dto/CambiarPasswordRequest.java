package com.reforma.domain.usuarios.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** HU-004: cambio de contraseña desde el perfil. Misma política que {@link RegistroRequest}. */
public record CambiarPasswordRequest(
        @NotBlank String passwordActual,
        @NotBlank
                @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
                @Pattern(
                        regexp = "^(?=.*[A-Z])(?=.*\\d).+$",
                        message = "La contraseña debe incluir al menos una mayúscula y un número")
                String nuevaPassword) {}
