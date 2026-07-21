package io.springagentops.sdk.internal;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

final class CompiledJsonPath {

    private final List<Segment> segments;

    private CompiledJsonPath(List<Segment> segments) {
        this.segments = List.copyOf(segments);
    }

    static CompiledJsonPath compile(String expression) {
        if (expression == null || !expression.startsWith("$") || expression.length() == 1) {
            throw new IllegalArgumentException("Invalid JSON Path");
        }
        List<Segment> segments = new ArrayList<>();
        int cursor = 1;
        while (cursor < expression.length()) {
            char marker = expression.charAt(cursor);
            if (marker == '.') {
                int start = ++cursor;
                while (cursor < expression.length()
                        && expression.charAt(cursor) != '.'
                        && expression.charAt(cursor) != '[') {
                    cursor++;
                }
                if (start == cursor) {
                    throw new IllegalArgumentException("Invalid JSON Path");
                }
                segments.add(Segment.property(expression.substring(start, cursor)));
            }
            else if (marker == '[') {
                int end = expression.indexOf(']', cursor);
                if (end < 0) {
                    throw new IllegalArgumentException("Invalid JSON Path");
                }
                String selector = expression.substring(cursor + 1, end);
                if ("*".equals(selector)) {
                    segments.add(Segment.wildcard());
                }
                else if (selector.matches("[0-9]+")) {
                    segments.add(Segment.index(Integer.parseInt(selector)));
                }
                else if (selector.length() >= 2
                        && ((selector.startsWith("'") && selector.endsWith("'"))
                        || (selector.startsWith("\"") && selector.endsWith("\"")))) {
                    segments.add(Segment.property(selector.substring(1, selector.length() - 1)));
                }
                else {
                    throw new IllegalArgumentException("Invalid JSON Path");
                }
                cursor = end + 1;
            }
            else {
                throw new IllegalArgumentException("Invalid JSON Path");
            }
        }
        return new CompiledJsonPath(segments);
    }

    void redact(JsonNode root, String replacement) {
        redact(root, 0, replacement);
    }

    private void redact(JsonNode current, int offset, String replacement) {
        Segment segment = segments.get(offset);
        boolean terminal = offset == segments.size() - 1;
        if (segment.kind() == Kind.PROPERTY && current instanceof ObjectNode object) {
            JsonNode child = object.get(segment.property());
            if (child == null) {
                return;
            }
            if (terminal) {
                object.set(segment.property(), TextNode.valueOf(replacement));
            }
            else {
                redact(child, offset + 1, replacement);
            }
        }
        else if (segment.kind() == Kind.INDEX && current instanceof ArrayNode array
                && segment.index() < array.size()) {
            if (terminal) {
                array.set(segment.index(), TextNode.valueOf(replacement));
            }
            else {
                redact(array.get(segment.index()), offset + 1, replacement);
            }
        }
        else if (segment.kind() == Kind.WILDCARD && current instanceof ArrayNode array) {
            for (int index = 0; index < array.size(); index++) {
                if (terminal) {
                    array.set(index, TextNode.valueOf(replacement));
                }
                else {
                    redact(array.get(index), offset + 1, replacement);
                }
            }
        }
    }

    private enum Kind {
        PROPERTY,
        INDEX,
        WILDCARD
    }

    private record Segment(Kind kind, String property, int index) {

        private static Segment property(String name) {
            return new Segment(Kind.PROPERTY, name, -1);
        }

        private static Segment index(int index) {
            return new Segment(Kind.INDEX, null, index);
        }

        private static Segment wildcard() {
            return new Segment(Kind.WILDCARD, null, -1);
        }
    }
}
