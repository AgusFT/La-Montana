package ar.com.lamontana.produccion;

import java.io.IOException;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/operacion/impresoras")
public class ImpresionLocalController {
    private final ImpresionLocalService service;
    public ImpresionLocalController(ImpresionLocalService service) { this.service=service; }
    @GetMapping("/conexiones-locales")
    public ImpresionLocalService.Panel panel(Principal p) { return service.panel(p.getName()); }
    @PostMapping("/{impresora}/conexion-local")
    public ImpresionLocalService.Conexion vincular(@PathVariable UUID impresora,@RequestBody ImpresionLocalService.Vincular in,Principal p) {
        try { return service.vincular(impresora,in,p.getName()); }
        catch(IOException e) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,e.getMessage()); }
    }
}
