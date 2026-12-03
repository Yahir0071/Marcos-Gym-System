package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pe.edu.utp.Grupo04.controller.DashboardController;
import pe.edu.utp.Grupo04.service.DashboardService;
import pe.edu.utp.Grupo04.service.ReservaService;

import java.net.URI;
import java.time.LocalDate;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DashboardControllerTest {
    private final DashboardService service = mock(DashboardService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new DashboardController(service, mock(ReservaService.class))).build();

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin/dashboard"})
    void usesDefaultPeriodWithoutFilters(String path) throws Exception {
        Map<String, Object> metrics = Map.of("ingresosPeriodo", 25.0);
        when(service.obtenerMetricasDashboard()).thenReturn(metrics);
        mvc.perform(get(path)).andExpectAll(status().isOk(), view().name("admin/dashboard"),
                model().attribute("metricas", metrics));
    }

    @Test
    void filtersOneDayWhenEndIsOmitted() throws Exception {
        mvc.perform(get("/admin/dashboard").param("desde", "2026-11-10"))
                .andExpectAll(status().isOk(), view().name("admin/dashboard"));
        verifyPeriod("2026-11-10", "2026-11-10");
    }

    @Test
    void filtersInclusiveDateRange() throws Exception {
        mvc.perform(get("/admin/dashboard").param("desde", "2026-10-30").param("hasta", "2026-11-02"))
                .andExpectAll(status().isOk(), view().name("admin/dashboard"));
        verifyPeriod("2026-10-30", "2026-11-02");
    }

    @ParameterizedTest
    @ValueSource(strings = {"desde=2026-11-02&hasta=2026-11-01", "desde=2026-02-30", "hasta=2026-11-02", "desde=+999999999-12-31", "desde=2024-01-01&hasta=2025-01-01"})
    void rejectsInvalidFiltersWithoutReportingAnUnrequestedPeriod(String query) throws Exception {
        mvc.perform(get(URI.create("/admin/dashboard?" + query)))
                .andExpectAll(status().isBadRequest(), view().name("admin/dashboard"),
                        model().attributeExists("errorPeriodo"), model().attributeDoesNotExist("metricas"));
        verifyNoInteractions(service);
    }

    private void verifyPeriod(String start, String end) throws Exception {
        verify(service).obtenerMetricasDashboard(LocalDate.parse(start), LocalDate.parse(end));
    }
}
