# Compatibilidad de impresoras en 0.4.0

La compatibilidad depende del modelo y del controlador, no sólo de la marca. Las capacidades declaradas se consultan a la cola y se verifican antes de enviar. Ningún modelo físico está certificado todavía en esta entrega; las pruebas virtuales se identifican como tales.

| Plataforma / familia | Cobertura incorporada | Internet o complemento | Evidencia actual |
|---|---|---|---|
| Windows 11, IPP/Mopria | Microsoft IPP Class Driver del sistema; preparación asistida de una cola IPP de la LAN | El controlador de clase debe estar disponible en Windows; ciertos modelos requieren paquete propio | Controlador enumerado en Windows 11; falta un dispositivo compatible |
| Windows 11, USB / PCL / PostScript | Reutilización de controladores instalados y asistente nativo para agregar paquetes oficiales firmados | No se incluyen paquetes propietarios universales de todas las marcas; pueden necesitar descarga/paquete oficial y licencia del fabricante | Validación depende del modelo; no usar PCL/PS si el equipo no admite ese lenguaje |
| Ubuntu, IPP Everywhere / AirPrint | CUPS 2.4.16 y cups-filters 2.0.1, con dependencias incluidas | Base disponible sin conexión con la carpeta de entrega completa | Dos colas IPP virtuales: envío, seguimiento, cancelación, color/B&N, opciones dúplex/copias y orden de páginas |
| Ubuntu, IPP por USB | ipp-usb 0.9.31, opcional incluido | Sólo equipos IPP USB; revisar convivencia con colas USB clásicas | Paquete inventariado; falta prueba física USB |
| Ubuntu, HP | hpcups/HPLIP 3.24.4, opcional incluido | Algunos modelos requieren complemento propietario no incluido | Cobertura declarada por HPLIP; falta modelo físico |
| Ubuntu, Brother láser | brlaser 6.2.8, opcional incluido | Sólo modelos que figuren en su catálogo | Falta modelo físico |
| Ubuntu, Epson ESC/P-R | escpr 1.8.7, opcional incluido | Sólo modelos que admita ESC/P-R | Falta modelo físico |
| Ubuntu, Samsung/Xerox SPL | SpliX 2.0.1, opcional incluido | Sólo modelos cubiertos por SpliX | Falta modelo físico |
| Ubuntu, Gutenprint | Gutenprint 5.3.4, opcional incluido; varios modelos Canon, Epson y otras familias | Elegir el modelo exacto; no equivale a toda una marca | Falta modelo físico |
| Windows, Microsoft Print To PDF | Controlador virtual del sistema, utilizado para ensayar el adaptador | No requiere impresora física | No certifica tinta, tóner, dúplex físico ni salida de papel |

Lexmark, Ricoh, Canon y otras marcas pueden funcionar por IPP, PCL/PostScript o un controlador específico. Se comprueba cada modelo; no se anuncian como cubiertas íntegramente. El auxiliar Windows renderiza con PDFBox y utiliza GDI/controlador. Ubuntu entrega el PDF a los filtros de CUPS, evitando enviar PDF crudo a equipos que no lo entienden.

## Instalación y mantenimiento del soporte

El asistente instala únicamente la familia elegida. Ubuntu incluye los DEB y sus dependencias en `controladores`, con selección desde mantenimiento. No reemplaza una cola existente ni cambia la predeterminada. No se instalan controladores mientras haya trabajos pendientes. `ipp-usb` requiere resolver primero cualquier cola USB clásica que reclame el mismo dispositivo.

Windows conserva sus políticas de firma y Windows Protected Print. La Montaña no desactiva esa protección ni acepta licencias de terceros automáticamente. La instalación de controladores se realiza con elevación local; el servicio que imprime sigue sin privilegios administrativos.

Las sumas, versiones y orígenes exactos del conjunto Ubuntu están en `componentes.json` y `avisos/paquetes-origen.json`; los paquetes conservan sus avisos `copyright`. `inventario-programa.json` permite comprobar los archivos instalados al reparar. Windows incluye `componentes.sha256`, el inventario de contenido y los avisos de los runtimes. La desinstalación de La Montaña conserva colas y controladores compartidos con otras aplicaciones.

Antes de distribuir públicamente binarios de terceros deben acompañarse los avisos y cumplirse las obligaciones de fuentes de cada licencia. La matriz no sustituye la licencia ni la lista de modelos del proveedor.

## Registrar una prueba física

Anotá sistema operativo, versión de La Montaña, marca/modelo, firmware, USB/LAN, cola, controlador y versión. Probá dos páginas identificables en orden, copias, color/B&N, tamaño y orientación; agregá dúplex si el dispositivo lo admite. Contrastá las hojas con lo informado por la cola y ensayá falta de papel, desconexión y cancelación sin repetir automáticamente el documento. Registrá por separado envío aceptado, finalización de cola y observación física.

Fuentes de cobertura: [Microsoft Print](https://learn.microsoft.com/en-us/windows-hardware/drivers/print/), [OpenPrinting CUPS](https://openprinting.github.io/cups/), [IPP USB](https://github.com/OpenPrinting/ipp-usb), [HPLIP](https://developers.hp.com/hp-linux-imaging-and-printing), [brlaser](https://github.com/Owl-Maintain/brlaser), [SpliX](https://www.openprinting.org/driver/splix), [Gutenprint](https://gimp-print.sourceforge.io/).
