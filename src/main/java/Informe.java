import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Presenta los resultados de la búsqueda: resumen, espacio recuperable,
 * los grupos más grandes y los errores. No es concurrente.
 */
public class Informe {

    public static void mostrar(Map<String, List<Path>> duplicados, List<String> errores, int maxGrupos) {

        // Pasar los grupos a una lista y ordenarlos de mayor a menor espacio recuperable
        List<List<Path>> grupos = new ArrayList<>(duplicados.values());
        grupos.sort(Comparator.comparingLong(Informe::espacioRecuperable).reversed());

        // Resumen general
        int totalFicheros = 0;
        long totalRecuperable = 0;
        for (List<Path> grupo : grupos) {
            totalFicheros += grupo.size();
            totalRecuperable += espacioRecuperable(grupo);
        }

        System.out.println();
        System.out.println("=== RESULTADOS ===");
        System.out.println("Grupos de duplicados: " + grupos.size() + " (" + totalFicheros + " ficheros)");
        System.out.println("Espacio recuperable:  " + formatoBytes(totalRecuperable));

        // Los N grupos que más espacio liberarían
        if (!grupos.isEmpty()) {
            int mostrar = Math.min(maxGrupos, grupos.size());
            System.out.println();
            System.out.println("Los " + mostrar + " grupos que más espacio ocupan:");

            for (int i = 0; i < mostrar; i++) {
                List<Path> grupo = grupos.get(i);
                long tamano = tamanoFichero(grupo.get(0));
                System.out.println("  Grupo " + (i + 1) + " - " + grupo.size() + " copias de "
                        + formatoBytes(tamano) + " → recuperables " + formatoBytes(espacioRecuperable(grupo)));
                for (Path fichero : grupo) {
                    System.out.println("     " + fichero);
                }
            }

            if (grupos.size() > mostrar) {
                System.out.println("  ... y " + (grupos.size() - mostrar) + " grupos más");
            }
        }

        // Errores
        System.out.println();
        System.out.println("Errores: " + errores.size());
        for (String error : errores) {
            System.out.println("   " + error);
        }
    }

    /** Espacio que se liberaría borrando todas las copias del grupo menos una. */
    private static long espacioRecuperable(List<Path> grupo) {
        return tamanoFichero(grupo.get(0)) * (grupo.size() - 1);   // todos miden lo mismo (mismo hash)
    }

    /** Tamaño de un fichero, o 0 si ya no se puede leer (p.ej. se borró tras la búsqueda). */
    private static long tamanoFichero(Path fichero) {
        try {
            return Files.size(fichero);
        } catch (IOException e) {
            return 0;
        }
    }

    /** Convierte bytes a texto legible: 1536 -> "1,5 KB". */
    private static String formatoBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }
}