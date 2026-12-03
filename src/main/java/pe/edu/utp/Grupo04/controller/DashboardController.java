package pe.edu.utp.Grupo04.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletResponse;
import pe.edu.utp.Grupo04.service.DashboardService;
import pe.edu.utp.Grupo04.service.ReservaService;
import pe.edu.utp.Grupo04.service.DashboardWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
public class DashboardController {

    private final DashboardService dashboardService;
    private final ReservaService reservaService;

    public DashboardController(DashboardService dashboardService,
                               ReservaService reservaService) {
        this.dashboardService = dashboardService;
        this.reservaService = reservaService;
    }

    @GetMapping({"/admin", "/admin/dashboard"})
    public String dashboard(@RequestParam(required = false) String desde,
                            @RequestParam(required = false) String hasta,
                            @RequestParam(required = false) String formato,
                            Model model, HttpServletResponse response) throws IOException {
        boolean sinInicio = desde == null || desde.isBlank();
        boolean sinFin = hasta == null || hasta.isBlank();
        Map<String, Object> metricas;
        if (sinInicio && sinFin) {
            metricas = dashboardService.obtenerMetricasDashboard();
        } else {
            model.addAttribute("desdeIngresado", desde);
            model.addAttribute("hastaIngresado", hasta);
            if (sinInicio) {
                return periodoInvalido(model, response, "Indicá la fecha desde la que querés consultar.");
            }
            LocalDate inicio;
            LocalDate fin;
            try {
                inicio = leerFecha(desde);
                fin = sinFin ? inicio : leerFecha(hasta);
            } catch (DateTimeParseException e) {
                return periodoInvalido(model, response, "Ingresá fechas válidas con el formato AAAA-MM-DD.");
            }
            if (fin.isBefore(inicio)) {
                return periodoInvalido(model, response, "La fecha hasta no puede ser anterior a la fecha desde.");
            }
            if (fin.isAfter(inicio.plusDays(365))) {
                return periodoInvalido(model, response, "Elegí un período de hasta 366 días.");
            }
            metricas = dashboardService.obtenerMetricasDashboard(inicio, fin);
        }
        if ("xlsx".equals(formato)) {
            exportar(metricas, response);
            return null;
        }
        model.addAttribute("metricas", metricas);
        model.addAttribute("proximasAVencer", metricas.getOrDefault("proximasAVencerLista", Collections.emptyList()));
        model.addAttribute("reservas", reservaService.listarTodas());
        return "admin/dashboard";
    }

    private static void exportar(Map<String, Object> m, HttpServletResponse response) throws IOException {
        Map<String, List<List<Object>>> hojas = new LinkedHashMap<>();
        hojas.put("Actividad", List.of(
                List.of("Período (Lima)", m.get("periodoLabel")),
                List.of("Ingresos (PEN)", m.get("ingresosPeriodo")),
                List.of("Caja (PEN)", m.get("ingresosCaja")),
                List.of("Órdenes en línea (PEN)", m.get("ingresosOnline")),
                List.of("Pagos", m.get("cantidadPagosPeriodo")),
                List.of("Registros de afluencia", m.get("registrosAfluencia")),
                List.of("Pico de afluencia en una franja", m.get("picoAfluencia"))));
        List<List<Object>> tendencias = new ArrayList<>();
        tendencias.add(List.of("Desde", "Hasta", "Ingresos (PEN)", "Pagos"));
        for (Object bloque : (List<?>) m.get("tendencias")) {
            Map<?, ?> datos = (Map<?, ?>) bloque;
            tendencias.add(List.of(datos.get("desde"), datos.get("hasta"), datos.get("ingresos"), datos.get("pagos")));
        }
        hojas.put("Tendencias", tendencias);
        List<List<Object>> afluencia = new ArrayList<>();
        afluencia.add(List.of("Día de semana", "Suma de conteos aproximados por franja (no visitas únicas)"));
        for (Object barra : (List<?>) m.get("flujoPeriodo")) {
            Map<?, ?> datos = (Map<?, ?>) barra;
            afluencia.add(List.of(datos.get("dia"), datos.get("valor")));
        }
        hojas.put("Afluencia", afluencia);
        List<List<Object>> actual = new ArrayList<>(List.of(
                List.of("Estado al", m.get("hoy")),
                List.of("Socios", m.get("totalSocios")),
                List.of("Membresías activas", m.get("membresiasActivas")),
                List.of("Membresías por vencer (7 días)", m.get("membresiasPorVencer")),
                List.of("Reservas pendientes", m.get("reservasPendientes")),
                List.of("Equipos operativos", m.get("equiposOperativos")),
                List.of("Equipos en mantenimiento", m.get("equiposEnMantenimiento")),
                List.of("Equipos fuera de servicio", m.get("equiposFueraServicio")),
                List.of("Plan", "Membresías activas")));
        for (Object plan : (List<?>) m.get("distribucionPlanes")) {
            Map<?, ?> datos = (Map<?, ?>) plan;
            actual.add(List.of(datos.get("nombre"), datos.get("cantidad")));
        }
        hojas.put("Estado actual", actual);
        var archivo = new ByteArrayOutputStream();
        DashboardWorkbook.write(archivo, hojas);
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=dashboard-" + m.get("desde") + "-a-" + m.get("hasta") + ".xlsx");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLength(archivo.size());
        archivo.writeTo(response.getOutputStream());
    }

    private static LocalDate leerFecha(String value) {
        if (!value.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}") || value.equals("9999-12-31")) {
            throw new DateTimeParseException("Unsupported reporting date", value, 0);
        }
        return LocalDate.parse(value);
    }

    private static String periodoInvalido(Model model, HttpServletResponse response, String mensaje) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("errorPeriodo", mensaje);
        return "admin/dashboard";
    }
}
