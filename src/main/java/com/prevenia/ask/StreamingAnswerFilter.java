package com.prevenia.ask;

import java.util.List;

/**
 * Limpia al vuelo el texto que va llegando del modelo, trozo a trozo:
 * <ul>
 *   <li>descarta el bloque {@code <think>...</think>} (razonamiento interno de algunos modelos);</li>
 *   <li>retiene un grupo entre corchetes hasta que se cierra y lo reescribe ("[F1]" pasa a
 *       "[documento, p. N]"), para que el usuario nunca vea el marcador interno.</li>
 * </ul>
 * Un trozo puede cortar una etiqueta o un corchete por la mitad ("&lt;thi", "[F"), así que lo dudoso
 * se guarda y se decide cuando llega más texto. Una instancia por respuesta: tiene estado.
 */
final class StreamingAnswerFilter {

    private static final String THINK_OPEN = "<think>";
    private static final String THINK_CLOSE = "</think>";
    /** Un corchete que no se cierra en tantos caracteres no es una cita: se deja pasar tal cual. */
    private static final int MAX_BRACKET_LENGTH = 60;

    private final List<Fragment> fragments;
    private final StringBuilder pending = new StringBuilder();
    private boolean insideThinking;

    StreamingAnswerFilter(List<Fragment> fragments) {
        this.fragments = fragments;
    }

    /** Recibe un trozo y devuelve lo que ya se puede enseñar al usuario (puede ser vacío). */
    String accept(String chunk) {
        pending.append(chunk);
        return drain(false);
    }

    /** Al terminar el stream: lo que quedaba retenido ya no va a completarse, se suelta. */
    String finish() {
        return drain(true);
    }

    private String drain(boolean last) {
        StringBuilder out = new StringBuilder();
        while (!pending.isEmpty()) {
            if (insideThinking) {
                int end = pending.indexOf(THINK_CLOSE);
                if (end >= 0) {
                    pending.delete(0, end + THINK_CLOSE.length());
                    insideThinking = false;
                    continue;
                }
                // Sigue dentro del razonamiento: se descarta, salvo un posible "</thi" cortado al final.
                int keep = last ? 0 : partialSuffix(pending, THINK_CLOSE);
                pending.delete(0, pending.length() - keep);
                break;
            }
            int special = firstSpecial();
            if (special < 0) {
                out.append(pending);
                pending.setLength(0);
                break;
            }
            out.append(pending, 0, special);
            pending.delete(0, special);

            if (pending.charAt(0) == '<') {
                if (startsWith(pending, THINK_OPEN)) {
                    pending.delete(0, THINK_OPEN.length());
                    insideThinking = true;
                } else if (!last && THINK_OPEN.startsWith(pending.toString())) {
                    break; // podría ser el principio de "<think>": esperar más texto
                } else {
                    out.append(pending.charAt(0));
                    pending.deleteCharAt(0);
                }
            } else if (!releaseBracket(out, last)) {
                break;
            }
        }
        return out.toString();
    }

    /** Devuelve false si hay que esperar más texto para decidir. */
    private boolean releaseBracket(StringBuilder out, boolean last) {
        int close = pending.indexOf("]");
        boolean closedInTime = close > 0 && close < MAX_BRACKET_LENGTH;
        if (closedInTime) {
            String group = pending.substring(0, close + 1);
            pending.delete(0, close + 1);
            out.append(CitationRewriter.rewrite(group, fragments).text());
            return true;
        }
        if (!last && close < 0 && pending.length() < MAX_BRACKET_LENGTH) {
            return false;
        }
        out.append(pending.charAt(0));
        pending.deleteCharAt(0);
        return true;
    }

    private int firstSpecial() {
        int lt = pending.indexOf("<");
        int bracket = pending.indexOf("[");
        if (lt < 0) {
            return bracket;
        }
        return bracket < 0 ? lt : Math.min(lt, bracket);
    }

    private static boolean startsWith(StringBuilder text, String prefix) {
        return text.length() >= prefix.length() && text.substring(0, prefix.length()).equals(prefix);
    }

    /** Longitud del mayor sufijo de {@code text} que es prefijo de {@code tag}. */
    private static int partialSuffix(StringBuilder text, String tag) {
        for (int length = Math.min(tag.length() - 1, text.length()); length > 0; length--) {
            if (tag.startsWith(text.substring(text.length() - length))) {
                return length;
            }
        }
        return 0;
    }
}
