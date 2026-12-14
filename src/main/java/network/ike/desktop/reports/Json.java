/*
 * Copyright © 2026 IKE Network (support@ike.network)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.desktop.reports;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The JSON GitHub's answers and requests are written in, read into plain values and written from them, so the
 * library needs no JSON library: an object is a {@code Map<String, Object>} in the order of its members, an array
 * a {@code List<Object>}, a number a {@code Long} when it is whole and a {@code Double} otherwise, and a string,
 * a boolean or {@code null} itself.
 */
final class Json {

    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    /**
     * Reads a JSON document.
     *
     * @param text the document
     * @return its value
     * @throws IllegalArgumentException if the text is not JSON
     */
    static Object read(String text) {
        Json json = new Json(text);
        json.skipSpace();
        Object value = json.value();
        json.skipSpace();
        if (json.at != text.length()) {
            throw json.fault("more text after the value");
        }
        return value;
    }

    /**
     * Reads a JSON document that is an object.
     *
     * @param text the document
     * @return its members
     * @throws IllegalArgumentException if the text is not a JSON object
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> object(String text) {
        if (read(text) instanceof Map<?, ?> members) {
            return (Map<String, Object>) members;
        }
        throw new IllegalArgumentException("Not a JSON object");
    }

    /**
     * Reads a JSON document that is an array of objects, as GitHub's lists are.
     *
     * @param text the document
     * @return its objects; a value that is not an object is left out
     * @throws IllegalArgumentException if the text is not a JSON array
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> objects(String text) {
        if (!(read(text) instanceof List<?> values)) {
            throw new IllegalArgumentException("Not a JSON array");
        }
        List<Map<String, Object>> objects = new ArrayList<>();
        for (Object value : values) {
            if (value instanceof Map<?, ?> members) {
                objects.add((Map<String, Object>) members);
            }
        }
        return objects;
    }

    /**
     * A member's value as text.
     *
     * @param members an object
     * @param name    the member
     * @return its text, a number's digits, or the empty string when it is missing or {@code null}
     */
    static String text(Map<String, Object> members, String name) {
        Object value = members.get(name);
        return value == null ? "" : value.toString();
    }

    /**
     * A member's value as a whole number.
     *
     * @param members  an object
     * @param name     the member
     * @param fallback the number when the member is missing or not a number
     * @return the number
     */
    static long number(Map<String, Object> members, String name, long fallback) {
        return members.get(name) instanceof Number number ? number.longValue() : fallback;
    }

    /**
     * A member that is an object.
     *
     * @param members an object
     * @param name    the member
     * @return its members, or none when it is missing or not an object
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> member(Map<String, Object> members, String name) {
        return members.get(name) instanceof Map<?, ?> inner ? (Map<String, Object>) inner : Map.of();
    }

    /**
     * Writes a value as JSON.
     *
     * @param value a map with string keys, a list, a string, a number, a boolean or {@code null}
     * @return the JSON text
     */
    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        switch (value) {
            case null -> out.append("null");
            case String string -> string(string, out);
            case Boolean bool -> out.append(bool);
            case Long whole -> out.append(whole);
            case Integer whole -> out.append(whole);
            case Number number -> out.append(number.doubleValue());
            case Map<?, ?> members -> {
                out.append('{');
                boolean first = true;
                for (Map.Entry<?, ?> member : members.entrySet()) {
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    string(String.valueOf(member.getKey()), out);
                    out.append(':');
                    write(member.getValue(), out);
                }
                out.append('}');
            }
            case List<?> values -> {
                out.append('[');
                for (int index = 0; index < values.size(); index++) {
                    if (index > 0) {
                        out.append(',');
                    }
                    write(values.get(index), out);
                }
                out.append(']');
            }
            default -> string(value.toString(), out);
        }
    }

    private static void string(String string, StringBuilder out) {
        out.append('"');
        for (int index = 0; index < string.length(); index++) {
            char c = string.charAt(index);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append("\\u%04x".formatted((int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private Object value() {
        char c = peek();
        return switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> number();
        };
    }

    private Map<String, Object> object() {
        at++;
        Map<String, Object> members = new LinkedHashMap<>();
        skipSpace();
        if (peek() == '}') {
            at++;
            return members;
        }
        while (true) {
            skipSpace();
            if (peek() != '"') {
                throw fault("a member's name");
            }
            String name = string();
            skipSpace();
            expect(':');
            skipSpace();
            members.put(name, value());
            skipSpace();
            char next = peek();
            at++;
            if (next == '}') {
                return members;
            }
            if (next != ',') {
                throw fault("',' or '}'");
            }
        }
    }

    private List<Object> array() {
        at++;
        List<Object> values = new ArrayList<>();
        skipSpace();
        if (peek() == ']') {
            at++;
            return values;
        }
        while (true) {
            skipSpace();
            values.add(value());
            skipSpace();
            char next = peek();
            at++;
            if (next == ']') {
                return values;
            }
            if (next != ',') {
                throw fault("',' or ']'");
            }
        }
    }

    private String string() {
        at++;
        StringBuilder out = new StringBuilder();
        while (true) {
            if (at >= text.length()) {
                throw fault("the end of a string");
            }
            char c = text.charAt(at++);
            if (c == '"') {
                return out.toString();
            }
            if (c != '\\') {
                out.append(c);
                continue;
            }
            char escaped = peek();
            at++;
            switch (escaped) {
                case '"', '\\', '/' -> out.append(escaped);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (at + 4 > text.length()) {
                        throw fault("four hex digits");
                    }
                    try {
                        out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                    } catch (NumberFormatException notHex) {
                        throw fault("four hex digits");
                    }
                    at += 4;
                }
                default -> throw fault("an escape");
            }
        }
    }

    private Object literal(String word, Object value) {
        if (!text.startsWith(word, at)) {
            throw fault(word);
        }
        at += word.length();
        return value;
    }

    private Number number() {
        int start = at;
        while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) {
            at++;
        }
        String digits = text.substring(start, at);
        if (digits.isEmpty()) {
            throw fault("a value");
        }
        try {
            boolean whole = digits.indexOf('.') < 0 && digits.indexOf('e') < 0 && digits.indexOf('E') < 0;
            return whole ? (Number) Long.parseLong(digits) : (Number) Double.parseDouble(digits);
        } catch (NumberFormatException notANumber) {
            at = start;
            throw fault("a number");
        }
    }

    private void skipSpace() {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
    }

    private char peek() {
        if (at >= text.length()) {
            throw fault("more text");
        }
        return text.charAt(at);
    }

    private void expect(char c) {
        if (peek() != c) {
            throw fault("'" + c + "'");
        }
        at++;
    }

    private IllegalArgumentException fault(String expected) {
        return new IllegalArgumentException("Not JSON: expected " + expected + " at character " + at);
    }
}
