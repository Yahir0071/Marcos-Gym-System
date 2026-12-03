package pe.edu.utp.Grupo04.service;

import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.model.Promocion;
import pe.edu.utp.Grupo04.model.enums.PeriodoMembresia;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Set;

public record TarifaInscripcion(String periodo, int meses, int porcentajePeriodo, BigDecimal subtotal,
                                BigDecimal descuentoCupon, BigDecimal total) {

    public static final ZoneId ZONA_LIMA = ZoneId.of("America/Lima");
    public static final Set<String> CUPONES_DEMO = Set.of("ENERGY2X1", "APERTURA10", "SHAKERPRO");

    public static TarifaInscripcion calcular(Plan plan, String periodo, String cupon) {
        return calcular(plan, periodo, cupon, null);
    }

    public static TarifaInscripcion calcular(Plan plan, String periodo, String cupon, Promocion promocionDb) {
        PeriodoMembresia duracion = PeriodoMembresia.interpretar(periodo);
        int meses = duracion.getMeses();
        int descuentoPeriodo = meses == 12 ? 20 : meses == 3 ? 10 : 0;
        BigDecimal subtotal = BigDecimal.valueOf(plan.getPrecio())
                .multiply(BigDecimal.valueOf(meses))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal monto = BigDecimal.valueOf(duracion.total(plan.getPrecio()))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal maximoDescuento = monto.subtract(BigDecimal.ONE).max(BigDecimal.ZERO);
        BigDecimal descuentoCupon;
        if (promocionDb != null && promocionDb.getPorcentajeDescuento() != null && promocionDb.getPorcentajeDescuento() > 0) {
            BigDecimal pct = BigDecimal.valueOf(promocionDb.getPorcentajeDescuento())
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
            descuentoCupon = monto.multiply(pct).min(maximoDescuento).setScale(2, RoundingMode.HALF_UP);
        } else {
            boolean cuponValido = CUPONES_DEMO.contains(cupon == null ? "" : cupon.strip().toUpperCase(Locale.ROOT));
            descuentoCupon = cuponValido
                    ? BigDecimal.valueOf(30).min(maximoDescuento).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return new TarifaInscripcion(duracion.name(), meses, descuentoPeriodo, subtotal,
                descuentoCupon, monto.subtract(descuentoCupon).setScale(2, RoundingMode.HALF_UP));
    }

    public LocalDate fechaFin(LocalDate inicio, int diasPlanMensual) {
        return switch (periodo) {
            case "ANUAL" -> inicio.plusYears(1);
            case "TRIMESTRAL" -> inicio.plusMonths(3);
            default -> inicio.plusDays(diasPlanMensual);
        };
    }
}
