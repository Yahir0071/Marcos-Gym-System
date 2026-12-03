package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;

final class ProfileSecurityPaths {
    static final String CLIENT = "/cliente/seguridad";
    static final String ADMIN = "/admin/perfil/seguridad";
    static final String TECH = "/tecnico/perfil/seguridad";

    private ProfileSecurityPaths() {}

    static String security(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.equals(ADMIN) || path.startsWith(ADMIN + "/")) return ADMIN;
        if (path.equals(TECH) || path.startsWith(TECH + "/")) return TECH;
        return CLIENT;
    }

    static String profile(HttpServletRequest request) {
        return security(request) == CLIENT ? "/cliente/perfil" : security(request).replace("/seguridad", "");
    }
}
