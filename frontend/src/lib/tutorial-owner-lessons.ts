// Cada bloque termina con una operación observable. Los ejemplos sueltos reconstruyen
// los requisitos anteriores a partir de estas mismas decisiones de la imprenta ficticia.
export type OwnerField = {
  key: string;
  label: string;
  help: string;
  answer: string;
  options?: readonly string[];
  anyOption?: boolean;
  check?: boolean;
};
type Group = {key: string; title: string; intro: string; fields: OwnerField[]; action: string; result: string};
type Chapter = {id: string; title: string; path: string; intro: string; groups: Group[]};

function choice(key: string, label: string, help: string, answer: string, ...other: string[]): OwnerField {
  return {key, label, help, answer, options: [...other.slice(0, 1), answer, ...other.slice(1)]};
}
function sample(key: string, label: string, help: string, answer: string): OwnerField {
  return {key, label, help, answer};
}
function check(key: string, label: string, help: string): OwnerField {
  return {key, label, help, answer: "si", check: true};
}

const branch = "Taller Sur";
export const ownerInstallationGuide = [
  {id:"configuracion-local",title:"Entrar a Configuración desde la PC instalada",
    explanation:"Reconocé **Esta instalación**: reúne los ajustes que antes buscabas en Mantenimiento. Solo el propietario puede cambiarlos, confirmando el acceso en Windows.",
    steps:["Abrí Administración › Configuración › Esta instalación. Está disponible aunque todavía no hayas completado las fases de Funcionamiento de la imprenta.",
      "Elegí Confirmar edición desde esta PC y luego Continuar en Windows. Permití abrir la herramienta local y confirmá la solicitud en Windows desde la PC que ejecuta La Montaña.",
      "La confirmación permite editar desde esta sesión del propietario en la PC instalada, sin un plazo de minutos. Los valores aplicados permanecen después de reiniciar Windows, La Montaña o cerrar sesión. Volver a usar lo guardado no vuelve a solicitar autorización de Windows."]},
  {id:"correo",title:"Elegir cómo enviar el correo",
    explanation:"En **Correo**, Standard ofrece correo real o un buzón local de pruebas. Elegí el modo según el destino que deben tener los mensajes.",
    steps:["Sin configurar: La Montaña todavía no envía mensajes. Correo real: completá servidor y puerto SMTP, cifrado, remitente, usuario y contraseña con los datos de tu proveedor.",
      "Una contraseña vacía conserva la guardada si mantenés el mismo usuario. Confirmá con tu proveedor si usa 587 con STARTTLS o 465 con TLS.",
      "Buzón local de pruebas: los mensajes quedan en esta PC y no llegan a destinatarios reales. El buzón arranca con La Montaña, conserva sus mensajes al reiniciar y muestra el aviso de pruebas. También está disponible en Standard.",
      "Para guardar, elegí Aplicar correo y red en Windows y confirmá allí. La Montaña se reinicia: guardá antes el trabajo pendiente. El tutorial solo explica el recorrido; no cambia tu instalación."]},
  {id:"correo-prueba",title:"Comprobar que llegó el mensaje",
    explanation:"Guardar los datos no demuestra que el correo funciona. Usá **Comprobar el correo guardado** y confirmá el código recibido.",
    steps:["Después de aplicar los cambios, escribí una dirección que puedas consultar y elegí Enviar código.",
      "En Correo real, revisá esa casilla. En Buzón local de pruebas, elegí Abrir buzón local en esta PC: el mensaje no se envía a Internet.",
      "Copiá el código en Código recibido y elegí Confirmar recepción dentro de los 15 minutos. Ese plazo corresponde solo al código. La recepción confirmada queda guardada para los parámetros del correo y no se pierde al reiniciar ni cerrar sesión. Repetí la comprobación si cambiás esos parámetros; cambiar solo la publicación web no la invalida."]},
  {id:"red",title:"Cambiar la dirección y comprobar la publicación",
    explanation:"En **Red y publicación**, distinguí el acceso de esta PC, la red de la imprenta y la dirección pública HTTPS. Un cambio puede desconectar el navegador.",
    steps:["Conservá 127.0.0.1 para trabajar solo en esta PC. Para la red de la imprenta, usá una IPv4 asignada al equipo y prepará las reglas de red correspondientes.",
      "El primer puerto TCP reserva siete puertos consecutivos. Para publicar, elegí un dominio atendido por La Montaña o un origen HTTPS de proxy externo/Funnel, dejando vacío el otro. DNS y túnel se preparan por separado.",
      "Revisá y aplicá en Windows. Esperá el reinicio y abrí la dirección indicada en esa ventana si la anterior deja de responder. Si falla el arranque, se intenta recuperar la configuración anterior.",
      "En Estado, Comprobar HTTPS desde esta PC verifica la respuesta local. Comprobá también desde otra red antes de ofrecer la dirección a clientes."]},
  {id:"impresoras-windows",title:"Agregar la impresora y su controlador",
    explanation:"En **Impresoras**, primero prepará la impresora en Windows y después vinculala con el equipo de la sucursal. El controlador permite que Windows se comunique con ella.",
    steps:["Conectá el equipo por USB o a la red. Elegí Agregar o preparar impresora en Windows y Continuar en Windows. Seguí el asistente; puede pedir permisos de administrador o el controlador compatible del fabricante.",
      "Volvé a La Montaña y elegí Consultar impresoras instaladas para comprobar que aparece la cola. Agregarla no imprime una prueba ni cambia la predeterminada.",
      "En Asociar impresora y gestionar papel › Envío a impresoras de esta instalación, vinculá cada equipo de la sucursal con una cola distinta y habilitá su asociación. Requiere Gestión de impresoras y respeta la sucursal asignada.",
      "Las capacidades y el papel del equipo se registran en La Montaña; instalar un controlador no crea ese inventario. Revisá ambos antes de preparar un pedido."]},
  {id:"recuperacion",title:"Recuperar la aplicación y guardar respaldos",
    explanation:"Si La Montaña no abre, **Mantenimiento** sigue disponible desde Inicio de Windows. También conserva las tareas de respaldo y restauración.",
    steps:["Abrí Inicio › La Montaña - Standard › Mantenimiento y elegí Iniciar o recuperar La Montaña. Consultá el resultado y la dirección de acceso.",
      "Para respaldar, restaurar o desinstalar, usá Mantenimiento y revisá sus confirmaciones. Restaurar reemplaza los datos de la instalación por los de la copia elegida.",
      "Después de restaurar, revisá los trabajos pendientes y volvé a habilitar las asociaciones de impresoras. Los envíos históricos no se reanudan solos. Mercado Pago queda pendiente de activación; en entornos de prueba mantenelo desactivado."]},
];
export const ownerChapters: Chapter[] = [
  {id: "inicio", title: "Conocer el tablero y Configuración", path: "Administración › Dashboard administrativo",
    intro: "Ya tenés tu cuenta de propietario, creada durante la instalación. Conservá su comprobante privado de primer acceso. El mapa real empieza con la cuenta propietaria (paso 0) y el correo guardado y comprobado (paso 1). Solo muestra el siguiente paso pendiente; la flecha despliega la secuencia completa. En este ejercicio damos por preparados esos dos pasos y empezamos con la sucursal (paso 2). Este recorrido no modifica el correo, la red ni las impresoras reales.",
    groups: [{key:"inicioVisto", title:"¿Por dónde empezarías?", intro:"Las bandejas cuentan pedidos. El mapa real comprueba el avance guardado antes de abrir el siguiente destino. En esta simulación el correo ya está comprobado. Buscá el paso que registra el lugar de retiro.",
      fields:[choice("inicioDestino","Primer destino","Elegí la sección que guarda la ubicación y los días de atención.","Sucursales","Pendientes de revisión","Página de la imprenta")],
      action:"Abrir sección elegida", result:"Abriste Sucursales. Todavía no hay sucursales registradas. Ahora vas a crear la primera con los datos del ejercicio."}]},
  {id:"sucursal",title:"Preparar sucursal para atención o retiro",path:"Administración › Sucursales › Nueva sucursal",
    intro:"La imprenta de práctica todavía no tiene sucursales. Usá la ficha de la sucursal ficticia Taller Sur para aprender qué dato identifica la sede, dónde aparecerá su dirección y en qué horario atenderá a tus clientes.",
    groups:[{key:"sucursalDatos",title:"Ubicación y contacto",intro:"Escribí los datos de ejemplo indicados debajo de cada campo. El código queda fijo después del alta. La dirección permite identificar el lugar de retiro.",
      fields:[sample("sucCodigo","Código","Identificador interno de ejemplo.","SUR-01"),sample("sucNombre","Nombre","Nombre que reconocerá quien elija retirar en la sucursal.",branch),
        sample("sucCalle","Calle","Dirección ficticia del local.","Olmo"),sample("sucNumero","Número","Altura del domicilio de práctica.","120"),
        choice("sucProvincia","Provincia","La provincia de esta sede determina el huso horario.","Buenos Aires","Córdoba"),
        sample("sucLocalidad","Localidad","Localidad de la sucursal.","La Plata"),sample("sucCp","Código postal","Código postal del domicilio de práctica.","1900")],
      action:"Revisar ubicación", result:"SUR-01 · Taller Sur · Olmo 120, La Plata, Buenos Aires (1900). Zona horaria automática de la sucursal: UTC−03:00."},
      {key:"sucursalCreada",title:"Días y horario de atención",intro:"El local abre los lunes a las 09:00 y atiende hasta las 17:00. Corregí la propuesta de cierre de las 08:00. Configuración podrá copiar este horario cuando prepares el retiro.",
        fields:[check("sucLunes","Abierto el lunes","Habilitá al menos un día de atención."),
          choice("sucDesde","Desde el lunes","Elegí la apertura prevista por la imprenta.","09:00","10:00"),
          choice("sucHasta","Hasta el lunes","El cierre debe ser posterior a las 09:00. La imprenta cierra a las 17:00.","17:00","08:00"),
          check("sucPropuesta","Proponer esta sucursal como casa matriz","La elección definitiva se confirma en la fase de horarios y entrega.")],
        action:"Crear sucursal",result:"Sucursal guardada. Taller Sur figura como sede activa, con atención los lunes de 09:00 a 17:00. El mapa de preparación ya registra este paso."}]},
  {id:"papeles",title:"Elegir papeles",path:"Administración › Servicios y precios › Catálogo base › Papeles",
    intro:"Una tarifa necesita una variante de papel concreta. Para tus fotocopias vas a habilitar papel A4 de 80 g/m².",
    groups:[{key:"papelActivo",title:"Papeles de la imprenta",intro:"Elegí el tamaño y el gramaje que la imprenta tiene disponibles.",
      fields:[choice("papelTam","Tamaño de hoja","La muestra usa formato A4.","A4","A3"),choice("papelPeso","Gramaje","Elegí el papel estándar de 80 gramos por metro cuadrado.","80 g/m²","120 g/m²")],action:"Habilitar variante de papel",result:"A4 · 80 g/m² está activo. Ahora puede seleccionarse al crear la tarifa y al declarar capacidades de una impresora."}]},
  {id:"servicios",title:"Crear al menos un servicio base",path:"Administración › Servicios y precios › Catálogo base › Servicios",
    intro:"El papel describe el material. El servicio indica qué trabajo puede pedir el cliente. Definí el trabajo principal que vas a cotizar.",
    groups:[{key:"servicioCreado",title:"Nuevo servicio",intro:"Para sacar copias se usa un servicio de impresión. El color y las caras se eligen en sus tarifas.",
      fields:[sample("servNombre","Nombre del servicio","Nombre del servicio de práctica.","Impresión"),
        choice("servTipo","Tipo de trabajo","Seleccioná el tipo que admite las tarifas por papel y caras.","Impresión","Terminación")],
      action:"Crear servicio",result:"Impresión aparece en el catálogo base. El próximo paso le dará un precio vigente para la variante A4."}]},
  {id:"precios",title:"Guardar tarifas y servicios",path:"Administración › Servicios y precios › Tarifas de impresión",
    intro:"Vas a poner precio a una carilla A4 a simple faz. La cobertura indica qué variantes puede cotizar el sistema.",
    groups:[{key:"precioAplicado",title:"Tarifa de impresión",intro:"Aplicá la tarifa al borrador comercial que estás preparando.",
      fields:[choice("precioModo","Tipo de impresión","Las copias del ejemplo son monocromáticas.","Blanco y negro","Color"),
        choice("precioPapel","Papel y variante","Seleccioná el papel que habilitaste en el catálogo.","A4 · 80 g/m²","A3 · 120 g/m²"),
        sample("precioBase","Simple faz · ARS por carilla","Importe de la tarifa base del ejemplo.","10"),
        choice("precioDoble","Regla de doble faz","En esta imprenta se cobra cada cara impresa.","Cobrar por cara","Precio fijo por hoja")],
      action:"Aplicar tarifa al borrador",result:"El borrador cubre A4 · 80 g/m² en B/N. Una carilla simple cuesta $10 ARS. Falta hacer vigente esta configuración para usarla al cotizar."},
      {key:"precioVigente",title:"Revisión comercial",intro:"Revisá la cobertura del borrador y habilitá el servicio en tu oferta.",
        fields:[check("ofertaImpresion","Habilitar Impresión con la tarifa A4","Guardá la oferta para que las nuevas cotizaciones usen este precio.")],
        action:"Guardar nueva configuración",result:"Ya hay una tarifa comercial vigente de $10 ARS por carilla. El siguiente borrador define cómo se reciben y producen los pedidos."}]},
  {id:"modelo",title:"Guardar modelo operativo",path:"Administración › Configuración › Fases 1 y 2",
    intro:"La configuración operativa gobierna la aprobación, el pago y la entrega. El primer borrador empieza con el modelo que usarás para revisar los pedidos.",
    groups:[{key:"modeloAbierto",title:"Crear el primer borrador",intro:"Tu tarifa comercial ya está vigente. Abrí una versión de trabajo para las reglas de la imprenta.",fields:[],action:"Crear borrador inicial",result:"Borrador operativo 1 abierto. Se pueden guardar las fases antes de activar sus reglas."},
      {key:"modeloGuardado",title:"Modelo operativo y aprobación",intro:"La imprenta quiere que una persona revise el PDF antes de aprobarlo.",
        fields:[choice("modeloHumano","Modelo de aprobación","Elegí revisión humana para el caso de la imprenta.","Revisión humana","Aprobación automática"),
          choice("modeloBandeja","¿Dónde aparece el pedido al confirmarlo?","Hasta que alguien revise el archivo, el pedido espera revisión.","Pendientes de revisión","En producción")],
        action:"Guardar modelo operativo",result:"El borrador usa revisión humana. El primer pedido confirmado ingresará en Pendientes de revisión."}]},
  {id:"pagos",title:"Guardar pagos y reglas",path:"Administración › Configuración › Fase 3 · Pagos y reglas",
    intro:"La imprenta admite una transferencia de muestra y solicita el 20 % como seña. En un pedido de $10 ARS eso representa $2 de seña y $8 pendientes.",
    groups:[{key:"pagosGuardados",title:"Cobro y condiciones de aprobación",intro:"Configurá el medio de pago y comprobá qué importes tendrá que ver el cliente.",
      fields:[choice("pagoMedio","Medio habilitado","Seleccioná el medio que usará el cliente en este ejemplo.","Transferencia","Efectivo"),
        sample("pagoInstr","Instrucciones de transferencia","En la práctica se usan instrucciones ficticias.","ALIAS.TALLER.EJEMPLO"),
        choice("pagoSena","Seña requerida","El anticipo del ejemplo equivale a una quinta parte del precio.","20 %","Pago previo total"),
        choice("pagoSaldo","Saldo para un pedido de $10 ARS","Descontá la seña de $2 del importe total.","$8 ARS","$2 ARS","$10 ARS")],
      action:"Guardar pagos y reglas",result:"El cliente verá $2 ARS de seña y $8 ARS de saldo. Una transferencia informada requiere verificación. El pedido conserva la revisión humana que elegiste."}]},
  {id:"recursos",title:"Configurar las impresoras de cada sucursal",path:"Administración › Configuración › Fase 4 · Recursos",
    intro:"El propietario puede operar sin crear empleados. Designar encargados desde Usuarios es opcional para delegar el trabajo; no bloquea la activación. Cada impresora operativa se asigna a una sucursal activa. Esta fase registra sus capacidades; para enviar trabajos también necesitás prepararla en Configuración › Esta instalación › Impresoras y asociarla a una cola. Al preparar producción, el personal elige entre los equipos compatibles de la planta asignada.",
    groups:[{key:"equipoGuardado",title:"Capacidades y asignación",intro:"En esta práctica, el equipo se registra en Taller Sur. Si solo admite A5, quedará sin cubrir el A4 del catálogo.",
      fields:[sample("equipoNombre","Nombre de la impresora","Nombre interno del equipo de práctica.","Laser Sur"),choice("equipoPapel","Papel admitido por el equipo","La tarifa vigente es de A4 a simple faz.","A4 · B/N","A5 · B/N"),
        check("equipoAsignacion","Confirmar asignación manual","Al producir en Taller Sur, el personal seleccionará una impresora compatible de esa sucursal.")],action:"Guardar recursos",result:"Laser Sur puede producir las copias A4 en blanco y negro. La asignación manual está confirmada para el borrador."}]},
  {id:"entrega",title:"Completar horarios y entrega",path:"Administración › Configuración › Fase 5 · Horarios y entrega",
    intro:"Cada planta usa su propio calendario de preparación. La franja de retiro indica cuándo se entrega un pedido listo. El cupo indica cuántos pedidos completos admite esa franja.",
    groups:[{key:"matrizLista",title:"Casa matriz y calendario",intro:"Recuperá el horario de atención que cargaste al crear la sucursal y usalo como calendario de preparación del ejemplo.",
      fields:[choice("matrizSede","Casa matriz","Elegí la sede activa que propusiste en su ficha.",branch,"Sin confirmar"),check("matrizHorario","Copiar lunes de 09:00 a 17:00","Esta ventana cuenta horas disponibles para preparar la impresión.")],
      action:"Confirmar casa matriz y calendario",result:"Taller Sur es la matriz del borrador y prepara trabajos los lunes de 09:00 a 17:00."},
      {key:"entregaLista",title:"Retiro en sucursal",intro:"Configurá la ventana que verá el cliente al preparar su pedido.",
        fields:[check("retiroActivo","Habilitar retiro en Taller Sur","Ofrece el local como destino de pedidos listos."),choice("retiroFranja","Franja de retiro","En el caso de práctica hay personal para entregar el lunes de 15:00 a 17:00.","Lunes de 15:00 a 17:00","Lunes de 07:00 a 08:00"),sample("retiroCupo","Cupo de pedidos","Cantidad de pedidos que podrán reservar esta franja.","3")],
        action:"Guardar horarios y entrega",result:"El retiro ofrece tres plazas el lunes de 15:00 a 17:00. La plaza se reserva al crear el pedido."}]},
  {id:"activacion",title:"Revisar y activar",path:"Administración › Configuración › Revisión integral y activación",
    intro:"En este ejercicio el equipo Laser Sur quedó fuera de servicio después de guardar los recursos. La revisión detectó que el servicio A4 perdió su única impresora compatible.",
    groups:[{key:"conflictoUbicado",title:"Revisión integral · 1 bloqueo",intro:"Buscá la fase que permite recuperar la capacidad de impresión.",
      fields:[choice("bloqueoDestino","Ir a la fase que requiere corrección","El papel y la tarifa están vigentes. El problema está en el equipo.","Recursos e impresoras","Servicios y precios","Pagos y reglas")],
      action:"Ir al campo indicado",result:"Fase 4 · Recursos. Laser Sur figura fuera de servicio. En esta práctica el técnico ya la revisó y autorizó que vuelva a operar."},
      {key:"conflictoResuelto",title:"Corregir el recurso",intro:"Volvé a habilitar Laser Sur y repetí la revisión.",
        fields:[check("bloqueoEquipo","Habilitar Laser Sur","Verificá que siga admitiendo el A4 B/N del catálogo.")],action:"Guardar y volver a revisar",result:"Revisión actualizada. Bloqueos: 0. Advertencia: sólo hay una impresora compatible con A4."},
      {key:"versionActiva",title:"Activación de la versión",intro:"Leé la advertencia y elegí cuándo entra en vigor la versión. En la imprenta real esta operación pide tu contraseña y un código por correo. Aquí la autorización es ficticia.",
        fields:[check("avisoLeido","Revisé la advertencia de equipo único","Una eventual falla de ese equipo podría detener la producción A4."),choice("momento","Momento de activación","El ejercicio necesita comenzar a cotizar con estas reglas.","Activar ahora","Programar para más adelante"),check("autorizar","Confirmar con autorización de práctica","Este control representa la comprobación de identidad del propietario.")],
        action:"Activar versión de práctica",result:"Historial de Configuración · Versión 1 activa. Ya podés ensayar la primera cotización con las reglas y el precio que acabás de configurar."}]},
  {id:"cotizacion",title:"Comprobar la primera cotización",path:"Configuración › Historial y vista de cliente de práctica",
    intro:"La versión operativa 1 está activa. Comprobá qué puede elegir ahora el cliente con un PDF de una carilla y la configuración que armaste.",
    groups:[{key:"cotizacionLista",title:"Cotización del PDF de muestra",intro:"Revisá la carilla A4 y elegí el trabajo, el importe y el destino que deberían ofrecerse.",
      fields:[choice("cotiPapel","Papel disponible","Buscá la variante de tu tarifa.","A4 · 80 g/m²","A4 · 120 g/m²"),
        choice("cotiPrecio","Precio de una copia simple faz","Una carilla usa una unidad de tu tarifa B/N.","$10 ARS","$20 ARS"),choice("cotiRetiro","Retiro ofrecido","Elegí la franja de la imprenta que configuraste.","Taller Sur · lunes de 15:00 a 17:00","Taller Sur · lunes de 07:00 a 08:00")],
      action:"Comprobar cotización",result:"Cotización de muestra disponible. A4 · 80 g/m², una carilla B/N, $10 ARS y retiro en Taller Sur. La consulta aún deja las tres plazas libres."}]},
  {id:"tablero",title:"Leer los pedidos del tablero",path:"Administración › Dashboard administrativo › Todos los pedidos de la imprenta",
    intro:"Un cliente ficticio confirmó la primera cotización. Identificá qué necesita atención y qué información está pendiente de actualizar.",
    groups:[{key:"pedidoEncontrado",title:"Localizar el pedido",intro:"En «Pendientes de revisión» hay un pedido. Abrí esa bandeja con «Ver todos» y localizalo por su identificador.",
      fields:[check("pedidoBandeja","Ver todos","Abrí la bandeja Pendientes de revisión."),choice("pedidoId","Pedido pendiente","Elegí el número que muestra la bandeja de revisión.","PED-24","PED-42")],action:"Abrir detalle del pedido",result:"PED-24 · Pendiente de revisión. El total de $10 ARS es el valor del trabajo. El detalle de pagos permite comprobar si se acreditó su seña."},
      {key:"tableroLeido",title:"Interpretar los indicadores",intro:"Un cero indica que esa bandeja está vacía. Un guion indica que la consulta de ese estado aún no pudo completarse.",
        fields:[choice("tableroActualizar","¿Qué hacés si aparece «—» en Entregas pendientes?","Podés volver a consultar esa información.","Actualizar resumen","Dar por hecho que hay cero entregas"),choice("tableroPago","¿Dónde verificás el importe acreditado?","El total de la bandeja expresa el valor del trabajo.","Detalle de pagos del pedido","Total de la bandeja")],
        action:"Actualizar resumen y comprobar",result:"Entregas pendientes: 0. En el detalle del pedido figuran $10 ARS de trabajo y $0 acreditados. El cobro puede verificarse también en Caja cuando se registre."}]},
  {id:"empleados",title:"Asignar sucursal y permisos al personal",path:"Administración › Usuarios · Complemento opcional",
    intro:"Para dar de alta a una persona de tu imprenta, abrí Administración → Usuarios. En «Nuevo usuario», elegí Empleado y cargá su nombre, apellido, correo y contraseña inicial. Asignale al menos una sucursal activa y los permisos de su puesto. Si usa correo de prueba local, el administrador gestiona su contraseña. Con correo real, la persona la cambia en su primer ingreso. Después entra a su panel y puede abrir el tutorial cuando quiera.",
    groups:[{key:"personalListo",title:"Asignación de práctica",intro:"La empleada de mostrador del ejemplo debe revisar archivos de Taller Sur. Identificá dónde trabajará y la tarea que necesita.",
      fields:[choice("personalSede","Sucursal asignada","Elegí la sede de trabajo.",branch,"Sin sucursal activa"),choice("personalPermiso","Permiso que necesita","El trabajo consiste en revisar y gestionar pedidos.","Gestionar pedidos","Registrar cobros")],action:"Comprobar acceso del empleado",result:"En este ejemplo, la empleada podría revisar los pedidos de Taller Sur. Para acreditar pagos necesitaría otro permiso. Solo el propietario puede publicar la vidriera. El ejercicio guarda tu avance sin crear una cuenta de empleado."}]},
  {id:"identidad",title:"Preparar identidad, contacto y fotos",path:"Administración › Página de la imprenta · Complemento opcional",
    intro:"La guía empieza con una vidriera genérica. En su borrador vas a cargar el nombre público, un contacto de práctica y las imágenes que verá el visitante.",
    groups:[{key:"identidadLista",title:"Portada y contacto",intro:"Usá exclusivamente los datos de muestra. El nombre público y el WhatsApp se administran en esta pantalla.",
      fields:[sample("webNombre","Nombre público","Nombre de la imprenta ficticia.","Imprenta Ejemplo"),sample("webContacto","Texto de contacto","Nombre público del lugar de atención.",branch),sample("webWhatsapp","WhatsApp de muestra","Número ficticio sin enlace externo.","5491100000000"),
        {...choice("webPortada","Foto de portada","Elegí una de las fotos de la biblioteca.", "Muestras del taller","Papelería del taller"), anyOption:true},{...choice("webFoto","Foto de la ficha","Elegí una foto de los servicios de impresión.","Muestra de impresos","Muestra de papel"), anyOption:true}],
      action:"Guardar borrador de identidad",result:"La vista previa muestra el nombre Imprenta Ejemplo, el contacto de la sucursal Taller Sur y sus fotos. La portada pública de ejemplo sigue mostrando la presentación genérica."}]},
  {id:"catalogo",title:"Vincular las fichas a sus precios",path:"Administración › Página de la imprenta › Catálogo público",
    intro:"La descripción y la imagen pertenecen a la ficha. Su precio se consulta en la tarifa vigente cada vez que se abre la página.",
    groups:[{key:"catalogoListo",title:"Ficha de impresiones",intro:"Publicarás dos fichas. Impresiones tiene precio base y Folletos se ofrece a consulta.",
      fields:[choice("webRef","Tarifa de la ficha Impresiones","Vinculá la tarifa comercial de tu primera cotización.","A4 B/N · Simple faz","Sin tarifa"),
        choice("webOrden","Primera ficha visible","El caso propone destacar primero las impresiones.","Impresiones","Folletos"),check("webFolletos","Mostrar también la ficha Folletos","Una ficha puede mostrarse aunque todavía falte una tarifa.")],
      action:"Guardar catálogo del borrador",result:"Impresiones muestra «Desde $10 ARS» por carilla. Folletos muestra «Consultá el precio». Las dos fichas forman parte del borrador."}]},
  {id:"revision",title:"Comparar la portada pública y el borrador",path:"Administración › Página de la imprenta › Vista previa",
    intro:"Compará la vista pública y la vista privada. El primer borrador sigue en revisión.",
    groups:[{key:"webComparada",title:"Vista previa privada",intro:"Compará la portada pública con el borrador. Elegí la vista en la que aparecen las fotos y la tarifa que preparaste.",
      fields:[check("webBorrador","Abrir borrador","Revisá la vista previa privada."),choice("webVista","¿Qué vista muestra la ficha configurada?","La versión privada permite revisar los cambios guardados.","Borrador","Portada pública actual")],action:"Terminar comparación",result:"Revisaste el borrador que vas a publicar. La portada pública seguirá mostrando su presentación genérica hasta que confirmes."}]},
  {id:"publicacion",title:"Publicar y abrir la vidriera",path:"Administración › Página de la imprenta › Publicación",
    intro:"Publicar hace visible el borrador revisado. Las reglas operativas y la tarifa comercial ya están vigentes por las acciones que practicaste antes.",
    groups:[{key:"webPublicada",title:"Primera publicación",intro:"Comprobá qué versión se mostrará al visitante y confirmá la publicación de práctica.",
      fields:[check("webConfirma","Revisé las fichas, los precios y el contacto","La decisión de publicar corresponde al propietario.")],action:"Publicar vidriera de práctica",result:"Publicación 1 disponible. Abrila desde el punto de vista de un visitante y comprobá que ofrece ambas fichas."},
      {key:"webVisitada",title:"Portada publicada",intro:"Entrá como visitante para confirmar el resultado.",fields:[],action:"Abrir vidriera publicada",result:"Esta es la primera publicación de la imprenta. El visitante ya puede encontrar el catálogo y el contacto."}]},
  {id:"tarifa",title:"Ver cómo cambia el precio de una ficha",path:"Administración › Servicios y precios › Vidriera publicada",
    intro:"Vas a actualizar la tarifa comercial de la ficha publicada y a comprobar qué sucede cuando queda sin precio de referencia.",
    groups:[{key:"precioNuevo",title:"Ajustar la tarifa comercial",intro:"La publicación 1 usa la tarifa A4. Actualizá el precio por carilla y hacelo vigente.",
      fields:[sample("webValor","Nuevo precio base · ARS","Importe de muestra para la actualización.","12")],action:"Guardar tarifa de $12",result:"El precio base del catálogo pasó a $12 ARS. Abrí otra vez la publicación 1 para consultar la tarifa actual."},
      {key:"precioVisible",title:"Consultar la misma ficha",intro:"El cambio de precio conserva la misma publicación.",fields:[],action:"Volver a abrir la vidriera",result:"Publicación 1 · Impresiones muestra el nuevo precio por carilla."},
      {key:"precioRetirado",title:"Consultar una ficha sin tarifa vigente",intro:"Retirá la tarifa A4 de este ejercicio y volvé a consultar la publicación.",fields:[check("retirarTarifa","Retirar la tarifa A4 de práctica","La ficha seguirá visible con su foto y su descripción.")],action:"Retirar tarifa y abrir la ficha",result:"Publicación 1 · Impresiones ahora invita a consultar el precio. Terminaste el recorrido del propietario."}]},
];
export const ownerLessons = ownerChapters.map(({id,title,intro}) => [id,title,intro] as const);

// Cada bloque agrupa los campos que responden a la misma pregunta. El primer
// campo delimita el comienzo del bloque dentro del formulario de la práctica.
type FieldSegment = {id: string; first: string; title: string; explanation: string};
function block(id: string, first: string, title: string, explanation: string): FieldSegment {
  return {id, first, title, explanation};
}
export const ownerFieldSegments: Record<string, FieldSegment[]> = {
  sucursalDatos: [
    block("identificacion","sucCodigo","Cómo reconocer la sucursal","Usá **SUR-01** como código interno. Queda fijo después del alta. El nombre **Taller Sur** es el que reconocerá el cliente al elegir dónde retirar."),
    block("direccion","sucCalle","Dónde va a retirar el cliente","Cargá **Olmo 120, La Plata**, provincia de Buenos Aires y código postal 1900. La provincia determina el **huso horario** con el que se mostrarán las horas de atención."),
  ],
  sucursalCreada: [
    block("horarios","sucLunes","Cuándo atiende el local","Habilitá el **lunes** y elegí la apertura de las **09:00**. El cierre propuesto de las 08:00 quedaría antes de abrir. Corregilo a las **17:00**."),
    block("matriz","sucPropuesta","Qué significa proponer la casa matriz","La matriz es la sucursal de respaldo cuando corresponde; cada planta usa su calendario. Proponé **Taller Sur** para poder elegirla luego en Configuración. Creá la sucursal y comprobá el resultado en la línea de tiempo."),
  ],
  papelActivo: [block("papel-activo","papelTam","El papel que vas a ofrecer","El **tamaño** son las dimensiones de la hoja y el **gramaje** indica el peso por metro cuadrado. Habilitá A4 de 80 g/m² para poder seleccionarlo al fijar el precio.")],
  servicioCreado: [block("servicio-creado","servNombre","El trabajo que pide el cliente","Creá el servicio **Impresión**. El tipo de trabajo permite tarifarlo por papel y por caras. En el próximo paso definirás cuánto cuesta una carilla.")],
  precioAplicado: [
    block("variante","precioModo","A qué trabajo se aplica la tarifa","Elegí **Blanco y negro** y **A4 · 80 g/m²**. La combinación identifica el trabajo que el sistema podrá cotizar."),
    block("importes","precioBase","Cuánto cuesta una cara impresa","Ingresá **10 ARS por carilla** a simple faz. En doble faz la imprenta cobra por cada cara impresa. Aplicá la tarifa al borrador para revisar su cobertura."),
  ],
  precioVigente: [block("precio-vigente","ofertaImpresion","Hacer vigente la tarifa","Confirmá que **Impresión con la tarifa A4** forme parte de la oferta. Al guardar la nueva configuración, las próximas cotizaciones podrán usar el precio de $10 por carilla.")],
  modeloAbierto: [block("modelo-abierto","","Dónde se preparan las reglas","La tarifa ya está vigente. Ahora creá el **borrador operativo** donde vas a elegir cómo revisar, producir y entregar los pedidos.")],
  modeloGuardado: [block("modelo-guardado","modeloHumano","Quién aprueba los pedidos","Elegí **Revisión humana**. Cuando un cliente confirme, el pedido aparecerá en **Pendientes de revisión** hasta que alguien de la imprenta revise el archivo.")],
  pagosGuardados: [
    block("medio","pagoMedio","Cómo se paga el trabajo","Elegí **Transferencia** y copiá las instrucciones ficticias. Ese dato indica al cliente cómo hacer el pago."),
    block("sena","pagoSena","Qué queda pendiente de cobro","Sobre un trabajo de **$10**, una seña del **20 %** corresponde a $2. Elegí el saldo de **$8** y guardá las reglas. La imprenta comprobará la acreditación de la transferencia."),
  ],
  equipoGuardado: [
    block("equipo","equipoNombre","Qué pedidos puede imprimir el equipo","Registrá **Laser Sur** con capacidad A4 en blanco y negro. Así cubre la variante que ofreciste en la tarifa."),
    block("asignacion","equipoAsignacion","Quién elige la impresora","Con **asignación manual**, el personal elige un equipo compatible para cada trabajo. Confirmá esa modalidad y guardá el recurso."),
  ],
  matrizLista: [block("matriz-lista","matrizSede","Calendario de la planta del ejemplo","Confirmá **Taller Sur** como casa matriz y copiá su horario para la producción de esa planta. El lunes de 09:00 a 17:00 queda disponible como tiempo de preparación.")],
  entregaLista: [
    block("retiro","retiroActivo","Cuándo puede pasar el cliente","Habilitá el **retiro en Taller Sur** y elegí la franja del lunes de 15:00 a 17:00, cuando hay personal en el mostrador."),
    block("cupo","retiroCupo","Cuántos pedidos admite la franja","El cupo cuenta **pedidos completos**. Ingresá 3 para admitir tres retiros en la franja. Cada plaza se reserva al crear un pedido."),
  ],
  conflictoUbicado: [block("conflicto-ubicado","bloqueoDestino","Leer el bloqueo antes de activar","Laser Sur está fuera de servicio. La tarifa A4 quedó sin equipo compatible. Abrí **Recursos e impresoras** para corregir la causa.")],
  conflictoResuelto: [block("conflicto-resuelto","bloqueoEquipo","Recuperar la capacidad de la imprenta","El técnico ya verificó la impresora de práctica. Volvé a habilitar **Laser Sur** y repetí la revisión para saber si el bloqueo quedó resuelto.")],
  versionActiva: [block("version-activa","avisoLeido","Comprobar qué vas a activar","Con **cero bloqueos** ya podés activar. La advertencia recuerda que hay una sola impresora compatible. Revisala y autorizá la activación de práctica para usar las reglas desde ahora.")],
  cotizacionLista: [
    block("coti-papel","cotiPapel","Cuánto cuesta este PDF","Una carilla a simple faz usa una unidad de la tarifa. Elegí **A4 · 80 g/m²** y comprobá que una copia cuesta **$10 ARS**."),
    block("coti-retiro","cotiRetiro","Dónde y cuándo se puede retirar","Buscá la franja que preparaste en **Taller Sur**. Consultar esta cotización permite ver el retiro y conserva el cupo hasta que el cliente confirme."),
  ],
  pedidoEncontrado: [block("pedido-encontrado","pedidoBandeja","Identificar el trabajo pendiente","Elegí el **número de pedido** que encontraste en la bandeja y abrí su detalle. Usá ese número para seguir el mismo trabajo cuando cambie de estado.")],
  tableroLeido: [block("tablero-leido","tableroActualizar","Comprobar la información del pedido","Un **guion** pide volver a consultar el dato. Para conocer el dinero acreditado, abrí el **detalle de pagos**. El importe del trabajo y el cobro son datos diferentes.")],
  personalListo: [block("personal-listo","personalSede","Qué tareas puede hacer la empleada","Elegí **Taller Sur** para indicar el lugar de trabajo. El permiso **Gestionar pedidos** habilita la revisión de archivos de esa sucursal.")],
  identidadLista: [
    block("nombre-contacto","webNombre","Cómo te encuentra el visitante","Usá **Imprenta Ejemplo** como nombre público y cargá el contacto ficticio de la imprenta. El WhatsApp permite consultar a la imprenta desde la portada."),
    block("fotos","webPortada","Qué muestra cada foto","La **portada** presenta la imprenta. La **foto de la ficha** ayuda a reconocer un producto o servicio. Elegí ambas, compará sus imágenes y guardá el borrador."),
  ],
  catalogoListo: [
    block("referencia","webRef","De dónde sale el precio publicado","Vinculá la ficha Impresiones con la tarifa **A4 B/N · Simple faz**. Esa referencia es la que alimenta el precio «Desde» de la vidriera."),
    block("fichas","webOrden","Cómo se presentan las categorías","Destacá primero **Impresiones**. Mostrá también **Folletos** para que el visitante pueda consultar el precio aunque falte una tarifa."),
  ],
  webComparada: [block("web-comparada","webBorrador","Reconocer la versión que estás viendo","Elegí la vista que muestra tus fotos y la tarifa configurada. **Borrador** permite revisar cómo quedaría el sitio antes de publicarlo.")],
  webPublicada: [block("web-publicada","webConfirma","Qué verá cualquier visitante","Revisá la confirmación de **fichas, precios y contacto**. Publicar hace visible ese borrador a quienes abran la dirección de la imprenta.")],
  webVisitada: [block("web-visitada","","Abrir la vidriera publicada","Abrí la **publicación 1** como lo haría un visitante. Vas a poder reconocer la portada que elegiste y las dos categorías del catálogo.")],
  precioNuevo: [block("precio-nuevo","webValor","Actualizar el precio de referencia","Cambiá la tarifa por carilla a **$12 ARS**. Se conserva la misma publicación porque el precio se consulta en la tarifa vigente.")],
  precioVisible: [block("precio-visible","","Comprobar el cambio como visitante","Volvé a abrir la **publicación 1** para que consulte la tarifa actual y muestre el nuevo valor en la ficha Impresiones.")],
  precioRetirado: [block("precio-retirado","retirarTarifa","Qué pasa cuando falta una tarifa","Retirá la referencia A4 del ejercicio y volvé a abrir la ficha. Conserva la foto y la descripción, y el precio pasa a **Consultá el precio**.")],
};

export function ownerExamples(paso: string): Record<string,string> {
  const state: Record<string,string> = {};
  for (const chapter of ownerChapters) {
    if (chapter.id === paso) break;
    for (const group of chapter.groups) {
      for (const field of group.fields) state[field.key] = field.answer;
      state[group.key] = "si";
    }
  }
  return state;
}
