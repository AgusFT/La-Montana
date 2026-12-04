/* Mantiene el directorio abierto mientras Java enumera o lee sus hijos.
 * La denegación de escritura y borrado impide sustituirlo durante la lectura. */
#include <windows.h>
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>

JNIEXPORT jlong JNICALL Java_ar_com_lamontana_web_DirectorioWindows_abrir
  (JNIEnv *env, jclass clase, jstring nombre) {
    jsize longitud = (*env)->GetStringLength(env, nombre);
    WCHAR *ruta = calloc((size_t)longitud + 1, sizeof(*ruta));
    if (!ruta) return 0;
    (*env)->GetStringRegion(env, nombre, 0, longitud, (jchar *)ruta);
    HANDLE h = CreateFileW(ruta, FILE_READ_ATTRIBUTES, FILE_SHARE_READ, NULL, OPEN_EXISTING,
                            FILE_FLAG_OPEN_REPARSE_POINT | FILE_FLAG_BACKUP_SEMANTICS, NULL);
    free(ruta);
    if (h == INVALID_HANDLE_VALUE) return 0;
    BY_HANDLE_FILE_INFORMATION info;
    if (!GetFileInformationByHandle(h, &info) || !(info.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY)
            || (info.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT)) {
        CloseHandle(h);
        return 0;
    }
    return (jlong)(intptr_t)h;
}

JNIEXPORT void JNICALL Java_ar_com_lamontana_web_DirectorioWindows_soltar
  (JNIEnv *env, jclass clase, jlong h) {
    CloseHandle((HANDLE)(intptr_t)h);
}
