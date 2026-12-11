package ar.com.lamontana.pagos;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
class MercadoPagoController {
    private final MercadoPagoService mp;
    MercadoPagoController(MercadoPagoService mp){this.mp=mp;}
    record Credenciales(String token,String firma,boolean produccion){}
    record Cuenta(UUID cuenta){}
    record Checkout(UUID operacion,String concepto,UUID cancelar,String importe){}
    @GetMapping("/api/admin/mercado-pago")
    MercadoPagoService.Estado estado(Principal p){return mp.estado(p.getName());}
    @PostMapping("/api/admin/mercado-pago")
    MercadoPagoService.Estado guardar(Principal p,@RequestBody Credenciales c){return mp.vincular(p.getName(),c.token(),c.firma(),c.produccion());}
    @PostMapping("/api/admin/mercado-pago/activar")
    MercadoPagoService.Estado activar(Principal p,@RequestBody Cuenta c){return mp.cambiar(p.getName(),c.cuenta(),true);}
    @PostMapping("/api/admin/mercado-pago/desconectar")
    MercadoPagoService.Estado desconectar(Principal p,@RequestBody Cuenta c){return mp.cambiar(p.getName(),c.cuenta(),false);}
    @PostMapping("/api/cliente/mercado-pago/{quote}/checkout")
    MercadoPagoService.Resultado checkout(Principal p,@PathVariable UUID quote,@RequestBody Checkout c){
        if(c.operacion()==null)throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST);
        return mp.checkout(quote,c.operacion(),c.concepto(),p.getName(),c.cancelar(),c.importe());
    }
    @PostMapping("/api/admin/mercado-pago/{pago}/devolver")
    MercadoPagoService.Resultado devolver(Principal p,@PathVariable UUID pago,@RequestBody MercadoPagoService.Devolucion d){return mp.devolver(pago,d,p.getName());}
    record Cancelacion(UUID operacion){}
    @PostMapping("/api/admin/mercado-pago/{quote}/cancelar")
    MercadoPagoService.Resultado cancelar(Principal p,@PathVariable UUID quote,@RequestBody Cancelacion in){
        return mp.cancelarEnCaja(quote,in.operacion(),p.getName());
    }
    @GetMapping("/api/admin/mercado-pago/recuperaciones")
    MercadoPagoService.Recuperaciones recuperaciones(Principal p){return mp.recuperaciones(p.getName());}
    record Resolucion(String motivo){}
    @PostMapping("/api/admin/mercado-pago/{id}/resolver")
    void resolver(Principal p,@PathVariable UUID id,@RequestBody Resolucion in){mp.resolver(id,in.motivo(),p.getName());}
    @PostMapping("/api/admin/mercado-pago/{id}/descartar-devolucion")
    void descartar(Principal p,@PathVariable UUID id,@RequestBody Resolucion in){mp.descartarDevolucionRestaurada(id,in.motivo(),p.getName());}
    record Conciliar(String referencia,java.time.Instant fecha){}
    @PostMapping("/api/admin/mercado-pago/{operacion}/conciliar")
    MercadoPagoService.Resultado conciliar(Principal p,@PathVariable UUID operacion,@RequestBody Conciliar in){
        return mp.conciliarDevolucion(operacion,in.referencia(),p.getName(),in.fecha());
    }
    @PostMapping("/api/mercado-pago/avisos/{cuenta}")
    @ResponseStatus(HttpStatus.OK)
    void aviso(@PathVariable UUID cuenta,@RequestParam("data.id") String id,@RequestHeader(value="x-request-id",required=false) String request,
            @RequestHeader(value="x-signature",required=false) String firma,@RequestBody JsonNode body){mp.aviso(cuenta,id,request,firma,body);}
}
