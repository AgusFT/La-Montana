package ar.com.lamontana.produccion;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.ImageType;

/** Renderizado aislado; nunca abre la impresora ni posee conexión a la base de datos. */
public final class PdfImpresionMain {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Se esperan PDF y carpeta privada.");
        Path root = Path.of(args[1]);
        try (var pdf = Loader.loadPDF(Path.of(args[0]).toFile())) {
            if (pdf.isEncrypted() || pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > 2000)
                throw new IllegalArgumentException("El PDF no admite impresión automática.");
            var renderer = new PDFRenderer(pdf);
            long bytes = 0;
            for (int i = 0; i < pdf.getNumberOfPages(); i++) {
                var box = pdf.getPage(i).getCropBox();
                if ((double)box.getWidth() * box.getHeight() * (300d/72) * (300d/72) > 25_000_000)
                    throw new IllegalArgumentException("La página excede el tamaño de renderizado.");
                BufferedImage rendered = renderer.renderImageWithDPI(i, 300, ImageType.RGB);
                BufferedImage bmp = new BufferedImage(rendered.getWidth(), rendered.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
                var graphics = bmp.createGraphics();
                try { graphics.drawImage(rendered, 0, 0, null); } finally { graphics.dispose(); rendered.flush(); }
                Path file = root.resolve(String.format(java.util.Locale.ROOT, "pagina-%06d.bmp", i+1));
                if (!ImageIO.write(bmp, "bmp", file.toFile())) throw new IllegalStateException("Falta el codificador BMP.");
                bmp.flush();
                bytes += Files.size(file);
                if (bytes > 2L * 1024 * 1024 * 1024) throw new IllegalArgumentException("El trabajo excede 2 GiB de temporales.");
            }
            Files.writeString(root.resolve("paginas.txt"), Integer.toString(pdf.getNumberOfPages()), StandardOpenOption.CREATE_NEW);
        }
    }
}
