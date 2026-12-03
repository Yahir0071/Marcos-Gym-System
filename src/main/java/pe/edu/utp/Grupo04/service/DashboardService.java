package pe.edu.utp.Grupo04.service;

import java.time.LocalDate;
import java.util.Map;

public interface DashboardService {
    Map<String, Object> obtenerMetricasDashboard();

    Map<String, Object> obtenerMetricasDashboard(LocalDate desde, LocalDate hasta);
}
