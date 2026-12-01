#!/usr/bin/env bash
set -euo pipefail
# Entrada al asistente nativo. No inicia ni modifica instalaciones antiguas con Compose.
lanzador=/usr/bin/lamontana-instalar
if [[ -x "$lanzador" ]]; then
  exec "$lanzador" "$@"
fi
cat >&2 <<'AVISO'
El arranque principal ahora se realiza con el instalador de La Montaña.
Ejecutá instalar.sh desde la carpeta completa de entrega de esta versión y abrí
«La Montaña — Instalación y mantenimiento» desde el menú de aplicaciones.
El asistente prepara los servicios nativos; no requiere Docker.

El asistente y sus herramientas están en infra/instalador/nativo/ubuntu.
Para trabajar expresamente con código fuente y el Compose anterior, consultá
README.md e infra/iniciar-desde-fuentes.sh. Esa vía no instala dependencias
ni realiza mantenimiento mediante respaldos.
AVISO
exit 69
