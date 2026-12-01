/* Puente a CUPS del anfitrión. No acepta un servidor remoto desde la API web. */
#include <cups/cups.h>
#include <cups/ipp.h>
#include <unistd.h>
#include <fcntl.h>
#include <limits.h>
#include "comun.h"

static int receipt(const char *dir, int id, const char *token, const char *stage) {
    char path[PATH_MAX], tmp[PATH_MAX];
    if (snprintf(path, sizeof(path), "%s/cola.json", dir) >= (int)sizeof(path) ||
        snprintf(tmp, sizeof(tmp), "%s/.cola-%ld.tmp", dir, (long)getpid()) >= (int)sizeof(tmp)) return 0;
    int fd = open(tmp, O_WRONLY | O_CREAT | O_EXCL | O_NOFOLLOW, 0600);
    if (fd < 0) return 0;
    char data[256];
    int size = snprintf(data, sizeof(data), "{\"id\":%d,\"token\":\"%s\",\"fase\":\"%s\"}\n", id, token, stage);
    int ok = write(fd, data, size) == size && fsync(fd) == 0;
    close(fd);
    if (ok) ok = rename(tmp, path) == 0;
    if (!ok) unlink(tmp);
    return ok;
}

static int list(void) {
    cups_dest_t *dests;
    int count = cupsGetDests2(CUPS_HTTP_DEFAULT, &dests);
    if (count < 0) return error("CUPS no está disponible.");
    putchar('[');
    for (int i = 0, emitted = 0; i < count; i++) {
        if (dests[i].instance) continue;
        if (emitted++) putchar(',');
        fputs("{\"cola\":", stdout); json_string(dests[i].name);
        fputs(",\"nombre\":", stdout); json_string(cupsGetOption("printer-info", dests[i].num_options, dests[i].options));
        putchar('}');
    }
    puts("]"); cupsFreeDests(count, dests); return 0;
}

static int capabilities(const char *name) {
    cups_dest_t *dest = cupsGetNamedDest(CUPS_HTTP_DEFAULT, name, NULL);
    if (!dest) return error("La cola ya no existe.");
    cups_dinfo_t *info = cupsCopyDestInfo(CUPS_HTTP_DEFAULT, dest);
    if (!info) { cupsFreeDests(1, dest); return error("No se pudieron consultar las capacidades de la cola."); }
    fputs("{\"cola\":", stdout); json_string(name);
    fputs(",\"destino\":", stdout); json_string(cupsGetOption("device-uri", dest->num_options, dest->options));
    printf(",\"color\":%s,\"duplex\":%s,\"copias\":%s,\"papeles\":[",
        cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "print-color-mode", "color") ? "true" : "false",
        cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "sides", "two-sided-long-edge") ? "true" : "false",
        cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "copies", "2") ? "999" : "1");
    int count = cupsGetDestMediaCount(CUPS_HTTP_DEFAULT, dest, info, CUPS_MEDIA_FLAGS_DEFAULT);
    for (int i = 0, emitted = 0; i < count; i++) {
        cups_size_t media;
        if (!cupsGetDestMediaByIndex(CUPS_HTTP_DEFAULT, dest, info, i, CUPS_MEDIA_FLAGS_DEFAULT, &media)) continue;
        if (emitted++) putchar(',');
        fputs("{\"codigo\":", stdout); json_string(media.media);
        printf(",\"ancho\":%d,\"alto\":%d}", media.width, media.length);
    }
    puts("]}"); cupsFreeDestInfo(info); cupsFreeDests(1, dest); return 0;
}

static int observe(const char *queue, int id, const char *token, int cancel) {
    cups_job_t *jobs;
    int count = cupsGetJobs2(CUPS_HTTP_DEFAULT, &jobs, queue, 0, CUPS_WHICHJOBS_ALL);
    const char *state = "DESCONOCIDO";
    int found = 0;
    for (int i = 0; i < count; i++) {
        if (jobs[i].id != id || strcmp(jobs[i].title, token) || strcmp(jobs[i].dest, queue)) continue;
        found = 1;
        switch (jobs[i].state) {
            case IPP_JSTATE_PENDING: state = "EN_COLA"; break;
            case IPP_JSTATE_HELD: case IPP_JSTATE_STOPPED: state = "ATENCION"; break;
            case IPP_JSTATE_PROCESSING: state = "IMPRIMIENDO"; break;
            case IPP_JSTATE_CANCELED: state = "CANCELADO"; break;
            case IPP_JSTATE_ABORTED: state = "ERROR"; break;
            case IPP_JSTATE_COMPLETED: state = "FINALIZADO_COLA"; break;
            default: break;
        }
        break;
    }
    cupsFreeJobs(count, jobs);
    if (cancel && found && strcmp(state, "CANCELADO") && strcmp(state, "ERROR") && strcmp(state, "FINALIZADO_COLA")) {
        ipp_status_t result = cupsCancelJob2(CUPS_HTTP_DEFAULT, queue, id, 0);
        if (result > IPP_STATUS_OK_EVENTS_COMPLETE) return error("CUPS no aceptó la solicitud de cancelación.");
        state = "CANCELACION_SOLICITADA";
    }
    fputs("{\"estado\":", stdout); json_string(state); puts("}"); return 0;
}

/* enviar cola token copias color duplex papel orientacion directorio archivo.pdf */
static int send_job(char **a) {
    int copies = number(a[4], 1, 999);
    if (!valid_token(a[3]) || copies < 0 || number(a[5], 0, 1) < 0 || number(a[6], 0, 1) < 0 || number(a[8], 3, 4) < 0)
        return error("Opciones de impresión inválidas.");
    cups_dest_t *dest = cupsGetNamedDest(CUPS_HTTP_DEFAULT, a[2], NULL);
    if (!dest) return error("La cola ya no existe.");
    cups_dinfo_t *info = cupsCopyDestInfo(CUPS_HTTP_DEFAULT, dest);
    const char *color = !strcmp(a[5], "1") ? "color" : "monochrome";
    const char *sides = !strcmp(a[6], "1") ? "two-sided-long-edge" : "one-sided";
    if (!info || !cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "media", a[7]) ||
        !cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "sides", sides) ||
        !cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "print-color-mode", color) ||
        !cupsCheckDestSupported(CUPS_HTTP_DEFAULT, dest, info, "copies", a[4])) {
        if (info) cupsFreeDestInfo(info);
        cupsFreeDests(1, dest); return error("La cola no admite las opciones confirmadas.");
    }
    cupsFreeDestInfo(info); cupsFreeDests(1, dest);
    cups_option_t *options = NULL; int n = 0;
    n = cupsAddOption("copies", a[4], n, &options);
    n = cupsAddOption("Collate", "True", n, &options);
    n = cupsAddOption("multiple-document-handling", "separate-documents-collated-copies", n, &options);
    n = cupsAddOption("outputorder", "normal", n, &options);
    n = cupsAddOption("print-color-mode", color, n, &options);
    n = cupsAddOption("sides", sides, n, &options);
    n = cupsAddOption("media", a[7], n, &options);
    n = cupsAddOption("orientation-requested", a[8], n, &options);
    n = cupsAddOption("print-scaling", "fit", n, &options);
    FILE *pdf = fopen(a[10], "rb");
    if (!pdf) { cupsFreeOptions(n, options); return error("No se pudo abrir el PDF privado."); }
    int id = cupsCreateJob(CUPS_HTTP_DEFAULT, a[2], a[3], n, options);
    cupsFreeOptions(n, options);
    if (id <= 0) { fclose(pdf); return error("CUPS no aceptó crear el trabajo."); }
    if (!receipt(a[9], id, a[3], "CREADO")) { cupsCancelJob2(CUPS_HTTP_DEFAULT, a[2], id, 0); fclose(pdf); return error("No se pudo guardar la identidad nativa del trabajo."); }
    int ok = cupsStartDocument(CUPS_HTTP_DEFAULT, a[2], id, "documento.pdf", CUPS_FORMAT_PDF, 1) == HTTP_STATUS_CONTINUE;
    char buffer[65536]; size_t size;
    while (ok && (size = fread(buffer, 1, sizeof(buffer), pdf)) > 0)
        ok = cupsWriteRequestData(CUPS_HTTP_DEFAULT, buffer, size) == HTTP_STATUS_CONTINUE;
    if (ferror(pdf)) ok = 0;
    fclose(pdf);
    if (ok) ok = cupsFinishDocument(CUPS_HTTP_DEFAULT, a[2]) <= IPP_STATUS_OK_EVENTS_COMPLETE;
    if (!ok) { cupsCancelJob2(CUPS_HTTP_DEFAULT, a[2], id, 0); return error("El envío quedó incompleto; revisá el trabajo identificado antes de reimprimir."); }
    if (!receipt(a[9], id, a[3], "ENVIADO")) return error("El trabajo fue enviado; falta recuperar su comprobante local.");
    printf("{\"id\":%d,\"estado\":\"EN_COLA\"}\n", id); return 0;
}

int main(int argc, char **argv) {
    cupsSetServer("/run/cups/cups.sock");
    if (argc == 2 && !strcmp(argv[1], "listar")) return list();
    if (argc == 3 && !strcmp(argv[1], "capacidades")) return capabilities(argv[2]);
    if (argc == 5 && (!strcmp(argv[1], "estado") || !strcmp(argv[1], "cancelar"))) {
        int id = number(argv[3], 1, INT_MAX);
        if (id < 0 || !valid_token(argv[4])) return error("Identidad de trabajo inválida.");
        return observe(argv[2], id, argv[4], !strcmp(argv[1], "cancelar"));
    }
    if (argc == 11 && !strcmp(argv[1], "enviar")) return send_job(argv);
    return error("Operación no admitida.");
}
