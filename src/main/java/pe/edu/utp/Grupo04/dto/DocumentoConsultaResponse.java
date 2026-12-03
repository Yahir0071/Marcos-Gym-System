package pe.edu.utp.Grupo04.dto;

public record DocumentoConsultaResponse(
        boolean encontrado,
        boolean servicioDisponible,
        boolean manualPermitido,
        String tipoDocumento,
        String numero,
        String nombres,
        String apellidos,
        String apellidoPaterno,
        String apellidoMaterno,
        String razonSocial,
        String estado,
        String condicion,
        String mensaje
) {

    public static DocumentoConsultaResponse dniEncontrado(String dni,
                                                          String nombres,
                                                          String apellidos,
                                                          String apellidoPaterno,
                                                          String apellidoMaterno) {
        return new DocumentoConsultaResponse(
                true,
                true,
                true,
                "DNI",
                dni,
                nombres,
                apellidos,
                apellidoPaterno,
                apellidoMaterno,
                null,
                null,
                null,
                "Datos validados correctamente en RENIEC. Puedes editarlos si necesitas corregir algo."
        );
    }

    public static DocumentoConsultaResponse rucEncontrado(String ruc,
                                                          String razonSocial,
                                                          String estado,
                                                          String condicion) {
        return new DocumentoConsultaResponse(
                true,
                true,
                true,
                "RUC",
                ruc,
                null,
                null,
                null,
                null,
                razonSocial,
                estado,
                condicion,
                "Razón social validada correctamente en SUNAT."
        );
    }

    public static DocumentoConsultaResponse noEncontrado(String tipoDocumento, String numero, String mensaje) {
        return new DocumentoConsultaResponse(
                false,
                true,
                true,
                tipoDocumento,
                numero,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mensaje
        );
    }

    public static DocumentoConsultaResponse noDisponible(String tipoDocumento, String numero, String mensaje) {
        return new DocumentoConsultaResponse(
                false,
                false,
                true,
                tipoDocumento,
                numero,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mensaje
        );
    }

    public static DocumentoConsultaResponse formatoInvalido(String tipoDocumento, String numero, String mensaje) {
        return new DocumentoConsultaResponse(
                false,
                true,
                true,
                tipoDocumento,
                numero,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mensaje
        );
    }

    public static DocumentoConsultaResponse limiteExcedido(String tipoDocumento, String numero) {
        return new DocumentoConsultaResponse(
                false,
                true,
                true,
                tipoDocumento,
                numero,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "Realizaste varias consultas seguidas. Espera un momento o ingresa tus datos manualmente."
        );
    }
}
