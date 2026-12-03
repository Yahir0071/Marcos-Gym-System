package pe.edu.utp.Grupo04.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import pe.edu.utp.Grupo04.model.Plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Envía correos transaccionales con diseño HTML Energy Gym para el flujo de registro:
 * - Código de verificación de correo (6 dígitos)
 * - Comprobante interno de pago simulado (boleta / constancia DNI o RUC)
 * - Constancia de preinscripción para pago en recepción (72 horas)
 */
@Service
public class RegistroEmailNotificacionService {

    private static final Logger log = LoggerFactory.getLogger(RegistroEmailNotificacionService.class);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ObjectProvider<JavaMailSender> mailProvider;
    private final String from;

    public RegistroEmailNotificacionService(ObjectProvider<JavaMailSender> mailProvider,
                                            @Value("${app.mail.from:}") String from) {
        this.mailProvider = mailProvider;
        this.from = from == null ? "" : from.trim();
    }

    public static String construirHtmlCodigoVerificacion(String codigo) {
        String safeCode = HtmlUtils.htmlEscape(codigo == null ? "" : codigo);
        String spacedCode = safeCode.replaceAll("(.)", "$1 ").trim();
        return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Código de verificación - Energy Gym</title>
                </head>
                <body style="margin:0;padding:0;background-color:#080a0e;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#ffffff;">
                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background-color:#080a0e;padding:32px 16px;">
                    <tr>
                      <td align="center">
                        <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:560px;background-color:#11151e;border:1px solid #1f2737;border-top:4px solid #e8ff00;border-radius:12px;overflow:hidden;">
                          <tr>
                            <td style="padding:28px 32px 16px;text-align:center;border-bottom:1px solid #1f2737;">
                              <div style="font-size:11px;letter-spacing:2.4px;text-transform:uppercase;color:#a3adbd;font-weight:700;margin-bottom:6px;">
                                INSCRIPCIÓN DIGITAL
                              </div>
                              <div style="font-size:28px;font-weight:900;letter-spacing:2px;color:#ffffff;line-height:1.1;">
                                <span style="color:#e8ff00;">ENERGY</span> GYM
                              </div>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:32px 32px 24px;">
                              <h1 style="margin:0 0 12px;font-size:22px;font-weight:800;color:#ffffff;text-align:center;">
                                Verifica tu correo electrónico
                              </h1>
                              <p style="margin:0 0 24px;font-size:14px;line-height:1.6;color:#a3adbd;text-align:center;">
                                Usa el siguiente código de seguridad de 6 dígitos para confirmar tu cuenta y continuar con tu inscripción en <strong style="color:#ffffff;">Energy Gym</strong>:
                              </p>
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="margin:0 0 22px;">
                                <tr>
                                  <td align="center" style="background-color:#080a0e;border:1.5px solid #e8ff00;border-radius:10px;padding:22px 16px;">
                                    <div style="font-size:11px;letter-spacing:2px;text-transform:uppercase;color:#a3adbd;margin-bottom:8px;">
                                      TU CÓDIGO DE VERIFICACIÓN
                                    </div>
                                    <div style="font-family:'Courier New',Courier,monospace;font-size:36px;font-weight:900;letter-spacing:6px;color:#e8ff00;line-height:1.1;">
                                      %s
                                    </div>
                                  </td>
                                </tr>
                              </table>
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="margin:0 0 20px;">
                                <tr>
                                  <td align="center">
                                    <span style="display:inline-block;background-color:#171d29;border:1px solid #2b3549;color:#e8ff00;font-size:12px;font-weight:700;padding:6px 14px;border-radius:999px;">
                                      Válido por 5 minutos · Uso único
                                    </span>
                                  </td>
                                </tr>
                              </table>
                              <p style="margin:0;font-size:12px;line-height:1.6;color:#7f8a9c;text-align:center;">
                                Por tu seguridad, nunca compartas este código con nadie. Si no iniciaste un registro en Energy Gym, puedes ignorar este correo.
                              </p>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:18px 32px;background-color:#0b0e14;border-top:1px solid #1f2737;text-align:center;font-size:11px;color:#7f8a9c;">
                              <strong style="color:#ffffff;">Energy Gym</strong> · Av. Las Américas, Ate — Lima<br>
                              Lun–Vie 06:00–23:00 · Sáb 07:00–20:00 · Dom 08:00–14:00
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(spacedCode);
    }

    public void enviarComprobanteInscripcion(String emailDestino,
                                             Map<String, Object> orden,
                                             Plan plan,
                                             TarifaInscripcion tarifa,
                                             String clienteNombre,
                                             String docTipo,
                                             String docNum,
                                             LocalDate fechaInicio,
                                             LocalDate fechaFin) {
        JavaMailSender sender = mailProvider.getIfAvailable();
        if (sender == null || from.isBlank() || emailDestino == null || emailDestino.isBlank()) {
            return;
        }
        try {
            MimeMessage mime = sender.createMimeMessage();
            if (mime == null) {
                return;
            }
            String boleta = valor(orden, "boleta", "B001-00000001");
            String codigoPedido = valor(orden, "codigo", "#PED-00001");
            String fechaEmision = valor(orden, "fecha", fechaInicio.format(FECHA));
            BigDecimal total = tarifa.total().setScale(2, RoundingMode.HALF_UP);
            BigDecimal base = total.divide(new BigDecimal("1.18"), 2, RoundingMode.HALF_UP);
            BigDecimal igv = total.subtract(base).setScale(2, RoundingMode.HALF_UP);
            String totalStr = String.format(Locale.US, "%.2f", total);
            String baseStr = String.format(Locale.US, "%.2f", base);
            String igvStr = String.format(Locale.US, "%.2f", igv);
            String descuentoStr = String.format(Locale.US, "%.2f", tarifa.descuentoCupon());
            String concepto = "MEMBRESÍA " + plan.getNombre() + " (" + tarifa.periodo() + ")";
            String vigencia = fechaInicio.format(FECHA) + " al " + fechaFin.format(FECHA);

            String plain = """
                    ENERGY GYM — COMPROBANTE DE PAGO SIMULADO
                    Comprobante interno: %s
                    Pedido asociado: %s
                    Fecha de emisión: %s
                    Cliente: %s
                    Documento: %s %s
                    Concepto: %s
                    Vigencia: %s
                    Op. gravada: S/ %s
                    IGV (18%%): S/ %s
                    Descuento cupón: S/ %s
                    IMPORTE TOTAL: S/ %s

                    Documento interno sin validez tributaria.
                    Energy Gym · Av. Las Américas, Ate — Lima
                    """.formatted(boleta, codigoPedido, fechaEmision, clienteNombre,
                    docTipo, docNum, concepto, vigencia, baseStr, igvStr, descuentoStr, totalStr);

            String html = construirHtmlComprobante(boleta, codigoPedido, fechaEmision, clienteNombre,
                    docTipo, docNum, emailDestino, concepto, vigencia, baseStr, igvStr, descuentoStr, totalStr);

            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(emailDestino);
            helper.setSubject("⚡ Energy Gym — Comprobante " + boleta + " (Membresía activada)");
            helper.setText(plain, html);
            sender.send(mime);
        } catch (Exception ex) {
            log.warn("No se pudo enviar el correo del comprobante a {} ({}). La inscripción sí se completó.",
                    emailDestino, ex.getClass().getSimpleName());
        }
    }

    public void enviarConstanciaPreinscripcion(String emailDestino,
                                               String nombreTitular,
                                               String dni,
                                               Plan plan,
                                               TarifaInscripcion tarifa,
                                               String codigoPreinscripcion,
                                               String fechaLimite,
                                               BigDecimal montoReservado) {
        JavaMailSender sender = mailProvider.getIfAvailable();
        if (sender == null || from.isBlank() || emailDestino == null || emailDestino.isBlank()) {
            return;
        }
        try {
            MimeMessage mime = sender.createMimeMessage();
            if (mime == null) {
                return;
            }
            String montoStr = String.format(Locale.US, "%.2f", montoReservado);
            String plain = """
                    ENERGY GYM — PREINSCRIPCIÓN RESERVADA (72 HORAS)
                    Código de preinscripción: %s
                    Titular: %s (DNI %s)
                    Plan: %s (%s)
                    Monto reservado: S/ %s
                    Válido hasta: %s (hora de Lima)

                    Presenta este código en recepción (Av. Las Américas, Ate — Lima) para completar tu pago y activar tu carnet QR.
                    """.formatted(codigoPreinscripcion, nombreTitular, dni, plan.getNombre(), tarifa.periodo(), montoStr, fechaLimite);

            String html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0"></head>
                    <body style="margin:0;padding:0;background-color:#080a0e;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#ffffff;">
                      <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background-color:#080a0e;padding:28px 16px;">
                        <tr>
                          <td align="center">
                            <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:600px;background-color:#11151e;border:1px solid #1f2737;border-top:4px solid #e8ff00;border-radius:12px;overflow:hidden;">
                              <tr>
                                <td style="padding:24px 28px;border-bottom:1px solid #1f2737;">
                                  <div style="font-size:11px;letter-spacing:2px;color:#e8ff00;font-weight:700;text-transform:uppercase;">PREINSCRIPCIÓN RESERVADA · 72 HORAS</div>
                                  <div style="font-size:26px;font-weight:900;letter-spacing:1.5px;margin-top:4px;"><span style="color:#e8ff00;">ENERGY</span> GYM</div>
                                </td>
                              </tr>
                              <tr>
                                <td style="padding:26px 28px;">
                                  <p style="margin:0 0 18px;font-size:14px;color:#a3adbd;line-height:1.6;">
                                    Hola <strong style="color:#ffffff;">%s</strong>, tu tarifa quedó congelada por <strong style="color:#e8ff00;">72 horas</strong>. Presenta el siguiente código en recepción para activar tu membresía:
                                  </p>
                                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="margin-bottom:20px;">
                                    <tr>
                                      <td align="center" style="background-color:#080a0e;border:1.5px solid #e8ff00;border-radius:10px;padding:18px;">
                                        <div style="font-size:11px;letter-spacing:1.8px;color:#a3adbd;text-transform:uppercase;margin-bottom:6px;">CÓDIGO PARA RECEPCIÓN</div>
                                        <div style="font-family:'Courier New',Courier,monospace;font-size:26px;font-weight:900;letter-spacing:2px;color:#e8ff00;">%s</div>
                                      </td>
                                    </tr>
                                  </table>
                                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background-color:#171d29;border:1px solid #1f2737;border-radius:8px;padding:14px 16px;font-size:13px;">
                                    <tr><td style="padding:5px 0;color:#a3adbd;">Titular</td><td align="right" style="padding:5px 0;color:#ffffff;font-weight:700;">%s (DNI %s)</td></tr>
                                    <tr><td style="padding:5px 0;color:#a3adbd;">Plan y modalidad</td><td align="right" style="padding:5px 0;color:#ffffff;font-weight:700;">%s (%s)</td></tr>
                                    <tr><td style="padding:5px 0;color:#a3adbd;">Válido hasta</td><td align="right" style="padding:5px 0;color:#ffffff;font-weight:700;">%s</td></tr>
                                    <tr><td style="padding:8px 0 0;color:#e8ff00;font-weight:800;border-top:1px solid #2b3549;">MONTO A PAGAR EN SEDE</td><td align="right" style="padding:8px 0 0;color:#e8ff00;font-size:18px;font-weight:900;border-top:1px solid #2b3549;">S/ %s</td></tr>
                                  </table>
                                </td>
                              </tr>
                              <tr>
                                <td style="padding:16px 28px;background-color:#0b0e14;border-top:1px solid #1f2737;text-align:center;font-size:11px;color:#7f8a9c;">
                                  Energy Gym · Av. Las Américas, Ate — Lima · Documento interno sin validez tributaria.
                                </td>
                              </tr>
                            </table>
                          </td>
                        </tr>
                      </table>
                    </body>
                    </html>
                    """.formatted(
                    esc(nombreTitular), esc(codigoPreinscripcion), esc(nombreTitular), esc(dni),
                    esc(plan.getNombre()), esc(tarifa.periodo()), esc(fechaLimite), esc(montoStr)
            );

            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(emailDestino);
            helper.setSubject("⚡ Energy Gym — Preinscripción " + codigoPreinscripcion + " (válida 72h)");
            helper.setText(plain, html);
            sender.send(mime);
        } catch (Exception ex) {
            log.warn("No se pudo enviar constancia de preinscripción a {} ({}). La reserva sí quedó guardada.",
                    emailDestino, ex.getClass().getSimpleName());
        }
    }

    private static String construirHtmlComprobante(String boleta,
                                                   String codigoPedido,
                                                   String fechaEmision,
                                                   String clienteNombre,
                                                   String docTipo,
                                                   String docNum,
                                                   String correo,
                                                   String concepto,
                                                   String vigencia,
                                                   String baseStr,
                                                   String igvStr,
                                                   String descuentoStr,
                                                   String totalStr) {
        return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Comprobante %s - Energy Gym</title>
                </head>
                <body style="margin:0;padding:0;background-color:#080a0e;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#ffffff;">
                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background-color:#080a0e;padding:28px 14px;">
                    <tr>
                      <td align="center">
                        <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:640px;background-color:#11151e;border:1px solid #1f2737;border-top:4px solid #e8ff00;border-radius:12px;overflow:hidden;">
                          <tr>
                            <td style="padding:24px 28px;border-bottom:1px solid #1f2737;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0">
                                <tr>
                                  <td valign="middle">
                                    <div style="font-size:11px;letter-spacing:2px;color:#e8ff00;font-weight:700;text-transform:uppercase;margin-bottom:4px;">
                                      COMPROBANTE DE PAGO SIMULADO
                                    </div>
                                    <div style="font-size:26px;font-weight:900;letter-spacing:1.5px;color:#ffffff;">
                                      <span style="color:#e8ff00;">ENERGY</span> GYM
                                    </div>
                                  </td>
                                  <td align="right" valign="middle">
                                    <div style="display:inline-block;background-color:#080a0e;border:1.5px solid #e8ff00;border-radius:8px;padding:10px 16px;text-align:center;">
                                      <div style="font-size:10px;letter-spacing:1.6px;color:#e8ff00;font-weight:700;">COMPROBANTE INTERNO</div>
                                      <div style="font-family:'Courier New',Courier,monospace;font-size:16px;font-weight:900;color:#ffffff;margin-top:2px;">%s</div>
                                    </div>
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:22px 28px 8px;">
                              <div style="background-color:rgba(0,230,118,0.12);border:1px solid rgba(0,230,118,0.35);border-radius:8px;padding:12px 16px;font-size:13px;color:#00e676;font-weight:700;">
                                ✓ ¡Tu membresía está activa! Ya puedes ingresar a tu Portal del Cliente y ver tu Carnet QR.
                              </div>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:16px 28px;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="font-size:12px;border-bottom:1px solid #1f2737;padding-bottom:14px;">
                                <tr>
                                  <td width="50%%" style="padding:6px 8px 6px 0;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">FECHA DE EMISIÓN</div>
                                    <div style="color:#ffffff;font-weight:700;margin-top:2px;">%s</div>
                                  </td>
                                  <td width="50%%" style="padding:6px 0 6px 8px;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">PEDIDO ASOCIADO</div>
                                    <div style="color:#ffffff;font-weight:700;margin-top:2px;">%s</div>
                                  </td>
                                </tr>
                                <tr>
                                  <td width="50%%" style="padding:6px 8px 6px 0;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">CLIENTE</div>
                                    <div style="color:#ffffff;font-weight:700;margin-top:2px;">%s</div>
                                  </td>
                                  <td width="50%%" style="padding:6px 0 6px 8px;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">DOCUMENTO</div>
                                    <div style="color:#ffffff;font-weight:700;margin-top:2px;">%s %s</div>
                                  </td>
                                </tr>
                                <tr>
                                  <td width="50%%" style="padding:6px 8px 6px 0;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">CORREO</div>
                                    <div style="color:#ffffff;font-weight:700;margin-top:2px;">%s</div>
                                  </td>
                                  <td width="50%%" style="padding:6px 0 6px 8px;">
                                    <div style="color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">VIGENCIA</div>
                                    <div style="color:#e8ff00;font-weight:700;margin-top:2px;">%s</div>
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:4px 28px 18px;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background-color:#171d29;border:1px solid #1f2737;border-radius:8px;overflow:hidden;font-size:13px;">
                                <tr style="background-color:#0b0e14;color:#a3adbd;font-size:10px;text-transform:uppercase;letter-spacing:1px;">
                                  <th align="left" style="padding:10px 14px;">CANT.</th>
                                  <th align="left" style="padding:10px 14px;">DESCRIPCIÓN</th>
                                  <th align="right" style="padding:10px 14px;">IMPORTE</th>
                                </tr>
                                <tr>
                                  <td style="padding:12px 14px;color:#ffffff;">1</td>
                                  <td style="padding:12px 14px;color:#ffffff;font-weight:700;">%s</td>
                                  <td align="right" style="padding:12px 14px;color:#ffffff;font-weight:800;">S/ %s</td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:0 28px 24px;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="font-size:13px;">
                                <tr>
                                  <td style="padding:4px 0;color:#a3adbd;">Op. gravada (base imponible)</td>
                                  <td align="right" style="padding:4px 0;color:#ffffff;font-weight:700;">S/ %s</td>
                                </tr>
                                <tr>
                                  <td style="padding:4px 0;color:#a3adbd;">IGV (18%%)</td>
                                  <td align="right" style="padding:4px 0;color:#ffffff;font-weight:700;">S/ %s</td>
                                </tr>
                                <tr>
                                  <td style="padding:4px 0 10px;color:#a3adbd;">Descuento cupón</td>
                                  <td align="right" style="padding:4px 0 10px;color:#ffffff;font-weight:700;">S/ %s</td>
                                </tr>
                                <tr>
                                  <td style="padding:12px 0 0;border-top:1px solid #1f2737;color:#ffffff;font-weight:800;font-size:14px;letter-spacing:1px;">IMPORTE TOTAL</td>
                                  <td align="right" style="padding:12px 0 0;border-top:1px solid #1f2737;color:#e8ff00;font-weight:900;font-size:24px;">S/ %s</td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:16px 28px;background-color:#0b0e14;border-top:1px solid #1f2737;text-align:center;font-size:11px;color:#7f8a9c;">
                              Documento interno sin validez tributaria · Pago simulado sin cargos reales.<br>
                              <strong style="color:#ffffff;">Energy Gym</strong> · Av. Las Américas, Ate — Lima
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(
                esc(boleta), esc(boleta), esc(fechaEmision), esc(codigoPedido), esc(clienteNombre),
                esc(docTipo), esc(docNum), esc(correo), esc(vigencia),
                esc(concepto), esc(totalStr), esc(baseStr), esc(igvStr), esc(descuentoStr), esc(totalStr)
        );
    }

    private static String valor(Map<String, Object> map, String key, String fallback) {
        if (map == null || map.get(key) == null) {
            return fallback;
        }
        String text = String.valueOf(map.get(key)).trim();
        return text.isEmpty() ? fallback : text;
    }

    private static String esc(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
