package pe.edu.utp.Grupo04.service.impl;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.Membresia;
import pe.edu.utp.Grupo04.model.RegistroAfluencia;
import pe.edu.utp.Grupo04.model.enums.EstadoEquipo;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import pe.edu.utp.Grupo04.repository.MembresiaRepository;
import pe.edu.utp.Grupo04.repository.OrdenRepository;
import pe.edu.utp.Grupo04.repository.PagoRepository;
import pe.edu.utp.Grupo04.repository.RegistroAfluenciaRepository;
import pe.edu.utp.Grupo04.service.DashboardService;
import pe.edu.utp.Grupo04.service.EquipoService;
import pe.edu.utp.Grupo04.service.MembresiaService;
import pe.edu.utp.Grupo04.service.ReservaService;
import pe.edu.utp.Grupo04.service.SocioService;
import pe.edu.utp.Grupo04.service.TarifaInscripcion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final DateTimeFormatter FECHA_CORTA = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final String[] DIAS_CORTOS = {"LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB", "DOM"};

    private final SocioService socioService;
    private final MembresiaService membresiaService;
    private final ReservaService reservaService;
    private final EquipoService equipoService;
    private final PagoRepository pagoRepository;
    private final OrdenRepository ordenRepository;
    private final RegistroAfluenciaRepository afluenciaRepository;
    private final MembresiaRepository membresiaRepository;
    private final Clock clock;

    @Autowired
    public DashboardServiceImpl(SocioService socioService,
                                MembresiaService membresiaService,
                                ReservaService reservaService,
                                EquipoService equipoService,
                                PagoRepository pagoRepository,
                                OrdenRepository ordenRepository,
                                RegistroAfluenciaRepository afluenciaRepository,
                                MembresiaRepository membresiaRepository) {
        this(socioService, membresiaService, reservaService, equipoService,
                pagoRepository, ordenRepository, afluenciaRepository, membresiaRepository,
                Clock.system(TarifaInscripcion.ZONA_LIMA));
    }

    DashboardServiceImpl(SocioService socioService,
                         MembresiaService membresiaService,
                         ReservaService reservaService,
                         EquipoService equipoService,
                         PagoRepository pagoRepository,
                         OrdenRepository ordenRepository,
                         RegistroAfluenciaRepository afluenciaRepository,
                         MembresiaRepository membresiaRepository,
                         Clock clock) {
        this.socioService = socioService;
        this.membresiaService = membresiaService;
        this.reservaService = reservaService;
        this.equipoService = equipoService;
        this.pagoRepository = pagoRepository;
        this.ordenRepository = ordenRepository;
        this.afluenciaRepository = afluenciaRepository;
        this.membresiaRepository = membresiaRepository;
        this.clock = clock;
    }

    @Override
    public Map<String, Object> obtenerMetricasDashboard() {
        YearMonth mesActual = YearMonth.now(clock);
        return obtenerMetricasDashboard(mesActual.atDay(1), mesActual.atEndOfMonth());
    }

    @Override
    public Map<String, Object> obtenerMetricasDashboard(LocalDate desde, LocalDate hasta) {
        Map<String, Object> metricas = new HashMap<>();
        LocalDate hoy = LocalDate.now(clock);
        LocalDateTime inicio = desde.atStartOfDay();
        LocalDateTime finExclusivo = hasta.plusDays(1).atStartOfDay();

        long totalSocios = socioService.contarTotalSocios();
        List<Membresia> membresiasActivasLista = membresiaRepository.findByEstado(EstadoMembresia.ACTIVA).stream()
                .filter(m -> m.getFechaFin() == null || !m.getFechaFin().isBefore(hoy))
                .toList();
        long membresiasActivas = membresiasActivasLista.size();
        List<Membresia> proximasAVencerLista = membresiaService.listarProximasAVencer(7);
        long reservasPendientes = reservaService.contarPendientes();

        long equiposOperativos = equipoService.contarPorEstado(EstadoEquipo.OPERATIVO);
        long equiposEnMantenimiento = equipoService.contarPorEstado(EstadoEquipo.EN_MANTENIMIENTO);
        long equiposFueraServicio = equipoService.contarPorEstado(EstadoEquipo.FUERA_DE_SERVICIO);
        long totalEquipos = equiposOperativos + equiposEnMantenimiento + equiposFueraServicio;

        Double sumaCaja = pagoRepository.sumarMontoEnPeriodo(inicio, finExclusivo);
        Double sumaOnline = ordenRepository.sumarTotalPagadoEnPeriodo(inicio, finExclusivo);
        BigDecimal ingresosCaja = BigDecimal.valueOf(sumaCaja != null ? sumaCaja : 0.0).setScale(2, RoundingMode.HALF_UP);
        BigDecimal ingresosOnline = BigDecimal.valueOf(sumaOnline != null ? sumaOnline : 0.0).setScale(2, RoundingMode.HALF_UP);
        long cantidadPagos = pagoRepository.countByFechaPagoGreaterThanEqualAndFechaPagoLessThan(inicio, finExclusivo)
                + ordenRepository.contarPagadasEnPeriodo(inicio, finExclusivo);

        metricas.put("totalSocios", totalSocios);
        metricas.put("membresiasActivas", membresiasActivas);
        metricas.put("membresiasPorVencer", proximasAVencerLista.size());
        metricas.put("proximasAVencerLista", proximasAVencerLista);
        metricas.put("reservasPendientes", reservasPendientes);
        metricas.put("equiposOperativos", equiposOperativos);
        metricas.put("equiposEnMantenimiento", equiposEnMantenimiento);
        metricas.put("equiposFueraServicio", equiposFueraServicio);
        metricas.put("totalEquipos", totalEquipos);

        metricas.put("ingresosPeriodo", ingresosCaja.add(ingresosOnline));
        metricas.put("ingresosCaja", ingresosCaja);
        metricas.put("ingresosOnline", ingresosOnline);
        metricas.put("cantidadPagosPeriodo", cantidadPagos);
        metricas.put("desde", desde);
        metricas.put("hasta", hasta);
        metricas.put("hoy", hoy);
        metricas.put("inicioSemana", hoy.with(DayOfWeek.MONDAY));
        metricas.put("periodoLabel", FECHA_CORTA.format(desde)
                + (desde.equals(hasta) ? "" : " al " + FECHA_CORTA.format(hasta)));

        List<RegistroAfluencia> registros = afluenciaRepository.findByFechaBetweenOrderByFechaAsc(desde, hasta)
                .stream().filter(r -> r.getConcurrenciaAprox() != null).toList();
        metricas.put("registrosAfluencia", registros.size());
        metricas.put("picoAfluencia", registros.stream().mapToInt(RegistroAfluencia::getConcurrenciaAprox)
                .map(valor -> Math.max(0, valor)).max().orElse(0));
        metricas.put("flujoPeriodo", construirBarrasPorDia(registros, desde, hasta));
        metricas.put("tendencias", construirTendencias(desde, hasta,
                pagoRepository.resumirPagosPorFecha(inicio, finExclusivo),
                ordenRepository.resumirPagadasPorFecha(inicio, finExclusivo)));

        // Distribución real de membresías activas por plan (sin porcentajes ficticios)
        metricas.put("distribucionPlanes", construirDistribucionPlanes(membresiasActivasLista));
        double tasaActivos = totalSocios > 0 ? Math.min(100.0, (membresiasActivas * 100.0) / totalSocios) : 0.0;
        metricas.put("tasaSociosActivos", Math.round(tasaActivos * 10.0) / 10.0);

        return metricas;
    }

    private List<Map<String, Object>> construirTendencias(LocalDate desde, LocalDate hasta,
                                                          List<Object[]> caja, List<Object[]> online) {
        int dias = Math.toIntExact(ChronoUnit.DAYS.between(desde, hasta) + 1);
        int paso = dias <= 7 ? 1 : dias <= 49 ? 7 : Math.ceilDiv(dias, 7);
        Map<LocalDate, BigDecimal> ingresos = new HashMap<>();
        Map<LocalDate, Long> pagos = new HashMap<>();
        for (List<Object[]> canal : List.of(caja, online)) {
            for (Object[] fila : canal) {
                LocalDate dia = (LocalDate) fila[0];
                ingresos.merge(dia, BigDecimal.valueOf(((Number) fila[1]).doubleValue()), BigDecimal::add);
                pagos.merge(dia, ((Number) fila[2]).longValue(), Long::sum);
            }
        }
        List<Map<String, Object>> series = new ArrayList<>();
        DateTimeFormatter corto = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
        for (int offset = 0; offset < dias; offset += paso) {
            LocalDate inicio = desde.plusDays(offset);
            LocalDate fin = desde.plusDays(Math.min(offset + paso, dias) - 1L);
            BigDecimal total = inicio.datesUntil(fin.plusDays(1)).map(d -> ingresos.getOrDefault(d, BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
            long cantidad = inicio.datesUntil(fin.plusDays(1)).mapToLong(d -> pagos.getOrDefault(d, 0L)).sum();
            Map<String, Object> bloque = new LinkedHashMap<>();
            bloque.put("desde", inicio);
            bloque.put("hasta", fin);
            bloque.put("label", corto.format(inicio));
            bloque.put("intervalo", FECHA_CORTA.format(inicio) + (inicio.equals(fin) ? "" : " – " + FECHA_CORTA.format(fin)));
            bloque.put("ingresos", total);
            bloque.put("pagos", cantidad);
            series.add(bloque);
        }
        double maxIngreso = series.stream().mapToDouble(b -> ((Number) b.get("ingresos")).doubleValue()).max().orElse(0);
        long maxPagos = series.stream().mapToLong(b -> (long) b.get("pagos")).max().orElse(0);
        for (Map<String, Object> bloque : series) {
            bloque.put("alturaIngresos", maxIngreso > 0 ? Math.round(100 * ((Number) bloque.get("ingresos")).doubleValue() / maxIngreso) : 0);
            bloque.put("alturaPagos", maxPagos > 0 ? Math.round(100.0 * (long) bloque.get("pagos") / maxPagos) : 0);
        }
        return series;
    }

    private List<Map<String, Object>> construirBarrasPorDia(List<RegistroAfluencia> registros,
                                                            LocalDate desde,
                                                            LocalDate hasta) {
        List<DayOfWeek> dias = desde.datesUntil(hasta.plusDays(1)).limit(7).map(LocalDate::getDayOfWeek).toList();
        Map<DayOfWeek, Long> acumulados = new EnumMap<>(DayOfWeek.class);
        dias.forEach(dia -> acumulados.put(dia, 0L));

        for (RegistroAfluencia r : registros) {
            if (r.getFecha() != null
                    && !r.getFecha().isBefore(desde)
                    && !r.getFecha().isAfter(hasta)
                    && r.getConcurrenciaAprox() != null) {
                DayOfWeek dow = r.getFecha().getDayOfWeek();
                acumulados.put(dow, acumulados.get(dow) + Math.max(0, r.getConcurrenciaAprox()));
            }
        }

        long max = acumulados.values().stream().mapToLong(Long::longValue).max().orElse(0);
        List<Map<String, Object>> barras = new ArrayList<>();
        for (DayOfWeek dia : dias) {
            long val = acumulados.get(dia);
            int altura = (max > 0 && val > 0) ? Math.max(12, (int) Math.round((val * 100.0) / max)) : 0;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("dia", DIAS_CORTOS[dia.ordinal()]);
            item.put("valor", val);
            item.put("altura", altura);
            barras.add(item);
        }
        return barras;
    }

    private List<Map<String, Object>> construirDistribucionPlanes(List<Membresia> activas) {
        Map<String, Long> conteo = new LinkedHashMap<>();
        Map<String, Double> precios = new HashMap<>();

        for (Membresia m : activas) {
            if (m.getPlan() != null && m.getPlan().getNombre() != null) {
                String nombre = m.getPlan().getNombre();
                conteo.put(nombre, conteo.getOrDefault(nombre, 0L) + 1L);
                if (m.getPlan().getPrecio() != null) {
                    precios.putIfAbsent(nombre, m.getPlan().getPrecio());
                }
            }
        }

        long total = activas.size();
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Map.Entry<String, Long> entry : conteo.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nombre", entry.getKey());
            row.put("precio", precios.getOrDefault(entry.getKey(), 0.0));
            row.put("cantidad", entry.getValue());
            int pct = total > 0 ? (int) Math.round((entry.getValue() * 100.0) / total) : 0;
            row.put("porcentaje", pct);
            resultado.add(row);
        }
        return resultado;
    }
}
