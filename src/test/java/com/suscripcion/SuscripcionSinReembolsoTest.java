package com.suscripcion;

import com.cocinarubi.domain.service.SuscripcionSemanalService;
import com.cocinarubi.presentation.controller.Web.SuscripcionWebController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HU04 — No reembolso. Verifica por reflexión que:
 *   1. {@link SuscripcionWebController} no expone métodos de cancelación
 *      ni reembolso.
 *   2. {@link SuscripcionSemanalService} no expone métodos públicos cuya
 *      semántica sea cancelar o reembolsar.
 *
 * <p>Protege contra regresiones: si un futuro cambio agrega
 * {@code POST /web/suscripciones/{id}/cancelar} o un
 * {@code cancelarSubscripcion(...)} en el service, este test se encenderá
 * en rojo y el autor del cambio deberá revisitar HU04.</p>
 */
public class SuscripcionSinReembolsoTest {

    private static final String[] PALABRAS_PROHIBIDAS = {"cancelar", "reembolso", "reembolsar"};

    @Test
    @DisplayName("HU04 CA1: SuscripcionWebController NO expone endpoints de cancelar/reembolsar")
    public void controller_webNoTieneEndpointsDeCancelacion() {
        for (Method m : SuscripcionWebController.class.getDeclaredMethods()) {
            // El contrato es: NO hay métodos cuyo nombre o @*Mapping contenga
            // "cancelar" / "reembolso" / "reembolsar".
            String nombre = m.getName().toLowerCase(Locale.ROOT);
            for (String prohibida : PALABRAS_PROHIBIDAS) {
                assertFalse(nombre.contains(prohibida),
                        "HU04 violada: método público " + m.getName() + " sugiere cancelación/reembolso");
            }

            String path = extraerPathDeMapping(m).toLowerCase(Locale.ROOT);
            for (String prohibida : PALABRAS_PROHIBIDAS) {
                assertFalse(path.contains(prohibida),
                        "HU04 violada: mapping " + path + " expone cancelación/reembolso en el canal web");
            }
        }
        System.out.println("[OK] HU04 — SuscripcionWebController no expone endpoints de cancelación/reembolso");
    }

    @Test
    @DisplayName("HU04 CA3: SuscripcionSemanalService NO expone métodos públicos de cancelar/reembolsar")
    public void service_noTieneMetodosDeCancelacion() {
        for (Method m : SuscripcionSemanalService.class.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isPublic(m.getModifiers())) continue;
            String nombre = m.getName().toLowerCase(Locale.ROOT);
            for (String prohibida : PALABRAS_PROHIBIDAS) {
                assertFalse(nombre.contains(prohibida),
                        "HU04 violada: método público " + m.getName()
                                + " en SuscripcionSemanalService sugiere cancelación/reembolso");
            }
        }
        System.out.println("[OK] HU04 — SuscripcionSemanalService no expone métodos de cancelación/reembolso");
    }

    private String extraerPathDeMapping(Method m) {
        return Arrays.stream(m.getAnnotations())
                .map(ann -> {
                    if (ann instanceof PostMapping x)   return String.join(",", x.value());
                    if (ann instanceof GetMapping x)    return String.join(",", x.value());
                    if (ann instanceof PutMapping x)    return String.join(",", x.value());
                    if (ann instanceof DeleteMapping x) return String.join(",", x.value());
                    if (ann instanceof PatchMapping x)  return String.join(",", x.value());
                    if (ann instanceof RequestMapping x) return String.join(",", x.value());
                    return "";
                })
                .reduce("", (a, b) -> a + " " + b)
                .trim();
    }
}
