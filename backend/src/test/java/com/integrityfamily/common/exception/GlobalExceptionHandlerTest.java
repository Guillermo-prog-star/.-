package com.integrityfamily.common.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("GlobalExceptionHandler — Unit Tests")
class GlobalExceptionHandlerTest {

    @RestController
    static class ProbeController {
        @PostMapping("/probe/json")
        Map<String, Object> json(@RequestBody Map<String, Object> body) { return body; }

        @GetMapping("/probe/item/{id}")
        String item(@PathVariable Long id) { return "ok"; }

        @GetMapping("/probe/boom")
        String boom() { throw new RuntimeException("SQL: SELECT * FROM users WHERE secret_col = 1"); }

        @GetMapping("/probe/teapot")
        String teapot() { throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Familia no encontrada"); }

        @GetMapping("/probe/upstream")
        String upstream() { throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "detalle interno del proveedor IA"); }
    }

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Nested
    @DisplayName("Errores del cliente")
    class ClientErrors {

        @Test
        @DisplayName("JSON mal formado → 400 MALFORMED_REQUEST sin el texto del parser")
        void malformedJson() throws Exception {
            mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                    .andExpect(content().string(not(containsString("JSON parse error"))))
                    .andExpect(content().string(not(containsString("Unexpected character"))));
        }

        @Test
        @DisplayName("Path variable con tipo inválido → 400 INVALID_PARAMETER")
        void typeMismatch() throws Exception {
            mvc.perform(get("/probe/item/abc"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        }

        @Test
        @DisplayName("Método no soportado → 405")
        void methodNotAllowed() throws Exception {
            mvc.perform(put("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        }

        @Test
        @DisplayName("Content-Type no soportado → 415")
        void unsupportedMediaType() throws Exception {
            mvc.perform(post("/probe/json").contentType(MediaType.TEXT_PLAIN).content("hola"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        }

        @Test
        @DisplayName("Recurso estático inexistente → 404 (antes 500)")
        void noResource() {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/swagger-ui/index.html");
            ResponseEntity<ErrorResponse> response = new GlobalExceptionHandler()
                    .handleNoResource(new NoResourceFoundException(HttpMethod.GET, "swagger-ui/index.html"), request);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getCode()).isEqualTo("NOT_FOUND");
        }
    }

    @Nested
    @DisplayName("ResponseStatusException")
    class ResponseStatus {

        @Test
        @DisplayName("4xx respeta el status y el motivo")
        void clientStatusKeepsReason() throws Exception {
            mvc.perform(get("/probe/teapot"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Familia no encontrada"));
        }

        @Test
        @DisplayName("5xx respeta el status pero no expone el motivo interno")
        void serverStatusHidesReason() throws Exception {
            mvc.perform(get("/probe/upstream"))
                    .andExpect(status().isBadGateway())
                    .andExpect(content().string(not(containsString("proveedor IA"))));
        }
    }

    @Nested
    @DisplayName("Excepción no controlada")
    class Generic {

        @Test
        @DisplayName("500 genérico sin ex.getMessage() en la respuesta")
        void hidesInternalMessage() throws Exception {
            mvc.perform(get("/probe/boom"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                    .andExpect(jsonPath("$.message").value("Error interno en el sistema."))
                    .andExpect(content().string(not(containsString("SELECT"))));
        }
    }
}
