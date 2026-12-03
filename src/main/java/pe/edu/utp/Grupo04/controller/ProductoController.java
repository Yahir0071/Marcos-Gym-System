package pe.edu.utp.Grupo04.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.ModelAndView;
import pe.edu.utp.Grupo04.dto.ProductoDTO;
import pe.edu.utp.Grupo04.model.Producto;
import pe.edu.utp.Grupo04.model.enums.CategoriaProducto;
import pe.edu.utp.Grupo04.service.ProductoService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;


@Controller
public class ProductoController {

    private final ProductoService productoService;

    public ProductoController(ProductoService productoService) {
        this.productoService = productoService;
    }

    // --- CATÁLOGO PÚBLICO ---
    @GetMapping("/productos")
    public String productosPublico(Model model) {
        model.addAttribute("productos", productoService.listarCatalogoActivo());
        return "public/productos";
    }

    // --- DETALLE DE PRODUCTO PÚBLICO ---
    @GetMapping({"/detalle-producto", "/public/detalle-producto"})
    public ModelAndView detalleProductoPublico(@RequestParam(required = false) Long id) {
        return detalleProducto(id, "public/detalle-producto", "/productos");
    }

    // --- DETALLE DE PRODUCTO CLIENTE ---
    @GetMapping("/cliente/detalle-producto")
    public ModelAndView detalleProductoCliente(@RequestParam(required = false) Long id) {
        return detalleProducto(id, "cliente/detalle-producto", "/cliente/productos");
    }

    private ModelAndView detalleProducto(Long id, String vista, String catalogo) {
        if (id != null) {
            var producto = productoService.buscarPorId(id).filter(p -> Boolean.TRUE.equals(p.getActivo()));
            if (producto.isPresent()) {
                return new ModelAndView(vista, "producto", producto.get());
            }
        }
        ModelAndView respuesta = new ModelAndView("public/producto-no-disponible", "catalogo", catalogo);
        respuesta.setStatus(HttpStatus.NOT_FOUND);
        return respuesta;
    }

    // --- CATÁLOGO PARA CLIENTE AUTENTICADO ---
    @GetMapping("/cliente/productos")
    public String productosCliente(Model model) {
        model.addAttribute("productos", productoService.listarCatalogoActivo());
        return "cliente/productos";
    }

    // --- INVENTARIO PARA ADMINISTRACIÓN ---
    @GetMapping("/admin/productos")
    public String productosAdmin(Model model) {
        model.addAttribute("productos", productoService.listarTodos());
        model.addAttribute("categoriasProducto", CategoriaProducto.values());
        return "admin/productos";
    }

    private static final long MAX_IMAGE_BYTES = 5L * 1024L * 1024L;
    private static final Map<String, String> EXTENSIONES_IMAGEN = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    @PostMapping("/admin/productos/guardar")
    public String guardarProductoAdmin(@Valid @ModelAttribute("productoDTO") ProductoDTO productoDTO,
                                       BindingResult result,
                                       @RequestParam(value = "imagenFile", required = false) MultipartFile imagenFile,
                                       RedirectAttributes flash) {
        if (result.hasErrors()) {
            flash.addFlashAttribute("mensajeError", result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/admin/productos";
        }

        String imagenFinal;
        try {
            if (imagenFile != null && !imagenFile.isEmpty()) {
                imagenFinal = guardarImagenSubida(imagenFile);
            } else {
                imagenFinal = validarImagenUrl(productoDTO.getImagenUrl());
            }
        } catch (IllegalArgumentException | IOException e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
            return "redirect:/admin/productos";
        }

        Producto producto = productoDTO.getId() != null
                ? productoService.buscarPorId(productoDTO.getId()).orElseGet(Producto::new)
                : new Producto();
        producto.setNombre(productoDTO.getNombre().trim());
        producto.setDescripcion(productoDTO.getDescripcion() != null ? productoDTO.getDescripcion().trim() : null);
        producto.setPrecio(productoDTO.getPrecio());
        producto.setStock(productoDTO.getStock());
        producto.setImagenUrl(imagenFinal);
        producto.setActivo(productoDTO.getActivo() != null ? productoDTO.getActivo() : true);
        producto.setCategoria(productoDTO.getCategoria());

        productoService.guardar(producto);
        flash.addFlashAttribute("mensajeExito", "Producto actualizado en el inventario.");
        return "redirect:/admin/productos";
    }

    private String guardarImagenSubida(MultipartFile archivo) throws IOException {
        if (archivo.getSize() > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("La imagen supera el máximo permitido de 5 MB.");
        }
        String contentType = archivo.getContentType() == null ? "" : archivo.getContentType().toLowerCase(Locale.ROOT);
        String ext = EXTENSIONES_IMAGEN.get(contentType);
        if (ext == null) {
            throw new IllegalArgumentException("Formato no admitido. Sube una imagen JPG, PNG o WEBP.");
        }
        Path dir = Paths.get("uploads", "productos").toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String nombreArchivo = UUID.randomUUID().toString().replace("-", "") + ext;
        Path destino = dir.resolve(nombreArchivo).normalize();
        Files.copy(archivo.getInputStream(), destino, StandardCopyOption.REPLACE_EXISTING);
        return "/uploads/productos/" + nombreArchivo;
    }

    private String validarImagenUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String url = raw.strip();
        String lower = url.toLowerCase(Locale.ROOT);
        boolean valida = (lower.startsWith("https://") || lower.startsWith("http://")
                || lower.startsWith("/img/") || lower.startsWith("/uploads/"))
                && !url.contains("..");
        if (!valida) {
            throw new IllegalArgumentException("Ingresa una URL válida (https://..., /img/... o /uploads/...) o sube un archivo de imagen.");
        }
        return url;
    }

    @PostMapping("/admin/productos/cambiar-estado")
    public String cambiarEstadoProductoAdmin(@RequestParam Long id,
                                             @RequestParam boolean activo,
                                             RedirectAttributes flash) {
        try {
            productoService.cambiarEstado(id, activo);
            flash.addFlashAttribute("mensajeExito", "Estado del producto actualizado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al cambiar estado: " + e.getMessage());
        }
        return "redirect:/admin/productos";
    }
}
