#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define _WIN32_WINNT 0x0A00
#define WINVER 0x0A00
#include <windows.h>
#include <winspool.h>
#include <wchar.h>
#include <io.h>
#include <limits.h>
#include "comun.h"
#ifndef JOB_CONTROL_RETAIN
#define JOB_CONTROL_RETAIN 8
#define JOB_CONTROL_RELEASE 9
#endif

static wchar_t *wide(const char *text) {
    int n = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, text, -1, NULL, 0);
    if (!n) return NULL;
    wchar_t *out = calloc(n, sizeof(wchar_t));
    if (out) MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, text, -1, out, n);
    return out;
}
static char *utf8(const wchar_t *text) {
    if (!text) text = L"";
    int n = WideCharToMultiByte(CP_UTF8, 0, text, -1, NULL, 0, NULL, NULL);
    char *out = calloc(n, 1);
    if (out) WideCharToMultiByte(CP_UTF8, 0, text, -1, out, n, NULL, NULL);
    return out;
}
static void json_wide(const wchar_t *s) { char *text = utf8(s); json_string(text); free(text); }

static PRINTER_INFO_2W *printer(HANDLE handle) {
    DWORD size = 0;
    GetPrinterW(handle, 2, NULL, 0, &size);
    if (!size || size > 8 * 1024 * 1024) return NULL;
    PRINTER_INFO_2W *info = malloc(size);
    if (!info || !GetPrinterW(handle, 2, (LPBYTE)info, size, &size)) { free(info); return NULL; }
    return info;
}

static int list(void) {
    DWORD size = 0, count = 0;
    EnumPrintersW(PRINTER_ENUM_LOCAL, NULL, 4, NULL, 0, &size, &count);
    PRINTER_INFO_4W *rows = size ? malloc(size) : NULL;
    if (size && (!rows || !EnumPrintersW(PRINTER_ENUM_LOCAL, NULL, 4, (LPBYTE)rows, size, &size, &count))) {
        free(rows); return error("Windows no pudo enumerar las colas de impresión.");
    }
    putchar('[');
    for (DWORD i = 0; i < count; i++) {
        if (i) putchar(',');
        fputs("{\"cola\":", stdout); json_wide(rows[i].pPrinterName);
        fputs(",\"nombre\":", stdout); json_wide(rows[i].pPrinterName); putchar('}');
    }
    puts("]"); free(rows); return 0;
}

static int capabilities(HANDLE handle) {
    PRINTER_INFO_2W *p = printer(handle);
    if (!p) return error("No se pudieron consultar las capacidades de la cola.");
    fputs("{\"cola\":", stdout); json_wide(p->pPrinterName);
    size_t n = wcslen(p->pPortName) + wcslen(p->pDriverName) + 2;
    wchar_t *identity = calloc(n, sizeof(wchar_t));
    if (!identity) { free(p); return 1; }
    swprintf(identity, n, L"%ls\n%ls", p->pPortName, p->pDriverName);
    fputs(",\"destino\":", stdout); json_wide(identity); free(identity);
    int copies = DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_COPIES, NULL, NULL);
    printf(",\"color\":%s,\"duplex\":%s,\"copias\":%d,\"papeles\":[",
        DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_COLORDEVICE, NULL, NULL) == 1 ? "true" : "false",
        DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_DUPLEX, NULL, NULL) == 1 ? "true" : "false", copies > 0 ? copies : 1);
    int count = DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_PAPERS, NULL, NULL);
    if (count > 0 && count <= 4096) {
        WORD *ids = calloc(count, sizeof(WORD));
        POINT *sizes = calloc(count, sizeof(POINT));
        if (ids && sizes && DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_PAPERS, (LPWSTR)ids, NULL) == count &&
            DeviceCapabilitiesW(p->pPrinterName, p->pPortName, DC_PAPERSIZE, (LPWSTR)sizes, NULL) == count) {
            for (int i = 0; i < count; i++) {
                if (i) putchar(',');
                printf("{\"codigo\":\"%u\",\"ancho\":%ld,\"alto\":%ld}", ids[i], sizes[i].x * 10, sizes[i].y * 10);
            }
        }
        free(ids); free(sizes);
    }
    puts("]}"); free(p); return 0;
}

static int receipt(const char *dir, int id, const char *token, const char *stage) {
    wchar_t *base = wide(dir), path[32768], tmp[32768];
    if (!base || wcslen(base) > 32000) { free(base); return 0; }
    swprintf(path, 32768, L"%ls\\cola.json", base);
    swprintf(tmp, 32768, L"%ls\\.cola-%lu.tmp", base, GetCurrentProcessId()); free(base);
    HANDLE f = CreateFileW(tmp, GENERIC_WRITE, 0, NULL, CREATE_NEW, FILE_ATTRIBUTE_NORMAL, NULL);
    if (f == INVALID_HANDLE_VALUE) return 0;
    char content[160]; DWORD written = 0;
    int size = snprintf(content, sizeof(content), "{\"id\":%d,\"token\":\"%s\",\"fase\":\"%s\"}\n", id, token, stage);
    int ok = size > 0 && size < (int)sizeof(content) &&
        WriteFile(f, content, (DWORD)size, &written, NULL) && written == (DWORD)size && FlushFileBuffers(f);
    CloseHandle(f);
    if (ok) ok = MoveFileExW(tmp, path, MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH);
    if (!ok) DeleteFileW(tmp);
    return ok;
}

static int observe(HANDLE handle, int id, const wchar_t *token, int action) {
    DWORD size = 0;
    GetJobW(handle, id, 2, NULL, 0, &size);
    const char *state = "DESCONOCIDO";
    JOB_INFO_2W *job = size && size <= 8 * 1024 * 1024 ? malloc(size) : NULL;
    if (job && GetJobW(handle, id, 2, (LPBYTE)job, size, &size) && job->pDocument && !wcscmp(job->pDocument, token)) {
        DWORD s = job->Status;
        if (s & (JOB_STATUS_PRINTED | JOB_STATUS_COMPLETE)) state = "FINALIZADO_COLA";
        else if (s & JOB_STATUS_DELETED) state = "CANCELADO";
        else if (s & JOB_STATUS_DELETING) state = "CANCELACION_SOLICITADA";
        else if (s & (JOB_STATUS_PAUSED | JOB_STATUS_ERROR | JOB_STATUS_OFFLINE | JOB_STATUS_PAPEROUT | JOB_STATUS_BLOCKED_DEVQ | JOB_STATUS_USER_INTERVENTION)) state = "ATENCION";
        else if (s & JOB_STATUS_PRINTING) state = "IMPRIMIENDO";
        else state = "EN_COLA";
        if (action == 1 && strcmp(state, "FINALIZADO_COLA") && strcmp(state, "CANCELADO")) {
            if (!SetJobW(handle, id, 0, NULL, JOB_CONTROL_DELETE)) { free(job); return error("Windows no aceptó cancelar el trabajo."); }
            state = "CANCELACION_SOLICITADA";
        }
        if (action == 2 && !strcmp(state, "FINALIZADO_COLA")) SetJobW(handle, id, 0, NULL, JOB_CONTROL_RELEASE);
    }
    free(job);
    fputs("{\"estado\":", stdout); json_string(state); puts("}"); return 0;
}

static int page(HDC dc, const wchar_t *directory, int index) {
    wchar_t path[32768];
    swprintf(path, 32768, L"%ls\\pagina-%06d.bmp", directory, index);
    FILE *f = _wfopen(path, L"rb");
    if (!f) return 0;
    BITMAPFILEHEADER file;
    BITMAPINFO info;
    memset(&info, 0, sizeof(info));
    int ok = fread(&file, sizeof(file), 1, f) == 1 && fread(&info.bmiHeader, sizeof(BITMAPINFOHEADER), 1, f) == 1;
    BITMAPINFOHEADER *b = &info.bmiHeader;
    if (!ok || file.bfType != 0x4d42 || b->biSize != sizeof(BITMAPINFOHEADER) || b->biPlanes != 1 || b->biBitCount != 24 || b->biCompression != BI_RGB || b->biWidth < 1 || b->biWidth > 15000 || b->biHeight < 1 || b->biHeight > 15000) { fclose(f); return 0; }
    size_t size = (((size_t)b->biWidth * 3 + 3) & ~(size_t)3) * b->biHeight;
    if (size > 128 * 1024 * 1024 || file.bfOffBits < sizeof(file) + sizeof(*b)) { fclose(f); return 0; }
    unsigned char *pixels = malloc(size);
    ok = pixels && !fseek(f, file.bfOffBits, SEEK_SET) && fread(pixels, 1, size, f) == size;
    fclose(f);
    if (ok && StartPage(dc) > 0) {
        int width = GetDeviceCaps(dc, HORZRES), height = GetDeviceCaps(dc, VERTRES);
        double scale = (double)width / b->biWidth;
        if ((double)height / b->biHeight < scale) scale = (double)height / b->biHeight;
        int w = (int)(b->biWidth * scale), h = (int)(b->biHeight * scale);
        SetStretchBltMode(dc, HALFTONE);
        int copied = StretchDIBits(dc, (width-w)/2, (height-h)/2, w, h, 0, 0, b->biWidth, b->biHeight, pixels, &info, DIB_RGB_COLORS, SRCCOPY);
        ok = copied != (int)GDI_ERROR && copied != 0 && EndPage(dc) > 0;
    } else ok = 0;
    free(pixels); return ok;
}

static int send_job(HANDLE handle, char **a) {
    int copies = number(a[4], 1, 999), color = number(a[5], 0, 1), duplex = number(a[6], 0, 1);
    int paper = number(a[7], 1, SHRT_MAX), orientation = number(a[8], 3, 4), pages = number(a[10], 1, 2000);
    if (!valid_token(a[3]) || copies < 0 || color < 0 || duplex < 0 || paper < 0 || orientation < 0 || pages < 0) return error("Opciones de impresión inválidas.");
    PRINTER_INFO_2W *p = printer(handle);
    if (!p) return error("No se pudo abrir la cola.");
    LONG bytes = DocumentPropertiesW(NULL, handle, p->pPrinterName, NULL, NULL, 0);
    DEVMODEW *mode = bytes > 0 && bytes < 8 * 1024 * 1024 ? calloc(bytes, 1) : NULL;
    if (!mode || DocumentPropertiesW(NULL, handle, p->pPrinterName, mode, NULL, DM_OUT_BUFFER) != IDOK) {
        free(mode); free(p); return error("El controlador no respondió.");
    }
    mode->dmFields |= DM_COPIES | DM_COLOR | DM_DUPLEX | DM_PAPERSIZE | DM_ORIENTATION;
    mode->dmCopies = copies; mode->dmColor = color ? DMCOLOR_COLOR : DMCOLOR_MONOCHROME;
    if (copies > 1) { mode->dmFields |= DM_COLLATE; mode->dmCollate = DMCOLLATE_TRUE; }
    mode->dmDuplex = duplex ? DMDUP_VERTICAL : DMDUP_SIMPLEX;
    mode->dmPaperSize = paper; mode->dmOrientation = orientation == 4 ? DMORIENT_LANDSCAPE : DMORIENT_PORTRAIT;
    if (DocumentPropertiesW(NULL, handle, p->pPrinterName, mode, mode, DM_IN_BUFFER | DM_OUT_BUFFER) != IDOK ||
        mode->dmCopies != copies || (copies > 1 && mode->dmCollate != DMCOLLATE_TRUE) || mode->dmColor != (color ? DMCOLOR_COLOR : DMCOLOR_MONOCHROME) ||
        mode->dmDuplex != (duplex ? DMDUP_VERTICAL : DMDUP_SIMPLEX) || mode->dmPaperSize != paper ||
        mode->dmOrientation != (orientation == 4 ? DMORIENT_LANDSCAPE : DMORIENT_PORTRAIT)) {
        free(mode); free(p); return error("El controlador modificó opciones confirmadas; no se envió el trabajo.");
    }
    HDC dc = CreateDCW(L"WINSPOOL", p->pPrinterName, NULL, mode);
    free(mode); free(p);
    if (!dc) return error("No se pudo preparar el controlador de impresión.");
    wchar_t *token = wide(a[3]), *dir = wide(a[9]);
    DOCINFOW doc = {0}; doc.cbSize = sizeof(doc); doc.lpszDocName = token;
    int id = StartDocW(dc, &doc);
    const char *step = id > 0 ? "comprobante" : "inicio";
    int ok = id > 0 && dir && wcslen(dir) < 32000 && receipt(a[9], id, a[3], "CREADO");
    // Retener este trabajo permite observar su estado terminal sin cambiar la política global.
    // Si el controlador no admite retención, la ausencia posterior sigue siendo DESCONOCIDO.
    if (ok) SetJobW(handle, id, 0, NULL, JOB_CONTROL_RETAIN);
    for (int i = 1; ok && i <= pages; i++) { step = "pagina"; ok = page(dc, dir, i); }
    if (ok) { step = "cierre"; ok = EndDoc(dc) > 0; }
    else if (id > 0) AbortDoc(dc);
    DeleteDC(dc); free(token); free(dir);
    if (!ok) {
        char message[240];
        snprintf(message, sizeof(message), "El envio no se completo (%s). Revisa la identidad nativa antes de reimprimir.", step);
        return error(message);
    }
    if (!receipt(a[9], id, a[3], "ENVIADO")) return error("El trabajo fue enviado; falta recuperar su comprobante local.");
    printf("{\"id\":%d,\"estado\":\"EN_COLA\"}\n", id); return 0;
}

int wmain(int argc, wchar_t **argv) {
    if (argc == 2 && !wcscmp(argv[1], L"listar")) return list();
    if (argc != 3 && argc != 5 && argc != 11) return error("Operación no admitida.");
    HANDLE handle;
    PRINTER_DEFAULTSW defaults = {0}; defaults.DesiredAccess = PRINTER_ACCESS_USE;
    if (!OpenPrinterW(argv[2], &handle, &defaults)) return error("La cola no es accesible para la cuenta del servicio.");
    char **a = calloc(argc, sizeof(char *));
    if (!a) { ClosePrinter(handle); return 1; }
    for (int i = 0; i < argc; i++) a[i] = utf8(argv[i]);
    int result;
    if (argc == 3 && !strcmp(a[1], "capacidades")) result = capabilities(handle);
    else if (argc == 5 && (!strcmp(a[1], "estado") || !strcmp(a[1], "cancelar") || !strcmp(a[1], "liberar")) && valid_token(a[4]) && number(a[3], 1, INT_MAX) > 0)
        result = observe(handle, number(a[3], 1, INT_MAX), argv[4], !strcmp(a[1], "cancelar") ? 1 : !strcmp(a[1], "liberar") ? 2 : 0);
    else if (argc == 11 && !strcmp(a[1], "enviar")) result = send_job(handle, a);
    else result = error("Operación no admitida.");
    for (int i = 0; i < argc; i++) free(a[i]);
    free(a); ClosePrinter(handle); return result;
}
