package ar.com.lamontana.produccion;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Dos colas en paralelo; ninguna transacción SQL permanece abierta durante el envío nativo. */
@Component
public class ImpresionLocalWorker {
    private final ColaLocal local;
    private final ImpresionLocalService service;
    private final ProduccionService production;
    private final Set<UUID> active=ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32),r->{var t=new Thread(r,"impresion-local");t.setDaemon(true);return t;});
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(ImpresionLocalWorker.class);
    public ImpresionLocalWorker(ColaLocal local,ImpresionLocalService service,ProduccionService production){this.local=local;this.service=service;this.production=production;}
    @Scheduled(fixedDelayString="${lamontana.impresion.intervalo-ms:2500}")
    public void revisar() {
        if(!local.disponible())return;
        try {
            for(var job:service.pendientes(local.instalacion())) {
                if(!active.add(job.codigo()))continue;
                try {pool.execute(()->{try{procesar(job);}finally{active.remove(job.codigo());}});}
                catch(RejectedExecutionException busy){active.remove(job.codigo());}
            }
        }catch(Exception e){log.warn("No se pudo consultar la cola persistente de impresión ({}).",e.getClass().getSimpleName());}
    }
    void procesar(ImpresionLocalService.Pendiente selected) {
        try {
            var lock=local.bloquear(selected.codigo());
            if(lock.isEmpty())return;
            try(var ignored=lock.get()) {
                var job=service.actual(selected.id());
                if(job==null||!job.instalacion().equals(local.instalacion()))return;
                if(Set.of("PENDIENTE","PREPARANDO").contains(job.estado())) {
                    if(job.cancelar()){finalizar(job,"CANCELADO",null,"Cancelado antes de enviar instrucciones a la cola.");return;}
                    service.registrar(job.id(),"PREPARANDO",null,"Preparando el PDF confirmado y verificando permisos y opciones.");
                    var caps=local.capacidades(job.cola());
                    if(!job.destino().equals(caps.destino()))throw new IOException("Cambió el destino de la cola. Revisá la asociación antes de reintentar.");
                    var document=production.validarEnvioLocal(job.id(),caps,job.opciones());
                    local.preparar(job.codigo(),document.archivo(),document.sha256());
                    var currentCaps=local.capacidades(job.cola());
                    if(!job.destino().equals(currentCaps.destino()))throw new IOException("Cambió el destino durante la preparación. Revisá la asociación.");
                    if(!service.admitirDespacho(job.id(),()->production.validarEnvioLocal(job.id(),currentCaps,job.opciones()))) {
                        var current=service.actual(job.id());
                        if(current!=null&&current.cancelar())finalizar(current,"CANCELADO",null,"Cancelado antes del despacho.");
                        return;
                    }
                    var receipt=local.enviar(job.cola(),job.codigo(),job.opciones());
                    service.registrar(job.id(),"EN_COLA",receipt.id(),"La cola aceptó el documento. Esto todavía no confirma que terminó.");
                    local.limpiar(job.codigo());
                }
                observar(selected);
            }
        }catch(Exception failure) {
            try {
                var current=service.actual(selected.id());
                if(current==null)return;
                String detail=failure instanceof ResponseStatusException r?r.getReason():failure instanceof IOException?failure.getMessage():"No se pudo completar la comprobación local.";
                if(detail==null)detail="No se pudo comprobar el resultado de impresión.";
                detail=detail.substring(0,Math.min(detail.length(),450));
                if(Set.of("PENDIENTE","PREPARANDO").contains(current.estado()))finalizar(current,"ERROR",null,detail);
                else {
                    Integer id=current.idNativo();
                    if(id==null)try{id=local.recibo(current.codigo()).map(ColaLocal.Recibo::id).orElse(null);}catch(IOException ignored){}
                    service.registrar(current.id(),id==null?"DESCONOCIDO":"ATENCION",id,detail+" Revisá el resultado.");
                    local.limpiar(current.codigo());
                }
            }catch(Exception unavailable){log.warn("No se pudo registrar la observación de impresión ({}). No se reenvía el trabajo.",unavailable.getClass().getSimpleName());}
        }
    }
    private void observar(ImpresionLocalService.Pendiente selected) throws IOException {
        var job=service.actual(selected.id());
        if(job==null)return;
        Integer id=job.idNativo();
        if(id==null) {
            var receipt=local.recibo(job.codigo());
            if(receipt.isPresent())id=receipt.get().id();
        }
        if(id==null){service.registrar(job.id(),"DESCONOCIDO",null,"No se recibió una identidad de cola. Verificá el resultado antes de reimprimir.");return;}
        String state=local.estado(job.cola(),id,job.codigo(),job.cancelar());
        if(state.equals("FINALIZADO_COLA")&&!local.recibo(job.codigo()).map(r->r.fase().equals("ENVIADO")).orElse(false)) {
            service.registrar(job.id(),"DESCONOCIDO",id,"La cola terminó pero no hay constancia durable del envío completo del documento. Verificá las hojas; no se reenviará.");
            return;
        }
        String detail=switch(state) {
            case "FINALIZADO_COLA"->"Finalizado según la cola. Falta la inspección humana; no confirma por sí solo la salida física de todas las hojas.";
            case "CANCELADO"->"La cola confirmó la cancelación. Algunas páginas podrían haberse impreso.";
            case "ERROR"->"La cola informó un error terminal. Revisá las hojas producidas antes de reimprimir.";
            case "DESCONOCIDO"->"El trabajo no es identificable en la cola. Su desaparición no confirma que terminó.";
            case "ATENCION"->"La cola requiere atención: revisá papel, conexión, estado y avisos de la impresora.";
            case "CANCELACION_SOLICITADA"->"Cancelación enviada a la cola; pendiente de confirmar su resultado.";
            case "IMPRIMIENDO"->"El sistema informa impresión en curso.";
            default->"Trabajo aceptado y pendiente en la cola del sistema.";
        };
        if(ImpresionLocalService.TERMINALES.contains(state))finalizar(job,state,id,detail);
        else service.registrar(job.id(),state,id,detail);
    }
    private void finalizar(ImpresionLocalService.Pendiente job,String state,Integer id,String detail) throws IOException {
        production.finalizarEnvioLocal(job.id(),state,id,detail);
        if(state.equals("FINALIZADO_COLA")&&id!=null)local.liberar(job.cola(),id,job.codigo());
        local.limpiar(job.codigo());
    }
    @PreDestroy public void cerrar(){pool.shutdownNow();}
}
