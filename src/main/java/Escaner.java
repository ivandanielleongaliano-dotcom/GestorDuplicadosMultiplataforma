import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * Recorre un árbol de directorios y agrupa los ficheros por tamaño.
 * Fase 1 del buscador: solo los ficheros con el mismo tamaño pueden ser duplicados.
 *
 * Esta clase NO es concurrente (se ejecuta en un solo hilo).
 */
public class Escaner {

    // Rutas que no se pudieron leer (sin permisos, bloqueadas...). Se muestran en el informe.
    private final List<String> errores = new ArrayList<>();

    public Map<Long, List<Path>> agruparPorTamano(Path raiz) throws IOException {
        Map<Long, List<Path>> porTamano = new HashMap<>();

        Files.walkFileTree(raiz, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult visitFile(Path fichero, BasicFileAttributes attrs) {
                //filtros
                if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE; // carpetas, enlaces...
                if (attrs.size() == 0)      return FileVisitResult.CONTINUE; // vacíos

                try {
                    if (Files.isHidden(fichero)) return FileVisitResult.CONTINUE; // ocultos
                } catch (IOException e) {
                    errores.add(fichero + " -> " + e.getMessage());
                    return FileVisitResult.CONTINUE;
                }

                // Agrupa por tamaño: crea la lista si es el primer fichero de ese tamaño
                porTamano.computeIfAbsent(attrs.size(), k -> new ArrayList<>()).add(fichero);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path fichero, IOException exc) {
                errores.add(fichero + " -> " + exc.getMessage());
                return FileVisitResult.CONTINUE;
            }
        });

        //elimina los grupos con un solo fichero (no pueden tener duplicados)
        porTamano.values().removeIf(lista -> lista.size()==1);
        return porTamano;
    }

    public List<String> getErrores() {
        return errores;
    }
}
