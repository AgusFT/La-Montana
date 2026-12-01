# Arquitectura e impresión local

Los diagramas describen la implementación de 0.4.0. Las fuentes DOT son editables y las exportaciones SVG/PNG se pueden incorporar a la tesis. No requieren acceder a un servicio externo para modificarlas.

- [Arquitectura y despliegue nativo](arquitectura-impresion.svg): servicios por perfil, controles locales, varias impresoras y frontera con el agente remoto pendiente.
- [Componentes y seguimiento](componentes-impresion.svg): autorización, solicitud durable, adaptadores, recuperación y calidad humana.

El futuro enlace entre una instancia en la nube y una Raspberry/CUPS está trazado con línea discontinua y rotulado **En desarrollo — no implementado**. El CUPS que corre en el mismo Ubuntu anfitrión es parte del envío local implementado. El diagrama no certifica modelos físicos de impresora ni convierte el fin de cola en confirmación física.

Para regenerar las exportaciones desde este directorio con Graphviz:

```sh
dot -Tsvg arquitectura-impresion.dot -o arquitectura-impresion.svg
dot -Tpng arquitectura-impresion.dot -o arquitectura-impresion.png
dot -Tsvg componentes-impresion.dot -o componentes-impresion.svg
dot -Tpng componentes-impresion.dot -o componentes-impresion.png
```

Se corresponden con `ProduccionService`, `ImpresionLocalService`, `ImpresionLocalWorker`, `ColaLocal`, los auxiliares `infra/instalador/nativo/impresion` y el supervisor compartido. La [guía de operación](../impresion-local.md) explica el recorrido del usuario y la [matriz de compatibilidad](../compatibilidad-impresoras.md) registra el alcance de los controladores.
