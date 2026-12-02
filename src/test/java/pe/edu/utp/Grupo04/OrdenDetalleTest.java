package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import pe.edu.utp.Grupo04.model.OrdenDetalle;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrdenDetalleTest {
    @Test
    void redondeaSubtotalDecimalAlCentavo() {
        OrdenDetalle detalle = new OrdenDetalle();
        detalle.setPrecioUnitario(1.005);
        detalle.setCantidad(1);

        assertEquals(1.01, detalle.getSubtotal());
    }
}
