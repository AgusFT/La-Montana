package ar.com.lamontana.web;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;

/** Windows carece de SecureDirectoryStream. Fijamos cada componente hasta cerrar la lectura. */
final class DirectorioWindows implements Closeable {
    private final long handle;
    private static boolean cargado;
    private static native long abrir(String ruta);
    private static native void soltar(long handle);

    DirectorioWindows(Path carpeta) throws IOException {
        cargar();
        handle=abrir(carpeta.toString());
        if (handle==0) throw new IOException("No se pudo abrir el directorio con acceso seguro.");
    }

    private static synchronized void cargar() throws IOException {
        if (cargado) return;
        String dll=System.getenv("LM_WEB_DIRECTORY_DLL");
        if (dll==null) throw new IOException("Falta el componente de lectura de carpetas de Windows.");
        try { System.load(dll); }
        catch (UnsatisfiedLinkError e) { throw new IOException("Repará el componente de lectura de carpetas de Windows.",e); }
        cargado=true;
    }
    public void close() { soltar(handle); }
}
