<!--
FUNCIÓN: guía de los encabezados y del inventario del backend.
CONTENIDO: alcance, plegado, convenciones y recursos documentados aparte.
MÉTODOS: no declara código ejecutable.
-->
# Lectura rápida del backend

Los archivos Java de producción y pruebas comienzan con una región `ENCABEZADO`, delimitada por `//#region` y `//#endregion`. En VS Code y VSCodium con soporte de Java puede plegarse con la flecha del margen; contraída conserva el nombre del archivo. El encabezado es un comentario y no interviene en la ejecución.

Cada encabezado incluye:

- **Función:** responsabilidad concreta del archivo.
- **Constructores declarados:** firmas de los constructores escritos explícitamente.
- **Métodos declarados:** firmas, parámetros y retorno; incluye privados, sobrecargas y tipos internos. Se indica el acceso y, cuando corresponde, la entrada HTTP, el ciclo de prueba o la tarea de Spring.
- **Tipos declarados:** clases, interfaces, records, enumeraciones y clases anónimas presentes.

Las firmas siguen el orden del código dentro de cada sección. `paquete` indica ausencia de modificador de acceso; en interfaces se señala el contexto. `Tipo :: firma` identifica un miembro de un tipo interno. Los métodos y constructores generados automáticamente por Java no se enumeran como declaraciones del archivo. Las rutas HTTP listadas en un método se combinan con el prefijo del controlador, cuando existe.

Al agregar, quitar o modificar una declaración, actualizar también su entrada en el encabezado. Los comentarios anteriores y las firmas del código se conservan. Estos encabezados no reemplazan la documentación detallada de una regla de negocio.

Dockerfile, `.dockerignore`, `pom.xml` y `application.yaml` describen su función y sus secciones con comentarios de su propio formato. El plegado en esos formatos depende del soporte de lenguaje del editor; los marcadores Java se usan sólo en `.java`.

Las [migraciones SQL](src/main/resources/db/migration/README.md) tienen un índice separado. V1–V38 se conservan intactas; V39 incorpora el estado del servicio base. Ninguna migración ya aplicada debe editarse, para conservar sus checksums de Flyway. La [imagen WebP de prueba](src/test/resources/web/README.md) también se conserva intacta porque es binaria.

### Asistencia de YG Soluciones

En Standard la instalación usa el origen canónico `https://yg-soluciones.com`. Si YG te indica otro origen de integración, configuralo en el servidor mediante `LM_YG_URL`. En Desarrollo el panel queda pendiente de conexión hasta que se indique una dirección. Para probar ambos servicios en el mismo equipo en modo Desarrollo, configurá `LM_YG_URL` con el origen del servidor de YG (por ejemplo, `http://127.0.0.1:3001` cuando Spring se ejecuta directamente en el host). La URL se configura en el servidor. En Compose, agregá `LM_YG_URL` al archivo de entorno privado del despliegue y recreá el servicio backend. Para un servicio nativo agregala al entorno del proceso que ejecuta el JAR y reiniciá ese servicio. En Standard el origen debe utilizar HTTPS y su certificado debe ser válido. El servidor de YG debe ofrecer el contrato de consultas y tickets.

El propietario vincula la imprenta con la serial y la matrícula emitidas por YG. La credencial de instalación y la evidencia firmada quedan en PostgreSQL. Resguardá la base y las copias como material privado. La aplicación verifica la firma Ed25519 y la identidad de la imprenta e instalación. Comprueba la licencia cada 24 horas. Una interrupción de soporte permite seguir usando las funciones de impresión locales. Al perderse la respuesta del canje inicial o al rotar la credencial, YG puede entregar una credencial nueva para la misma instalación. El propietario la ingresa desde el panel.

El propietario puede enviar consultas, seguir los tickets vinculados, responder y descargar archivos. Los comprobantes se cargan en el ticket como PDF o PNG de hasta 5 MiB. La aceptación de un presupuesto, la acreditación por YG y la autorización temporal de una cuenta técnica son acciones independientes.
