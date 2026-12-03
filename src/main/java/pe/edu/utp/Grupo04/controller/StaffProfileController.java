package pe.edu.utp.Grupo04.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class StaffProfileController {
    @GetMapping({"/admin/perfil", "/tecnico/perfil"})
    public String perfil() { return "admin/perfil"; }
}
