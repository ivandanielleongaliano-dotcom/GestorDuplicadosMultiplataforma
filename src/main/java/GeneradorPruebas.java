import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * Genera una carpeta de prueba reproducible con un número conocido de duplicados.
 * Con la misma semilla se obtiene exactamente la misma carpeta.
 */
public class GeneradorPruebas {
    private static final int NUM_SUBCARPETAS = 10;
    private final Random random;

    public GeneradorPruebas(long semilla) {
        this.random = new Random(semilla);
    }

    /**
     * @param destino       carpeta donde crear los ficheros (debe no existir o estar vacía)
     * @param numUnicos     cuántos ficheros originales distintos
     * @param numDuplicados cuántas copias de originales crear
     * @param tamMin        tamaño mínimo de cada fichero, en bytes
     * @param tamMax        tamaño máximo de cada fichero, en bytes
     */
    public void generar(Path destino, int numUnicos, int numDuplicados,
                        int tamMin, int tamMax) throws IOException {

        if (Files.exists(destino)) {
            try (Stream<Path> contenido = Files.list(destino)) {
                if (contenido.findAny().isPresent()) {
                    throw new FileAlreadyExistsException(destino.toString());
                }
            }
        }

        List<Path> subcarpetas = new ArrayList<>();
        for (int i = 1; i <= NUM_SUBCARPETAS; i++) {
            Path sub = destino.resolve("sub" + i);
            Files.createDirectories(sub);
            subcarpetas.add(sub);
        }

        List<Path> originales = new ArrayList<>();

        for (int i = 0; i < numUnicos; i++) {
            int tamano = random.nextInt(tamMin, tamMax + 1);
            byte[] contenido = new byte[tamano];
            random.nextBytes(contenido);
            Path carpeta = subcarpetas.get(random.nextInt(subcarpetas.size()));
            Path fichero = carpeta.resolve("unico_" + i + ".bin");
            Files.write(fichero, contenido);
            originales.add(fichero);
        }

        Set<Path> originalesCopiados = new HashSet<>();
        for (int i = 0; i < numDuplicados; i++) {
            Path original = originales.get(random.nextInt(originales.size()));
            Path carpeta = subcarpetas.get(random.nextInt(subcarpetas.size()));
            Path copia = carpeta.resolve("copia_" + i + ".bin");

            Files.copy(original, copia);
            originalesCopiados.add(original);
        }

        int numTrampas = numUnicos / 10;
        for (int i = 0; i < numTrampas; i++) {
            Path original = originales.get(random.nextInt(originales.size()));
            int tamano = (int) Files.size(original);

            byte[] contenido = new byte[tamano];
            random.nextBytes(contenido);

            Path carpeta = subcarpetas.get(random.nextInt(subcarpetas.size()));
            Files.write(carpeta.resolve("trampa_" + i + ".bin"), contenido);
        }

        /**
         * resumen de lo creado
         */
        // Resumen de lo creado y resultado esperado
        int totalCreados = numUnicos + numDuplicados + numTrampas;
        int ficherosEnGrupos = originalesCopiados.size() + numDuplicados;

        System.out.println("Carpeta generada: " + destino);
        System.out.println("   Ficheros únicos --> " + numUnicos);
        System.out.println("   Ficheros copia  --> " + numDuplicados);
        System.out.println("   Ficheros trampa --> " + numTrampas);
        System.out.println("   Total creados   --> " + totalCreados);
        System.out.println("   Resultado esperado --> " + originalesCopiados.size()
                + " grupos con " + ficherosEnGrupos + " ficheros");
    }
}
