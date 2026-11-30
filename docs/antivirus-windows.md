# ClamAV: configuración al construir desde Windows

Si el log muestra `Incorrect argument format for option TCPSocket` y `Can't open/parse the config file`, el daemon no llegó a iniciar. Las firmas pueden estar actualizadas y el contenedor puede seguir ejecutándose mientras el entrypoint espera el socket.

La línea `TCPSocket 3310` es válida. En ClamAV 1.4.6, el parser elimina espacios, tabulaciones y `LF` al final del argumento, pero no `CR`. Un checkout de Windows con CRLF deja el argumento numérico como `3310\r`, que no supera su validación. La ausencia de una regla de finales de línea en Git permitía esa conversión.

La corrección fija LF para `infra/antivirus/clamd.conf` mediante `.gitattributes` y elimina los CR finales dentro de la imagen después de copiar el archivo. No modifica puertos, firmas, controles de escaneo ni volúmenes.
