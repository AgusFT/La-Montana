package ar.com.lamontana.tutorial;

import java.io.IOException;
import java.util.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Contenido de práctica compartido con el frontend. Sólo admite elecciones enumeradas. */
final class Edicion3 {
    record Opcion(String value, String label) {}
    record Campo(String key, String label, List<Opcion> options, String answer, String feedback) {}
    record Capitulo(String id, List<String> roles, String title, String path, String intro, List<String> facts,
                    List<Campo> fields, String result, String area, Map<String,List<String>> requirements, String delegate) {}
    static final List<Capitulo> CAPITULOS = cargar();
    private Edicion3() {}
    private static List<Capitulo> cargar() {
        try (var in = Edicion3.class.getResourceAsStream("/tutorial/edicion3.json")) {
            if (in == null) throw new IllegalStateException("Falta el contenido del tutorial.");
            return List.copyOf(JsonMapper.builder().build().readValue(in,new TypeReference<List<Capitulo>>() {}));
        } catch (IOException e) { throw new IllegalStateException("No se pudo leer el tutorial.",e); }
    }
    static boolean contiene(String id) { return CAPITULOS.stream().anyMatch(c -> c.id().equals(id)); }
    static Capitulo capitulo(String id) { return CAPITULOS.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow(); }
    static boolean habilitado(Capitulo c, String rol, List<String> permisos) {
        return c.roles().contains(rol) && permisos.containsAll(c.requirements().getOrDefault(rol,List.of()));
    }
    static List<Lecciones.Paso> pasos(String rol) {
        return CAPITULOS.stream().filter(c -> c.roles().contains(rol)).map(c -> {
            var opciones = new HashMap<String,Set<String>>();
            for (var f : c.fields()) opciones.put(f.key(),new HashSet<>(f.options().stream().map(Opcion::value).toList()));
            opciones.put(c.id()+"-resultado",Set.of("hecho","explicado"));
            opciones.put(c.id()+"-derivar",Set.of("responsable","omitir"));
            return new Lecciones.Paso(c.id(),Map.copyOf(opciones));
        }).toList();
    }
    static Map<String,String> aplicar(String rol, Lecciones.Paso paso, List<String> permisos,
            Map<String,String> anteriores, Map<String,String> cambios, boolean completar) {
        var c = capitulo(paso.nombre());
        boolean habilitado = habilitado(c,rol,permisos);
        String resultado = c.id()+"-resultado", derivar = c.id()+"-derivar";
        for (var campo : cambios.entrySet()) {
            var valores = paso.opciones().get(campo.getKey());
            if (valores == null || !valores.contains(campo.getValue())) throw Lecciones.invalido("Elegí un dato del ejemplo de este capítulo.");
            if (!habilitado && !Set.of(resultado,derivar).contains(campo.getKey()) || habilitado && campo.getKey().equals(derivar))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Tu cuenta no tiene habilitada esta práctica. Actualizá el recorrido.");
        }
        var datos = new HashMap<>(anteriores); datos.putAll(cambios);
        if (completar || cambios.containsKey(resultado)) {
            boolean correcto = habilitado ? "hecho".equals(datos.get(resultado)) && c.fields().stream().allMatch(f -> f.answer().equals(datos.get(f.key())))
                    : "explicado".equals(datos.get(resultado)) && "responsable".equals(datos.get(derivar));
            if (!correcto) throw Lecciones.invalido("Revisá las indicaciones y comprobá las decisiones antes de continuar.");
        }
        return Map.copyOf(datos);
    }
    static boolean segmento(String rol, Lecciones.Paso paso, List<String> permisos, String id) {
        var c = capitulo(paso.nombre());
        if (Set.of("contexto","datos").contains(id)) return true;
        if (!habilitado(c,rol,permisos)) return id.equals("derivacion");
        return Set.of("resultado","confirmacion").contains(id) || c.fields().stream().anyMatch(f -> f.key().equals(id));
    }
}
