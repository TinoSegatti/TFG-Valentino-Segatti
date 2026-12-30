package com.reforma.domain.usuarios.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** HU-004, criterio 2: la nueva contraseña respeta la misma política que el registro. */
class CambiarPasswordRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("nueva contraseña válida: sin violaciones")
    void valida() {
        assertThat(validator.validate(new CambiarPasswordRequest("Actual123", "Nueva1234"))).isEmpty();
    }

    @Test
    @DisplayName("nueva contraseña débil (corta, sin mayúscula o sin número): rechazada")
    void debil() {
        for (var debil : new String[] {"Ab1", "nueva1234", "NuevaClave"}) {
            assertThat(validator.validate(new CambiarPasswordRequest("Actual123", debil)))
                    .as(debil)
                    .isNotEmpty();
        }
    }
}
