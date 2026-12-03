package pe.edu.utp.Grupo04.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;
import pe.edu.utp.Grupo04.model.ImagenProducto;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class WebUploadsConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path uploadsDir = Paths.get("uploads").toAbsolutePath().normalize();
        String location = uploadsDir.toUri().toString();
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(location);
        registry.addResourceHandler(ImagenProducto.RUTA_ARCHIVOS + "**")
                .addResourceLocations("classpath:/static/img/productos/", location + "productos/",
                        "classpath:/static/img/")
                .resourceChain(false)
                .addResolver(new ImagenWebpResolver());
        registry.addResourceHandler("/img/**")
                .addResourceLocations("classpath:/static/img/", "classpath:/static/img/productos/")
                .resourceChain(false)
                .addResolver(new ImagenWebpResolver());
    }

    private static class ImagenWebpResolver extends PathResourceResolver {
        @Override
        protected Resource getResource(String path, Resource location) throws IOException {
            Resource original = super.getResource(path, location);
            if (original == null && (path.endsWith(".jpg") || path.endsWith(".jpeg"))) {
                String webp = path.substring(0, path.lastIndexOf('.')) + ".webp";
                return super.getResource(webp, location);
            }
            return original;
        }
    }
}
