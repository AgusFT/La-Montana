//#region ENCABEZADO · GuiaInstalacion.java
/*
 * ========================================================================
 * FUNCIÓN: Construye el recorrido inicial en orden a partir de mínimos guardados
 * y comprobados. Una configuración activa libera la navegación posterior.
 * CONSTRUCTOR: GuiaInstalacion(), privado (utilidad sin instancias).
 * MÉTODOS: crear(...) calcula etapas, disponibilidad y fase operativa accesible.
 * TIPOS: GuiaInstalacion, Etapa, Estado (records de sólo lectura).
 * ========================================================================
 */
//#endregion
package ar.com.lamontana.configuracion;

import java.util.ArrayList;
import java.util.List;

public final class GuiaInstalacion {
    private GuiaInstalacion() {}
    public record Etapa(String codigo,String titulo,String detalle,boolean completa,boolean habilitada,String enlace) {}
    public record Estado(boolean primeraInstalacion,int faseDisponible,Long versionBorrador,List<Etapa> etapas,List<String> pendientesFase) {}

    public static Estado crear(boolean activa,boolean correo,boolean correoGestionado,boolean correoConfigurado,boolean sucursal,boolean papeles,boolean servicios,boolean precios,
                               boolean borrador,boolean modelo,boolean pagos,boolean recursos,boolean entrega,
                               Long version,List<String> pendientes) {
        String[] codigos={"propietario","correo","sucursal","papeles","servicios","precios","modelo","pagos","recursos","entrega","activacion"};
        String[] titulos={"Cuenta propietaria creada","Configurar y comprobar el correo","Crear la sucursal","Elegir los papeles","Crear los servicios","Guardar las tarifas",
                "Definir el modelo operativo","Definir pagos y condiciones","Registrar impresoras y capacidades","Definir preparación y entrega","Revisar y activar"};
        String[] detalles={
                "Ya ingresaste con la cuenta propietaria. Desde aquí vas a preparar los datos que necesita tu imprenta para aceptar pedidos.",
                correoGestionado?correoConfigurado?"El correo ya está aplicado. En Comprobar correo enviá una prueba, abrí el mensaje en el buzón correspondiente y confirmá su código para completar este paso.":"En Configuración elegí correo real o buzón local Mailpit, aplicá los cambios y enviá una prueba. Abrí el mensaje y confirmá su código para guardar la comprobación.":"El correo de este despliegue se administra fuera de la herramienta de Windows. Su responsable debe comprobar el envío y la recepción con el proveedor configurado.",
                "Creá una sucursal activa: indicá nombre, dirección, provincia y al menos un día con horario de apertura y cierre. Será la sede de tus impresoras y del retiro presencial.",
                "En Catálogo base, Papeles, habilitá al menos una variante de papel que puedas ofrecer. Después podrás cargar el stock de cada impresora por separado.",
                "En Catálogo base, Servicios, creá y dejá activo al menos un servicio que vas a vender; por ejemplo, impresión de documentos.",
                "En Tarifas, habilitá los servicios ofrecidos y completá los precios de impresión. Publicá la revisión comercial: dejarla en borrador no completa este paso.",
                "Creá un borrador operativo y guardá cómo vas a aprobar y recibir los pedidos. Este borrador se revisa antes de activar la imprenta.",
                "Elegí los medios de pago, las reglas de seña y la vigencia de los pedidos; luego guardá Pagos y reglas. En una instalación de prueba mantené Mercado Pago desactivado.",
                "Registrá los equipos de cada sucursal, sus formatos y capacidades, y guardá la asignación manual. Deben poder cubrir los servicios y papeles ofrecidos. Para enviar a una impresora física, además instalá su controlador y asociá su cola de Windows.",
                "Guardá los días y horarios de producción, tiempos de preparación y modalidades de entrega. Completá las franjas y destinos que requiera cada modalidad elegida.",
                "Ejecutá la revisión integral, corregí los bloqueos y autorizá la activación inmediata. Una versión guardada o programada para más adelante todavía no permite operar ahora."
        };
        String[] enlaces={"/cuenta/seguridad","/administracion/configuracion#"+(correoConfigurado?"instalacion-prueba":"instalacion-correo"),"/administracion/sucursales",
                "/administracion/catalogo?bloque=papeles#catalogo-base","/administracion/catalogo?bloque=servicios#catalogo-base",
                "/administracion/catalogo#revision-comercial","/administracion/configuracion?fase="+(borrador?2:1)+"#configuracion-operativa",
                "/administracion/configuracion?fase=3#configuracion-operativa","/administracion/configuracion?fase=4#configuracion-operativa",
                "/administracion/configuracion?fase=5#configuracion-operativa","/administracion/configuracion?fase=6#configuracion-operativa"};
        boolean[] minimos={true,correo||!correoGestionado,sucursal,papeles,servicios,precios,borrador&&modelo,pagos,recursos,entrega,activa};
        var etapas=new ArrayList<Etapa>();boolean anteriores=true;
        for(int i=0;i<codigos.length;i++) {
            boolean completa=minimos[i];
            etapas.add(new Etapa(codigos[i],titulos[i],detalles[i],completa,activa||completa||anteriores,enlaces[i]));
            anteriores=anteriores&&completa;
        }
        int fase=activa?8:!papeles||!servicios||!precios||!borrador?1:!modelo?2:!pagos?3:!recursos?4:!entrega?5:6;
        return new Estado(!activa,fase,version,List.copyOf(etapas),List.copyOf(pendientes));
    }
}
