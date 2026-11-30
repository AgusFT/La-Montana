//#region ENCABEZADO · EntregaConfiguracionService.java
/*
 * ========================================================================
 * ARCHIVO: EntregaConfiguracionService.java
 * ========================================================================
 * FUNCIÓN
 * Valida y guarda calendarios y condiciones de entrega por versión. Calcula tiempos y opciones de
 * retiro, puntos y domicilio usando las capacidades y disponibilidades correspondientes.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] EntregaConfiguracionService(JdbcTemplate jdbc, ConfiguracionService configuracion,
 *   EvaluadorCalendario evaluador, EvaluadorFranjas franjas)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] ConfiguracionService.Borrador guardar(UUID codigo, GuardarEntrega input, String
 *   correo)
 * - [public] Validacion validar(UUID codigo, String correo)
 * - [paquete] Validacion evaluar(UUID codigo, String correo, boolean programada)
 * - [paquete] Validacion evaluarVigente(UUID codigo, String correo)
 * - [paquete] Validacion evaluarHistorica(UUID codigo, String correo)
 * - [private] Validacion evaluarEstado(UUID codigo, String correo, String estado)
 * - [public] EvaluadorCalendario.Simulacion simular(UUID codigo, SimularEntrega input, String
 *   correo)
 * - [public] EvaluadorCalendario.Simulacion simular(UUID codigo, SimularEntrega input, String
 *   correo, int minimoServiciosMinutos)
 * - [paquete] List<PuntoDisponible> puntosCotizacion(ConfiguracionService.Borrador b)
 * - [paquete] EvaluadorCalendario.Simulacion calcular(ConfiguracionService.Borrador b,
 *   SimularEntrega input, int minimoServiciosMinutos)
 * - [private] List<PuntoDisponible> opciones(EntregaRepositorio.Entrega entrega, List<Sucursal>
 *   sucursales)
 * - [private] List<Problema> problemasCalendario(EntregaRepositorio.Horario horario, UUID codigo,
 *   String nombre)
 * - [private] List<Sucursal> operativas(long config)
 * - [private] Sucursal sucursal(UUID codigo)
 * - [private] long id(UUID codigo)
 * - [private] void editable(ConfiguracionService.Borrador b, Long version)
 * - [private] BigDecimal horas(String texto, boolean preparacion)
 * - [private] void validarDias(List<Dia> dias)
 * - [private] Time hora(String texto)
 * - [private] void exigir(boolean condicion, String mensaje)
 *   Rechaza la operación si no se cumple la condición indicada.
 * - [private] ResponseStatusException conflicto(String mensaje)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - EntregaConfiguracionService (clase).
 * - EntregaConfiguracionService.Problema (record).
 * - EntregaConfiguracionService.PuntoDisponible (record).
 * - EntregaConfiguracionService.Validacion (record).
 * - EntregaConfiguracionService.Sucursal (record).
 * - EntregaConfiguracionService.Calendario (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.configuracion;

import static ar.com.lamontana.configuracion.EntregaConfiguracionController.*;
import java.math.BigDecimal;
import java.sql.Time;
import java.time.LocalTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EntregaConfiguracionService {
    private final JdbcTemplate jdbc;
    private final ConfiguracionService configuracion;
    private final EvaluadorCalendario evaluador;
    private final EvaluadorFranjas franjas;
    public EntregaConfiguracionService(JdbcTemplate jdbc,ConfiguracionService configuracion,EvaluadorCalendario evaluador,EvaluadorFranjas franjas){this.jdbc=jdbc;this.configuracion=configuracion;this.evaluador=evaluador;this.franjas=franjas;}
    public record Problema(String codigo,UUID sucursal,String mensaje){}
    public record PuntoDisponible(UUID punto,UUID sucursal,int prioridad,String nombre,String zonaHoraria,String costo,long versionDisponibilidad){}
    public record Validacion(long version,boolean valida,List<Problema> problemas,List<String> avisos,List<PuntoDisponible> puntosDisponibles){}
    private record Sucursal(long id,UUID codigo,String nombre,String zona){}
    private record Calendario(long sucursal,String zona,List<Dia> dias,List<PuntoEntregaController.Franja> franjasRetiro){}

    @Transactional
    public ConfiguracionService.Borrador guardar(UUID codigo,GuardarEntrega input,String correo) {
        configuracion.bloquear();long actor=configuracion.propietario(correo);String huella=configuracion.huella(input);
        var repetido=configuracion.reintento(input.operacion(),"GUARDAR_ENTREGA",codigo,actor,huella);if(repetido!=null)return repetido;
        var borrador=configuracion.cargar(codigo);editable(borrador,input.version());
        if(input.matrizConfirmada()&&input.casaMatriz()==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Seleccioná la casa matriz antes de confirmarla.");
        Long matriz=null;
        if(input.casaMatriz()!=null){var seleccion=sucursal(input.casaMatriz());
            if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT estado='ACTIVA' FROM lamontana.sucursal WHERE id_sucursal=?",Boolean.class,seleccion.id())))throw conflicto("La casa matriz debe ser una sucursal activa.");
            matriz=seleccion.id();}
        BigDecimal preparacion=horas(input.preparacionHoras(),true),traslado=horas(input.trasladoHoras(),false);
        exigir(input.modalidades()!=null&&input.modalidades().size()<=3&&input.modalidades().stream().allMatch(Objects::nonNull)&&new HashSet<>(input.modalidades()).size()==input.modalidades().size(),"Las modalidades no pueden repetirse ni quedar nulas.");
        exigir(input.horariosPorSucursal()!=null&&input.horariosPorSucursal().size()<=100,"Ingresá calendarios de sucursal válidos.");
        var zonas=new HashMap<UUID,String>();for(var h:borrador.entrega().horariosPorSucursal())zonas.put(h.sucursal(),h.zonaHoraria());
        var vistas=new HashSet<UUID>();var calendarios=new ArrayList<Calendario>();
        for(var horario:input.horariosPorSucursal()) {
            exigir(horario!=null&&horario.sucursal()!=null&&vistas.add(horario.sucursal()),"Una sucursal no puede aparecer más de una vez en el calendario.");
            validarDias(horario.dias());var sucursal=sucursal(horario.sucursal());
            var retiros=horario.franjasRetiro()==null?List.<PuntoEntregaController.Franja>of():horario.franjasRetiro();FranjasEntrega.validar(retiros);
            calendarios.add(new Calendario(sucursal.id(),zonas.getOrDefault(horario.sucursal(),sucursal.zona()),horario.dias(),retiros));
        }
        long id=id(codigo);
        jdbc.update("INSERT INTO lamontana.configuracion_entrega(id_configuracion_version,preparacion_horas,traslado_horas,id_sucursal_matriz,matriz_confirmada) VALUES (?,?,?,?,?) ON CONFLICT(id_configuracion_version) DO UPDATE SET preparacion_horas=excluded.preparacion_horas,traslado_horas=excluded.traslado_horas,id_sucursal_matriz=excluded.id_sucursal_matriz,matriz_confirmada=excluded.matriz_confirmada",id,preparacion,traslado,matriz,input.matrizConfirmada());
        jdbc.update("DELETE FROM lamontana.configuracion_modalidad_entrega WHERE id_configuracion_version=?",id);
        for(var modalidad:input.modalidades())jdbc.update("INSERT INTO lamontana.configuracion_modalidad_entrega(id_configuracion_version,modalidad) VALUES (?,?)",id,modalidad.name());
        jdbc.update("DELETE FROM lamontana.configuracion_horario_sucursal WHERE id_configuracion_version=?",id);
        for(var horario:calendarios) {
            jdbc.update("INSERT INTO lamontana.configuracion_horario_sucursal(id_configuracion_version,id_sucursal,zona_horaria) VALUES (?,?,?)",id,horario.sucursal(),horario.zona());
            for(var dia:horario.dias())jdbc.update("INSERT INTO lamontana.horario_sucursal(id_configuracion_version,id_sucursal,dia_semana,habilitado,hora_desde,hora_hasta) VALUES (?,?,?,?,?,?)",id,horario.sucursal(),dia.dia(),dia.habilitado(),hora(dia.apertura()),hora(dia.cierre()));
            for(var f:horario.franjasRetiro())jdbc.update("INSERT INTO lamontana.franja_entrega(id_configuracion_retiro,id_sucursal_retiro,dia_semana,hora_desde,hora_hasta,capacidad_pedidos,habilitada) VALUES (?,?,?,?,?,?,?)",id,horario.sucursal(),f.dia(),hora(f.apertura()),hora(f.cierre()),f.capacidadPedidos(),f.habilitada());
        }
        jdbc.update("UPDATE lamontana.configuracion_version SET version=version+1,fecha_actualizacion=clock_timestamp() WHERE id_configuracion_version=?",id);
        configuracion.registrar(input.operacion(),"GUARDAR_ENTREGA",id,actor,huella,"ENTREGA_CONFIGURADA",borrador.version()+1);
        jdbc.update("UPDATE lamontana.autorizacion_configuracion SET fecha_revocacion=clock_timestamp() WHERE id_configuracion_version=? AND fecha_consumo IS NULL AND fecha_revocacion IS NULL",id);
        return configuracion.cargar(codigo);
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Validacion validar(UUID codigo,String correo) {
        return evaluar(codigo,correo,false);
    }
    Validacion evaluar(UUID codigo,String correo,boolean programada){return evaluarEstado(codigo,correo,programada?"PROGRAMADA":"EN_PREPARACION");}
    Validacion evaluarVigente(UUID codigo,String correo){return evaluarEstado(codigo,correo,"ACTIVA");}
    Validacion evaluarHistorica(UUID codigo,String correo){return evaluarEstado(codigo,correo,"HISTORICA");}
    private Validacion evaluarEstado(UUID codigo,String correo,String estado){
        configuracion.propietario(correo);var original=configuracion.cargar(codigo);var b=estado.equals("HISTORICA")?original:new RedPuntosRepositorio(jdbc).aplicar(original);var e=b.entrega();var problemas=new ArrayList<Problema>();var avisos=new ArrayList<String>();
        if(!b.estado().equals(estado))problemas.add(new Problema("BORRADOR_NO_EDITABLE",null,"La configuración ya no está en preparación."));
        if(e.preparacionHoras()==null)problemas.add(new Problema("PREPARACION_PENDIENTE",null,"Definí el tiempo estimado de preparación."));
        if(e.modalidades().isEmpty())problemas.add(new Problema("SIN_MODALIDAD",null,"Elegí al menos una modalidad real de entrega."));
        if((e.modalidades().contains(Modalidad.RETIRO_PUNTO_ENTREGA)||e.modalidades().contains(Modalidad.ENVIO_DOMICILIO))&&e.trasladoHoras()==null)
            problemas.add(new Problema("TRASLADO_PENDIENTE",null,"Definí el tiempo adicional de traslado/envío, incluso si es cero."));
        var operativas=operativas(id(codigo));var opciones=opciones(e,operativas);
        boolean legado=e.casaMatriz()==null&&(estado.equals("ACTIVA")||estado.equals("HISTORICA"));
        if(!legado){
            if(e.casaMatriz()==null)problemas.add(new Problema("MATRIZ_PENDIENTE",null,"Seleccioná una sucursal activa como casa matriz de esta configuración."));
            else if(operativas.stream().noneMatch(s->s.codigo().equals(e.casaMatriz())))problemas.add(new Problema("MATRIZ_INACTIVA",e.casaMatriz(),"La casa matriz seleccionada no está activa. Elegí una ubicación válida."));
            if(!e.matrizConfirmada())problemas.add(new Problema("MATRIZ_SIN_CONFIRMAR",e.casaMatriz(),"Confirmá expresamente la casa matriz en Fase 5 para esta versión."));
        }else avisos.add("Versión anterior sin casa matriz explícita. Conserva el cálculo anterior; el próximo borrador debe elegirla y confirmarla.");
        if(e.trasladoHoras()==null&&e.casaMatriz()!=null&&e.horariosPorSucursal().stream().anyMatch(h->!h.sucursal().equals(e.casaMatriz())&&h.retiroUtilizable()))problemas.add(new Problema("TRASLADO_PENDIENTE",null,"Los retiros fuera de la casa matriz requieren indicar el traslado estimado, incluso si es cero."));
        boolean retiro=e.modalidades().contains(Modalidad.RETIRO_SUCURSAL),envio=e.modalidades().contains(Modalidad.ENVIO_DOMICILIO),cobertura=e.zonas().stream().anyMatch(ZonasRepositorio.Zona::utilizable);
        if(envio&&!cobertura){String motivo="El envío requiere una zona habilitada con cobertura territorial y al menos una franja habilitada de cupo positivo.";
            if(retiro||!opciones.isEmpty())avisos.add("No se ofrecerá envío a domicilio. "+motivo);else problemas.add(new Problema("COBERTURA_ENVIO_PENDIENTE",null,motivo));}
        if(e.modalidades().contains(Modalidad.RETIRO_PUNTO_ENTREGA)) {
            var origenes=new HashSet<UUID>();for(var sucursal:operativas)origenes.add(sucursal.codigo());
            boolean preparado=e.puntos().stream().flatMap(p->p.sucursales().stream()).anyMatch(r->r.habilitado()&&origenes.contains(r.sucursal())&&r.franjas().stream().anyMatch(f->f.habilitada()&&f.capacidadPedidos()>0));
            String motivo=!preparado?(e.puntos().isEmpty()?"Agregá un punto con origen, costo y franjas de cupo positivo.":"Falta una relación habilitada desde una sucursal operativa con una franja habilitada y cupo positivo.")
                :opciones.isEmpty()?"Habilitá temporalmente al menos un punto utilizable desde Disponibilidad de puntos.":null;
            if(motivo!=null){if(e.puntos().isEmpty()||retiro||(envio&&cobertura))avisos.add("No se ofrecerán puntos de entrega. "+motivo+" Las otras modalidades utilizables pueden seguir disponibles.");else problemas.add(new Problema(!preparado?"PUNTOS_PENDIENTES":"DISPONIBILIDAD_PUNTO_PENDIENTE",null,motivo));}

        }
        if(operativas.isEmpty())problemas.add(new Problema("SIN_SUCURSAL_OPERATIVA",null,"Creá al menos una sucursal activa si querés ofrecer atención o retiro en una ubicación física."));
        for(var sucursal:operativas){
            var horario=e.horariosPorSucursal().stream().filter(h->h.sucursal().equals(sucursal.codigo())).findFirst().orElse(null);
            boolean origenPunto=e.puntos().stream().flatMap(p->p.sucursales().stream()).anyMatch(r->r.habilitado()&&r.sucursal().equals(sucursal.codigo()));
            if(legado||sucursal.codigo().equals(e.casaMatriz())||origenPunto)problemas.addAll(problemasCalendario(horario,sucursal.codigo(),sucursal.nombre()));
            if(retiro&&horario!=null&&(legado||sucursal.codigo().equals(e.casaMatriz())||!horario.franjasRetiro().isEmpty())){
                if(!horario.retiroUtilizable())problemas.add(new Problema("RETIRO_SIN_FRANJAS_VALIDAS",sucursal.codigo(),"Configurá al menos una franja de retiro habilitada con cupo positivo en "+sucursal.nombre()+"."));
                if(horario.retirosFueraHorarioOperativo())avisos.add(sucursal.nombre()+": producción cerrada · retiros habilitados fuera del horario de producción. Se entregan pedidos listos y no se cuentan horas de preparación. Confirmá que haya personal para entregar.");
            }
        }
        return new Validacion(b.version(),problemas.isEmpty(),List.copyOf(problemas),List.copyOf(avisos),opciones);
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public EvaluadorCalendario.Simulacion simular(UUID codigo,SimularEntrega input,String correo) {
        return simular(codigo,input,correo,0);
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public EvaluadorCalendario.Simulacion simular(UUID codigo,SimularEntrega input,String correo,int minimoServiciosMinutos) {
        configuracion.propietario(correo);var b=configuracion.cargar(codigo);editable(b,input.version());
        return calcular(new RedPuntosRepositorio(jdbc).aplicar(b),input,minimoServiciosMinutos);
    }
    List<PuntoDisponible> puntosCotizacion(ConfiguracionService.Borrador b){
        var pausadas=new HashSet<UUID>();
        jdbc.query("SELECT s.codigo_publico FROM lamontana.disponibilidad_sucursal d JOIN lamontana.sucursal s USING(id_sucursal) WHERE d.estado='PAUSADA'",r->{pausadas.add(r.getObject(1,UUID.class));});
        return opciones(b.entrega(),operativas(id(b.codigoPublico()))).stream().filter(p->!pausadas.contains(p.sucursal())).toList();
    }
    EvaluadorCalendario.Simulacion calcular(ConfiguracionService.Borrador b,SimularEntrega input,int minimoServiciosMinutos){
        return calcular(b,input,minimoServiciosMinutos,false,null);
    }
    EvaluadorCalendario.Simulacion calcular(ConfiguracionService.Borrador b,SimularEntrega input,int minimoServiciosMinutos,boolean mostrador,UUID planta){
        var e=b.entrega();UUID codigo=b.codigoPublico();
        exigir(input.recibidoEn()!=null&&input.sucursal()!=null&&input.modalidad()!=null,"Completá sucursal, modalidad y fecha de recepción.");
        if(!e.modalidades().contains(input.modalidad()))throw conflicto("La modalidad ya no está habilitada en esta configuración.");
        exigir((input.modalidad()==Modalidad.RETIRO_PUNTO_ENTREGA)==(input.punto()!=null),"Elegí un punto sólo para la modalidad Puntos de entrega.");
        exigir((input.modalidad()==Modalidad.ENVIO_DOMICILIO)==(input.territorio()!=null),"Completá código postal, localidad y provincia sólo para envío a domicilio.");
        var sucursales=operativas(id(codigo));var operativa=sucursales.stream().filter(s->s.codigo().equals(input.sucursal())).findFirst();
        if(operativa.isEmpty())throw conflicto("La ubicación usada para calcular preparación y entrega debe ser una sucursal activa con calendario operativo.");
        boolean legado=e.casaMatriz()==null&&b.estado().equals("ACTIVA");
        if(!legado&&(e.casaMatriz()==null||!e.matrizConfirmada()))throw conflicto("Seleccioná y confirmá la casa matriz de este borrador antes de simular o aplicar sus plazos.");
        UUID matriz=e.casaMatriz();
        if(matriz!=null&&sucursales.stream().noneMatch(s->s.codigo().equals(matriz)))throw conflicto("La casa matriz debe permanecer activa.");
        boolean usaSucursalSeleccionada = legado || input.modalidad()==Modalidad.RETIRO_PUNTO_ENTREGA;
        UUID origenPredeterminado = usaSucursalSeleccionada ? input.sucursal() : matriz;
        UUID origen = planta != null ? planta : origenPredeterminado;
        if(b.estado().equals("ACTIVA")){
            DisponibilidadSucursalService.exigirAtencion(jdbc,origen);
            if(!origen.equals(input.sucursal()))DisponibilidadSucursalService.exigirAtencion(jdbc,input.sucursal());
        }
        if(sucursales.stream().noneMatch(s->s.codigo().equals(origen)))throw conflicto("La sucursal de producción debe permanecer activa.");
        var horario=e.horariosPorSucursal().stream().filter(h->h.sucursal().equals(origen)).findFirst().orElse(null);
        var horarioRetiro=e.horariosPorSucursal().stream().filter(h->h.sucursal().equals(input.sucursal())).findFirst().orElse(null);
        String nombreOrigen = origen.equals(matriz) ? "la casa matriz" : "la sucursal de producción";
        var errores=problemasCalendario(horario,origen,nombreOrigen);if(!errores.isEmpty())throw conflicto(errores.get(0).mensaje());
        boolean traslado=!mostrador&&CasaMatriz.requiereTraslado(origen,input.sucursal(),input.modalidad());
        if(e.preparacionHoras()==null||(traslado&&e.trasladoHoras()==null))throw conflicto("Completá y guardá los tiempos estimados de la modalidad antes de simular.");
        PuntoDisponible opcion=null;PuntosRepositorio.Punto punto=null;
        if(input.modalidad()==Modalidad.RETIRO_PUNTO_ENTREGA){
            punto=e.puntos().stream().filter(p->p.codigoPublico().equals(input.punto())).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"El punto no pertenece a esta configuración."));
            opcion=opciones(e,sucursales).stream().filter(p->p.punto().equals(input.punto())&&p.sucursal().equals(origen)).findFirst().orElseThrow(()->conflicto("El punto no está disponible desde esta sucursal. Revisá la ruta habilitada y las franjas con cupo."));
        }
        var resultado=evaluador.evaluar(b.version(),horario,e.preparacionHoras(),e.trasladoHoras(),input.modalidad()==Modalidad.RETIRO_SUCURSAL&&traslado?Modalidad.RETIRO_PUNTO_ENTREGA:input.modalidad(),input.recibidoEn(),minimoServiciosMinutos);
        if(input.modalidad()==Modalidad.ENVIO_DOMICILIO){
            var territorio=input.territorio().normalizado();
            var zona=e.zonas().stream().filter(ZonasRepositorio.Zona::utilizable).filter(z->z.territorios().contains(territorio)).findFirst().orElseThrow(()->conflicto("El domicilio no tiene una zona habilitada con esa combinación de código postal, localidad y provincia y una franja de cupo positivo."));
            var ventana=franjas.siguiente(resultado.llegadaEstimada(),zona.zonaHoraria(),zona.franjas(),EvaluadorCalendario.limite(input.recibidoEn(),horario.zonaHoraria()));
            var disponible=resultado.llegadaEstimada().isAfter(ventana.desde())?resultado.llegadaEstimada():ventana.desde();
            var destino=new EvaluadorCalendario.DestinoZona(zona.codigoPublico(),zona.nombre(),zona.zonaHoraria(),zona.costo(),territorio,ventana.fecha(),ventana.apertura(),ventana.cierre(),ventana.desde(),ventana.hasta(),ventana.cupoConfigurado());
            var notas=new ArrayList<>(resultado.advertencias());notas.add("La zona, su costo y el cupo por fecha/franja son globales, compartidos por todas las sucursales. La ventana es estimada, no una cita exacta.");notas.add("El cupo configurado no representa plazas libres ni crea una reserva. La disponibilidad definitiva se verifica al confirmar el pedido.");
            return new EvaluadorCalendario.Simulacion(resultado.version(),resultado.zonaHoraria(),resultado.recibidoEn(),resultado.inicioPreparacion(),resultado.finPreparacion(),resultado.llegadaEstimada(),disponible,resultado.enCola(),List.copyOf(notas),null,destino);
        }
        if(input.modalidad()==Modalidad.RETIRO_SUCURSAL){
            if(horarioRetiro==null||!horarioRetiro.retiroUtilizable())throw conflicto("La sucursal de retiro necesita al menos una franja habilitada con cupo positivo.");
            var llegada=traslado?resultado.llegadaEstimada():resultado.finPreparacion();
            var ventana=franjas.siguiente(llegada,horarioRetiro.zonaHoraria(),horarioRetiro.franjasRetiro(),EvaluadorCalendario.limite(input.recibidoEn(),horario.zonaHoraria()));
            var disponible=llegada.isAfter(ventana.desde())?llegada:ventana.desde();
            var destino=new EvaluadorCalendario.DestinoSucursal(input.sucursal(),operativa.get().nombre(),horarioRetiro.zonaHoraria(),ventana.fecha(),ventana.apertura(),ventana.cierre(),ventana.desde(),ventana.hasta(),ventana.cupoConfigurado());
            var notas=new ArrayList<>(resultado.advertencias());notas.add("Retiro en sucursal: la disponibilidad se ajusta a una franja habilitada. El cupo configurado cuenta pedidos completos y todavía no representa plazas libres ni una reserva.");
            if(traslado)notas.add("Retiro fuera de la casa matriz: se suma traslado estimado. El personal debe registrar salida y llegada reales, aunque se adelante al estimado.");
            if(horarioRetiro.retirosFueraHorarioOperativo())notas.add("Hay franjas de retiro fuera del horario de producción: solo se entregan pedidos listos y debe haber personal para entregar. Esas franjas no suman horas de preparación.");
            return new EvaluadorCalendario.Simulacion(resultado.version(),resultado.zonaHoraria(),resultado.recibidoEn(),resultado.inicioPreparacion(),resultado.finPreparacion(),traslado?resultado.llegadaEstimada():null,disponible,resultado.enCola(),List.copyOf(notas),null,null,destino);
        }
        var relacion=punto.sucursales().stream().filter(r->r.sucursal().equals(origen)).findFirst().orElseThrow();
        var ventana=franjas.siguiente(resultado.llegadaEstimada(),punto.zonaHoraria(),relacion.franjas(),EvaluadorCalendario.limite(input.recibidoEn(),horario.zonaHoraria()));
        var disponible=resultado.llegadaEstimada().isAfter(ventana.desde())?resultado.llegadaEstimada():ventana.desde();
        var destino=new EvaluadorCalendario.DestinoPunto(punto.codigoPublico(),punto.nombre(),punto.zonaHoraria(),relacion.costo(),opcion.versionDisponibilidad(),ventana.fecha(),ventana.apertura(),ventana.cierre(),ventana.desde(),ventana.hasta(),ventana.cupoConfigurado());
        var notas=new ArrayList<>(resultado.advertencias());notas.add("La llegada se ajusta a una franja del punto en su zona horaria. La ventana es estimada, no una cita exacta.");notas.add("El cupo indicado es el configurado para esa fecha y franja; no representa plazas libres ni crea una reserva. La disponibilidad definitiva se verifica al confirmar el pedido.");
        return new EvaluadorCalendario.Simulacion(resultado.version(),resultado.zonaHoraria(),resultado.recibidoEn(),resultado.inicioPreparacion(),resultado.finPreparacion(),resultado.llegadaEstimada(),disponible,resultado.enCola(),List.copyOf(notas),destino,null);
    }

    private List<PuntoDisponible> opciones(EntregaRepositorio.Entrega entrega,List<Sucursal> sucursales){
        if(!entrega.modalidades().contains(Modalidad.RETIRO_PUNTO_ENTREGA))return List.of();
        var habilitados=new HashMap<UUID,Long>();jdbc.query("SELECT p.codigo_publico,d.version FROM lamontana.disponibilidad_punto_entrega d JOIN lamontana.punto_entrega p USING(id_punto_entrega) WHERE d.estado='HABILITADO'",rs->{habilitados.put(rs.getObject(1,UUID.class),rs.getLong(2));});
        var origenes=new HashSet<UUID>();for(var sucursal:sucursales)origenes.add(sucursal.codigo());var opciones=new ArrayList<PuntoDisponible>();
        for(var p:entrega.puntos())if(habilitados.containsKey(p.codigoPublico()))for(var r:p.sucursales())if(r.habilitado()&&origenes.contains(r.sucursal())&&r.franjas().stream().anyMatch(f->f.habilitada()&&f.capacidadPedidos()>0))
            opciones.add(new PuntoDisponible(p.codigoPublico(),r.sucursal(),r.prioridad(),p.nombre(),p.zonaHoraria(),r.costo(),habilitados.get(p.codigoPublico())));
        return opciones.stream().sorted(Comparator.comparing(PuntoDisponible::punto).thenComparingInt(PuntoDisponible::prioridad).thenComparing(PuntoDisponible::sucursal)).toList();
    }

    private List<Problema> problemasCalendario(EntregaRepositorio.Horario horario,UUID codigo,String nombre) {
        if(horario==null)return List.of(new Problema("HORARIO_PENDIENTE",codigo,"Configurá el calendario de "+nombre+"."));
        var problemas=new ArrayList<Problema>();
        if(horario.dias().size()!=7||horario.dias().stream().anyMatch(d->d.habilitado()==null||Boolean.TRUE.equals(d.habilitado())&&(d.apertura()==null||d.cierre()==null)))
            problemas.add(new Problema("HORARIO_INCOMPLETO",codigo,"Completá los siete días y las horas de apertura y cierre de "+nombre+"."));
        if(horario.dias().stream().noneMatch(d->Boolean.TRUE.equals(d.habilitado())&&d.apertura()!=null&&d.cierre()!=null))
            problemas.add(new Problema("SIN_DIA_OPERATIVO",codigo,nombre+" necesita al menos un día abierto con horario completo."));
        return problemas;
    }
    private List<Sucursal> operativas(long config){return jdbc.query("SELECT s.id_sucursal,s.codigo_publico,s.nombre,s.zona_horaria FROM lamontana.sucursal s WHERE s.estado='ACTIVA' ORDER BY s.codigo",(rs,row)->new Sucursal(rs.getLong("id_sucursal"),rs.getObject("codigo_publico",UUID.class),rs.getString("nombre"),rs.getString("zona_horaria")));}
    private Sucursal sucursal(UUID codigo){var r=jdbc.query("SELECT id_sucursal,codigo_publico,nombre,zona_horaria FROM lamontana.sucursal WHERE codigo_publico=? FOR SHARE",(rs,row)->new Sucursal(rs.getLong(1),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4)),codigo);if(r.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La sucursal del calendario no existe.");return r.get(0);}
    private long id(UUID codigo){return jdbc.queryForObject("SELECT id_configuracion_version FROM lamontana.configuracion_version WHERE codigo_publico=?",Long.class,codigo);}
    private void editable(ConfiguracionService.Borrador b,Long version){if(!b.estado().equals("EN_PREPARACION")||version==null||b.version()!=version)throw conflicto("El borrador cambió o ya no se puede editar. Consultá su versión actual.");if(b.modelo()==null)throw conflicto("Seleccioná primero el modelo operativo.");}
    private BigDecimal horas(String texto,boolean preparacion){if(texto==null)return null;exigir(texto.matches("[0-9]{1,5}(\\.[0-9]{1,2})?"),"Ingresá horas con hasta dos decimales, sin exponentes ni separadores.");var valor=new BigDecimal(texto);exigir((preparacion?valor.signum()>0:valor.signum()>=0)&&valor.compareTo(BigDecimal.valueOf(10000))<=0,"La preparación debe ser positiva y el traslado puede ser cero; el límite técnico es 10000 horas.");return valor;}
    private void validarDias(List<Dia> dias) {
        exigir(dias!=null&&dias.size()<=7,"El calendario tiene como máximo siete días.");var vistos=new HashSet<Integer>();
        for(var dia:dias){exigir(dia!=null&&dia.dia()!=null&&dia.dia()>=1&&dia.dia()<=7&&vistos.add(dia.dia()),"Los días deben ser únicos, de lunes (1) a domingo (7).");
            exigir(Boolean.TRUE.equals(dia.habilitado())||dia.apertura()==null&&dia.cierre()==null,"Un día cerrado o sin decidir debe conservar las horas vacías.");
            Time apertura=hora(dia.apertura()),cierre=hora(dia.cierre());if(apertura!=null&&cierre!=null)exigir(apertura.before(cierre),"La apertura debe ser anterior al cierre dentro del mismo día.");}
    }
    private Time hora(String texto){if(texto==null)return null;exigir(texto.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"),"Usá horas locales en formato HH:mm, sin segundos.");return Time.valueOf(LocalTime.parse(texto));}
    private void exigir(boolean condicion,String mensaje){if(!condicion)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,mensaje);}
    private ResponseStatusException conflicto(String mensaje){return new ResponseStatusException(HttpStatus.CONFLICT,mensaje);}
}
