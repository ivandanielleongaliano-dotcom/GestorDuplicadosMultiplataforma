import java.io.IOException;
import java.nio.file.Path;

/**
 * Genera las carpetas de prueba reproducibles (semilla fija = 42).
 * Ejecutar una sola vez antes de las pruebas; si la carpeta ya existe con contenido, falla a propósito.
 */
public class GenerarConjuntos {

    private static final long SEMILLA = 42;
    private static final int KB = 1024;
    private static final int MB = 1024 * KB;

    public static void main(String[] args) {
        try {
            // Conjunto pequeño: muchos ficheros de 1-10 KB (~11 MB en total)
            new GeneradorPruebas(SEMILLA).generar(Path.of("pruebaPequena"), 2000, 300, 1 * KB, 10 * KB);
            new GeneradorPruebas(SEMILLA).generar(Path.of("pruebaMediana"), 500, 100, 100 * KB, 1 * MB);
            new GeneradorPruebas(SEMILLA).generar(Path.of("pruebaGrande"), 20, 5, 20 * MB, 50 * MB);

            // Descomenta cuando el pequeño funcione:
            // new GeneradorPruebas(SEMILLA).generar(Path.of("pruebaMediana"), 500, 100, 100 * KB, 1 * MB);
            // new GeneradorPruebas(SEMILLA).generar(Path.of("pruebaGrande"), 20, 5, 20 * MB, 50 * MB);

        } catch (IOException e) {
            System.err.println("Error generando los conjuntos: " + e.getMessage());
        }
    }
}