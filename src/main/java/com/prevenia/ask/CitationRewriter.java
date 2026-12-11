package com.prevenia.ask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convierte los marcadores que escribe el modelo ("[F2]") en citas reales ("[documento, p. N]") y
 * calcula la lista de fuentes.
 * <p>
 * El modelo solo elige QUÉ fragmento respalda cada frase. El texto de la cita sale de los metadatos del
 * fragmento, y un marcador que no corresponde a ningún fragmento entregado (un "[F9]" inventado) se descarta.
 * <p>
 * Si el modelo no escribe ningún marcador válido, la lista de fuentes se rellena con todos los fragmentos
 * consultados: es menos precisa, pero nunca inventa una fuente.
 */
final class CitationRewriter {

    record Result(String text, List<Citation> citations) {
    }

    /** Un grupo entre corchetes, con el espacio previo opcional que se reconstruye al reescribir. */
    private static final Pattern BRACKET_GROUP = Pattern.compile("\\s?\\[([^\\[\\]]*)]");
    private static final Pattern REFERENCE = Pattern.compile("F(\\d+)", Pattern.CASE_INSENSITIVE);
    /** La misma cita escrita varias veces seguidas (dos fragmentos de la misma página). */
    private static final Pattern REPEATED_LABEL = Pattern.compile("(\\[[^\\[\\]]+, p\\. \\d+])(?: \\1)+");

    /** Una cita ya reescrita, con el espacio previo que se quita junto con ella. */
    private static final Pattern REWRITTEN_LABEL = Pattern.compile("\\s?(\\[[^\\[\\]]+, p\\. \\d+])");

    private CitationRewriter() {
    }

    /**
     * Quita las citas que ya aparecieron antes en el mismo párrafo ({@code seen} las recuerda y se va rellenando).
     * El modelo pone un marcador tras cada elemento de una lista, y diez veces seguidas la misma página
     * hace ilegible la respuesta. Cada fuente distinta sigue apareciendo, y en cada párrafo nuevo se vuelve a citar.
     */
    static String dropRepeatedLabels(String text, Set<String> seen) {
        Matcher matcher = REWRITTEN_LABEL.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            boolean firstTime = seen.add(matcher.group(1));
            matcher.appendReplacement(result, Matcher.quoteReplacement(firstTime ? matcher.group() : ""));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** Un párrafo termina en una línea en blanco: los elementos de una lista (una línea cada uno) comparten párrafo. */
    private static String dropRepeatedLabelsPerParagraph(String text) {
        List<String> lines = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String line : text.split("\n", -1)) {
            if (line.isBlank()) {
                seen.clear();
            }
            lines.add(dropRepeatedLabels(line, seen));
        }
        return String.join("\n", lines);
    }

    static Result rewrite(String answer, List<Fragment> fragments) {
        Map<String, Fragment> cited = new LinkedHashMap<>();
        Matcher matcher = BRACKET_GROUP.matcher(answer);
        StringBuilder text = new StringBuilder();

        while (matcher.find()) {
            String inside = matcher.group(1);
            if (!isReferenceGroup(inside)) {
                matcher.appendReplacement(text, Matcher.quoteReplacement(matcher.group()));
                continue;
            }
            Set<String> labels = new LinkedHashSet<>();
            Matcher reference = REFERENCE.matcher(inside);
            while (reference.find()) {
                int number = Integer.parseInt(reference.group(1));
                if (number >= 1 && number <= fragments.size()) {
                    Fragment fragment = fragments.get(number - 1);
                    labels.add(fragment.inlineLabel());
                    cited.putIfAbsent(fragment.sourceKey(), fragment);
                }
            }
            String replacement = labels.isEmpty() ? "" : " " + String.join(" ", labels);
            matcher.appendReplacement(text, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(text);

        if (cited.isEmpty()) {
            for (Fragment fragment : fragments) {
                cited.putIfAbsent(fragment.sourceKey(), fragment);
            }
        }
        List<Citation> citations = new ArrayList<>();
        cited.values().forEach(fragment -> citations.add(fragment.citation()));
        String collapsed = REPEATED_LABEL.matcher(text.toString().strip()).replaceAll("$1");
        String finalText = dropRepeatedLabelsPerParagraph(collapsed);
        return new Result(finalText, citations);
    }

    /** Es un grupo de referencias si, quitando los "F<n>", solo quedan separadores (espacios, comas, "y"). */
    private static boolean isReferenceGroup(String inside) {
        return REFERENCE.matcher(inside).find()
                && REFERENCE.matcher(inside).replaceAll("").matches("[\\s,;y]*");
    }
}
