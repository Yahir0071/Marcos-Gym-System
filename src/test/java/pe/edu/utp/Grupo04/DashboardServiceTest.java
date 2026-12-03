package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.utp.Grupo04.model.Membresia;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.model.RegistroAfluencia;
import pe.edu.utp.Grupo04.model.enums.EstadoEquipo;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import pe.edu.utp.Grupo04.model.enums.FranjaHoraria;
import pe.edu.utp.Grupo04.repository.MembresiaRepository;
import pe.edu.utp.Grupo04.repository.OrdenRepository;
import pe.edu.utp.Grupo04.repository.PagoRepository;
import pe.edu.utp.Grupo04.repository.RegistroAfluenciaRepository;
import pe.edu.utp.Grupo04.service.EquipoService;
import pe.edu.utp.Grupo04.service.MembresiaService;
import pe.edu.utp.Grupo04.service.ReservaService;
import pe.edu.utp.Grupo04.service.SocioService;
import pe.edu.utp.Grupo04.service.TarifaInscripcion;
import pe.edu.utp.Grupo04.service.impl.DashboardServiceImpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DashboardServiceTest {

    @Mock
    private SocioService socioService;
    @Mock
    private MembresiaService membresiaService;
    @Mock
    private ReservaService reservaService;
    @Mock
    private EquipoService equipoService;
    @Mock
    private PagoRepository pagoRepository;
    @Mock
    private OrdenRepository ordenRepository;
    @Mock
    private RegistroAfluenciaRepository afluenciaRepository;
    @Mock
    private MembresiaRepository membresiaRepository;

    private DashboardServiceImpl dashboardService;

    @BeforeEach
    void setUp() {
        dashboardService = new DashboardServiceImpl(
                socioService,
                membresiaService,
                reservaService,
                equipoService,
                pagoRepository,
                ordenRepository,
                afluenciaRepository,
                membresiaRepository
        );
    }

    @Test
    @DisplayName("M07 - Sin pagos en el mes debe mostrar 0.00 (nunca 16450.00 prefijado)")
    void testObtenerMetricasDashboard_SinPagosRetornaCero() {
        when(socioService.contarTotalSocios()).thenReturn(0L);
        when(membresiaRepository.findByEstado(EstadoMembresia.ACTIVA)).thenReturn(Collections.emptyList());
        when(membresiaService.listarProximasAVencer(7)).thenReturn(Collections.emptyList());
        when(reservaService.contarPendientes()).thenReturn(0L);
        when(equipoService.contarPorEstado(any(EstadoEquipo.class))).thenReturn(0L);
        when(pagoRepository.sumarMontoEnPeriodo(any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(0.0);
        when(pagoRepository.countByFechaPagoGreaterThanEqualAndFechaPagoLessThan(any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(0L);
        when(ordenRepository.sumarTotalPagadoEnPeriodo(any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(0.0);
        when(ordenRepository.contarPagadasEnPeriodo(any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(0L);
        when(afluenciaRepository.findByFechaBetweenOrderByFechaAsc(any(LocalDate.class), any(LocalDate.class))).thenReturn(Collections.emptyList());

        Map<String, Object> metricas = dashboardService.obtenerMetricasDashboard();

        assertEquals(new BigDecimal("0.00"), metricas.get("ingresosPeriodo"), "Sin pagos el ingreso mensual debe ser 0.0");
        assertEquals(0L, metricas.get("cantidadPagosPeriodo"));
        assertEquals(0.0, metricas.get("tasaSociosActivos"));
        assertEquals(0, metricas.get("registrosAfluencia"));
        assertTrue(((List<?>) metricas.get("distribucionPlanes")).isEmpty());
        verify(pagoRepository, never()).findAll();
        verify(ordenRepository, never()).findAll();
        verify(afluenciaRepository, never()).findAll();
    }

    @Test
    @DisplayName("M07 / M13 - Consolida pagos presenciales y órdenes online PAGADO del mes actual")
    void testObtenerMetricasDashboard_FiltraMesActualYDatosReales() {
        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        LocalDateTime inicioEsperado = hoy.withDayOfMonth(1).atStartOfDay();
        LocalDateTime finEsperado = hoy.withDayOfMonth(1).plusMonths(1).atStartOfDay();

        Plan planPlus = new Plan();
        planPlus.setId(1L);
        planPlus.setNombre("Plan Plus");
        planPlus.setPrecio(119.0);

        Membresia m1 = new Membresia();
        m1.setPlan(planPlus);
        m1.setEstado(EstadoMembresia.ACTIVA);

        RegistroAfluencia regHoy = new RegistroAfluencia();
        regHoy.setFecha(hoy);
        regHoy.setFranjaHoraria(FranjaHoraria.TARDE_NOCHE);
        regHoy.setConcurrenciaAprox(42);

        when(socioService.contarTotalSocios()).thenReturn(2L);
        when(membresiaRepository.findByEstado(EstadoMembresia.ACTIVA)).thenReturn(List.of(m1));
        when(membresiaService.listarProximasAVencer(7)).thenReturn(List.of(m1));
        when(reservaService.contarPendientes()).thenReturn(3L);
        when(equipoService.contarPorEstado(EstadoEquipo.OPERATIVO)).thenReturn(8L);
        when(equipoService.contarPorEstado(EstadoEquipo.EN_MANTENIMIENTO)).thenReturn(1L);
        when(equipoService.contarPorEstado(EstadoEquipo.FUERA_DE_SERVICIO)).thenReturn(1L);
        when(pagoRepository.sumarMontoEnPeriodo(eq(inicioEsperado), eq(finEsperado))).thenReturn(357.0);
        when(pagoRepository.countByFechaPagoGreaterThanEqualAndFechaPagoLessThan(eq(inicioEsperado), eq(finEsperado))).thenReturn(3L);
        when(ordenRepository.sumarTotalPagadoEnPeriodo(eq(inicioEsperado), eq(finEsperado))).thenReturn(149.0);
        when(ordenRepository.contarPagadasEnPeriodo(eq(inicioEsperado), eq(finEsperado))).thenReturn(1L);
        when(afluenciaRepository.findByFechaBetweenOrderByFechaAsc(any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of(regHoy));

        Map<String, Object> metricas = dashboardService.obtenerMetricasDashboard();

        assertEquals(new BigDecimal("506.00"), metricas.get("ingresosPeriodo"));
        assertEquals(4L, metricas.get("cantidadPagosPeriodo"));
        assertEquals(10L, metricas.get("totalEquipos"));
        assertEquals(50.0, metricas.get("tasaSociosActivos"));
        assertEquals(1, metricas.get("registrosAfluencia"));
        assertEquals(42, metricas.get("picoAfluencia"));
        assertEquals(1, ((List<?>) metricas.get("distribucionPlanes")).size());

        verify(pagoRepository, times(1)).sumarMontoEnPeriodo(eq(inicioEsperado), eq(finEsperado));
        verify(ordenRepository, times(1)).sumarTotalPagadoEnPeriodo(eq(inicioEsperado), eq(finEsperado));
        verify(afluenciaRepository).findByFechaBetweenOrderByFechaAsc(inicioEsperado.toLocalDate(), finEsperado.toLocalDate().minusDays(1));
        verify(afluenciaRepository, never()).findAll();
    }

    @Test
    void usesTheSameInclusiveRangeForRevenueAndAttendanceAcrossMonths() {
        LocalDate start = LocalDate.of(2026, 10, 30);
        LocalDate end = LocalDate.of(2026, 11, 2);
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime until = end.plusDays(1).atStartOfDay();
        RegistroAfluencia opening = new RegistroAfluencia();
        opening.setFecha(start);
        opening.setConcurrenciaAprox(0);
        RegistroAfluencia closing = new RegistroAfluencia();
        closing.setFecha(end);
        closing.setConcurrenciaAprox(17);
        when(afluenciaRepository.findByFechaBetweenOrderByFechaAsc(start, end)).thenReturn(List.of(opening, closing));
        when(pagoRepository.sumarMontoEnPeriodo(from, until)).thenReturn(12.50);
        when(ordenRepository.sumarTotalPagadoEnPeriodo(from, until)).thenReturn(8.75);
        when(pagoRepository.countByFechaPagoGreaterThanEqualAndFechaPagoLessThan(from, until)).thenReturn(1L);
        when(ordenRepository.contarPagadasEnPeriodo(from, until)).thenReturn(2L);
        when(reservaService.contarPendientes()).thenReturn(4L);

        Map<String, Object> metrics = dashboardService.obtenerMetricasDashboard(start, end);

        assertEquals("30/10/2026 al 02/11/2026", metrics.get("periodoLabel"));
        assertEquals(new BigDecimal("21.25"), metrics.get("ingresosPeriodo"));
        assertEquals(new BigDecimal("12.50"), metrics.get("ingresosCaja"));
        assertEquals(new BigDecimal("8.75"), metrics.get("ingresosOnline"));
        assertEquals(3L, metrics.get("cantidadPagosPeriodo"));
        assertEquals(2, metrics.get("registrosAfluencia"));
        assertEquals(17, metrics.get("picoAfluencia"));
        assertEquals(4L, metrics.get("reservasPendientes"));
        assertEquals(List.of(
                Map.of("dia", "VIE", "valor", 0L, "altura", 0),
                Map.of("dia", "SÁB", "valor", 0L, "altura", 0),
                Map.of("dia", "DOM", "valor", 0L, "altura", 0),
                Map.of("dia", "LUN", "valor", 17L, "altura", 100)), metrics.get("flujoPeriodo"));
    }
}
