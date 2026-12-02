package pe.edu.utp.Grupo04.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.utp.Grupo04.repository.MembresiaRepository;
import pe.edu.utp.Grupo04.repository.OrdenRepository;
import pe.edu.utp.Grupo04.repository.PagoRepository;
import pe.edu.utp.Grupo04.repository.SocioRepository;
import pe.edu.utp.Grupo04.service.MembresiaService;
import pe.edu.utp.Grupo04.service.TwoStepService;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Controller
@RequestMapping("/cliente/perfil")
public class ClientProfileController {
    private static final Pattern PHONE = Pattern.compile("[0-9]{9}");
    private final SocioRepository socios;
    private final MembresiaRepository memberships;
    private final MembresiaService membershipService;
    private final PagoRepository payments;
    private final OrdenRepository orders;
    private final TwoStepService verification;

    public ClientProfileController(SocioRepository socios, MembresiaRepository memberships,
                                   MembresiaService membershipService, PagoRepository payments,
                                   OrdenRepository orders, TwoStepService verification) {
        this.socios = socios;
        this.memberships = memberships;
        this.membershipService = membershipService;
        this.payments = payments;
        this.orders = orders;
        this.verification = verification;
    }

    @GetMapping
    public String profile(Authentication authentication, Model model) {
        String username = authentication.getName();
        model.addAttribute("correo", username);
        model.addAttribute("twoStepEnabled", verification.enabled(username));
        socios.findByUsuarioUsername(username).ifPresent(socio -> {
            model.addAttribute("socio", socio);
            membershipService.obtenerMembresiaActivaPorUsername(username)
                    .or(() -> memberships.findFirstBySocioIdOrderByIdDesc(socio.getId()))
                    .ifPresent(membership -> model.addAttribute("membresia", membership));
            var counter = payments.findFirstByMembresiaSocioIdAndFechaPagoIsNotNullOrderByFechaPagoDescIdDesc(socio.getId())
                    .map(payment -> new BillingPayment(payment.getMetodoPago(), payment.getFechaPago(), payment.getMonto(), false));
            var online = orders.findPaidMembershipOrders(socio.getId(), org.springframework.data.domain.PageRequest.of(0, 1))
                    .stream().map(order -> {
                        var confirmedAt = order.getFechaConfirmacionPago();
                        String lastFour = order.getCardLast4();
                        String method = lastFour != null && lastFour.matches("[0-9]{4}")
                                ? "Tarjeta simulada •••• " + lastFour : "Tarjeta (pago simulado)";
                        return new BillingPayment(method,
                                confirmedAt == null ? order.getFecha() : confirmedAt, order.getTotal(), confirmedAt == null);
                    });
            Stream.concat(online, counter.stream()).max(Comparator.comparing(BillingPayment::fechaPago))
                    .ifPresent(payment -> model.addAttribute("ultimoPago", payment));
        });
        return "cliente/perfil";
    }

    public record BillingPayment(String metodoPago, LocalDateTime fechaPago, Double monto, boolean fechaDeOrden) {}

    @PostMapping("/telefono")
    public String updatePhone(Authentication authentication, @RequestParam String telefono, RedirectAttributes flash) {
        if (!PHONE.matcher(telefono).matches()) {
            flash.addFlashAttribute("errorTelefono", "Ingresa un teléfono de exactamente 9 dígitos.");
        } else {
            socios.findByUsuarioUsername(authentication.getName()).ifPresentOrElse(socio -> {
                socio.setTelefono(telefono);
                socios.save(socio);
                flash.addFlashAttribute("telefonoActualizado", true);
            }, () -> flash.addFlashAttribute("errorTelefono", "Tu cuenta aún no está vinculada a un perfil de socio."));
        }
        return "redirect:/cliente/perfil#datos-personales";
    }
}
