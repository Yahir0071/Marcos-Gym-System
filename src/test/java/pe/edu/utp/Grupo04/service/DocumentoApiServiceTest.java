package pe.edu.utp.Grupo04.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentoApiServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZoneOffset.UTC);

    @Test
    @SuppressWarnings("unchecked")
    void consultaDniApisNetPeAutocompletaYUsaCache() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {
                  "nombres": "CARLOS EDUARDO",
                  "apellidoPaterno": "MENDOZA",
                  "apellidoMaterno": "ROJAS",
                  "numeroDocumento": "72563123"
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        DocumentoApiService service = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "apis.net.pe", "secreto-token-demo", "", "", 5);

        var primero = service.consultarDni("72563123", "127.0.0.1");
        var segundo = service.consultarDni("72563123", "127.0.0.1");

        assertEquals(HttpStatus.OK, primero.status());
        assertTrue(primero.body().encontrado());
        assertTrue(primero.body().manualPermitido());
        assertEquals("CARLOS EDUARDO", primero.body().nombres());
        assertEquals("MENDOZA ROJAS", primero.body().apellidos());
        assertEquals("MENDOZA", primero.body().apellidoPaterno());
        assertEquals("ROJAS", primero.body().apellidoMaterno());
        assertEquals(primero.body(), segundo.body());

        var requestCaptor = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(1)).send(requestCaptor.capture(), any());
        assertEquals("https://api.apis.net.pe/v2/reniec/dni?numero=72563123", requestCaptor.getValue().uri().toString());
        assertEquals("Bearer secreto-token-demo", requestCaptor.getValue().headers().firstValue("Authorization").orElse(""));
    }

    @Test
    @SuppressWarnings("unchecked")
    void consultaDniDecolectaSoportaCamposSnakeCase() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {
                  "first_name": "MARIA ELENA",
                  "first_last_name": "QUISPE",
                  "second_last_name": "FLORES",
                  "document_number": "45678912"
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        DocumentoApiService service = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "decolecta", "token-decolecta", "", "", 5);

        var res = service.consultarDni("45678912", "127.0.0.1");

        assertEquals(HttpStatus.OK, res.status());
        assertTrue(res.body().encontrado());
        assertEquals("MARIA ELENA", res.body().nombres());
        assertEquals("QUISPE FLORES", res.body().apellidos());

        var requestCaptor = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(1)).send(requestCaptor.capture(), any());
        assertEquals("https://api.decolecta.com/v1/reniec/dni?numero=45678912", requestCaptor.getValue().uri().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void consultaRucRetornaRazonSocial() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {
                  "razonSocial": "ENERGY GYM PERU S.A.C.",
                  "numeroDocumento": "20601234567",
                  "estado": "ACTIVO",
                  "condicion": "HABIDO"
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        DocumentoApiService service = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "apis.net.pe", "token-ruc", "", "", 5);

        var res = service.consultarRuc("20601234567", "127.0.0.1");

        assertEquals(HttpStatus.OK, res.status());
        assertTrue(res.body().encontrado());
        assertEquals("ENERGY GYM PERU S.A.C.", res.body().razonSocial());
        assertEquals("ACTIVO", res.body().estado());
        assertEquals("HABIDO", res.body().condicion());
    }

    @Test
    void formatoInvalidoRetornaBadRequestSinConsultarProveedor() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        DocumentoApiService service = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "apis.net.pe", "token-demo", "", "", 5);

        var dniBad = service.consultarDni("1234", "127.0.0.1");
        var rucBad = service.consultarRuc("2060ABC", "127.0.0.1");

        assertEquals(HttpStatus.BAD_REQUEST, dniBad.status());
        assertFalse(dniBad.body().encontrado());
        assertTrue(dniBad.body().manualPermitido());

        assertEquals(HttpStatus.BAD_REQUEST, rucBad.status());
        assertFalse(rucBad.body().encontrado());
        verifyNoInteractions(httpClient);
    }

    @Test
    void sinTokenOFalloDeRedHabilitaIngresoManualSinExponerDetalles() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        DocumentoApiService sinToken = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "apis.net.pe", "", "", "", 5);

        var resSinToken = sinToken.consultarDni("72563123", "127.0.0.1");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, resSinToken.status());
        assertFalse(resSinToken.body().servicioDisponible());
        assertTrue(resSinToken.body().manualPermitido());
        verifyNoInteractions(httpClient);

        when(httpClient.send(any(HttpRequest.class), any())).thenThrow(new IOException("Connection timed out"));
        DocumentoApiService conFallo = new DocumentoApiService(
                httpClient, FIXED_CLOCK, "apis.net.pe", "token-secreto-no-exponer", "", "", 5);

        var resFallo = conFallo.consultarDni("72563123", "127.0.0.1");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, resFallo.status());
        assertFalse(resFallo.body().servicioDisponible());
        assertTrue(resFallo.body().manualPermitido());
        assertFalse(resFallo.body().mensaje().contains("token-secreto-no-exponer"));
        assertFalse(resFallo.body().mensaje().contains("timed out"));
    }
}
