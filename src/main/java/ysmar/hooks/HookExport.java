package ysmar.hooks;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Writes the hooks manifest (schema 1) from the compiled classes and HookTable. build.py runs it after javac:
 *
 *   HookExport <classes directory> <version of this mod> <file with the verified[] records per host> <manifest to write>
 */
public final class HookExport {
    private static final List<String> HOSTS = List.of(HookTable.AR, HookTable.YSM, HookTable.MINECRAFT);
    /** The access flags schema 1 knows; "abstract" is not one of them and is told in HOOKS.md instead. */
    public static final List<String> SCHEMA_FLAGS = List.of("public", "private", "protected", "static", "final");

    private HookExport() {
    }

    public static void main(String[] args) throws IOException {
        List<ClassNode> classes = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of(args[0]))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).sorted().toList()) {
                ClassNode node = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_FRAMES);
                classes.add(node);
            }
        }
        JsonObject verified = JsonParser.parseString(Files.readString(Path.of(args[2]), StandardCharsets.UTF_8)).getAsJsonObject();
        Files.writeString(Path.of(args[3]), manifest(hooks(classes), args[1], verified), StandardCharsets.UTF_8);
    }

    /** Every hook of this mod: those the classes refer to directly, and those of HookTable. */
    public static List<Hook> hooks(Iterable<ClassNode> classes) {
        List<Hook> all = new ArrayList<>(References.scan(classes, HookTable.AR_PACKAGE, HookTable.AR, HookTable.DRAW));
        all.addAll(HookTable.all());
        return all;
    }

    /** The manifest text: hosts in a fixed order, the hooks of each in the order given. */
    public static String manifest(List<Hook> hooks, String version, JsonObject verified) {
        StringBuilder out = new StringBuilder();
        out.append("{\n  \"schema\": 1,\n  \"addon\": ").append(quote(Hooks.ADDON)).append(",\n  \"addonVersion\": ").append(quote(version))
                .append(",\n  \"hosts\": [");
        for (int h = 0; h < HOSTS.size(); h++) {
            String host = HOSTS.get(h);
            out.append(h == 0 ? "\n" : ",\n").append("    {\n      \"modId\": ").append(quote(host)).append(",\n      \"verified\": [");
            JsonArray records = verified.has(host) ? verified.getAsJsonArray(host) : new JsonArray();
            for (int r = 0; r < records.size(); r++) {
                JsonObject record = records.get(r).getAsJsonObject();
                out.append(r == 0 ? "\n" : ",\n").append("        {");
                int field = 0;
                for (String key : List.of("version", "jar", "sha256", "date")) {
                    JsonElement value = record.get(key);
                    out.append(field++ == 0 ? "" : ", ").append(quote(key)).append(": ").append(quote(value == null ? "" : value.getAsString()));
                }
                out.append("}");
            }
            out.append(records.isEmpty() ? "],\n" : "\n      ],\n").append("      \"hooks\": [");
            boolean first = true;
            for (Hook hook : hooks) {
                if (!hook.host().equals(host)) {
                    continue;
                }
                out.append(first ? "\n" : ",\n").append("        ").append(hookJson(hook));
                first = false;
            }
            out.append(first ? "]\n" : "\n      ]\n").append("    }");
        }
        return out.append("\n  ]\n}\n").toString();
    }

    private static String hookJson(Hook hook) {
        StringBuilder out = new StringBuilder("{\"branch\": ").append(quote(hook.branch())).append(", \"kind\": ").append(quote(hook.kind()))
                .append(", \"class\": ").append(quote(hook.owner()));
        if (!hook.name().isEmpty()) {
            out.append(", \"method\": ").append(quote(hook.name()));
        }
        if (!hook.desc().isEmpty()) {
            out.append(", \"desc\": ").append(quote(hook.desc()));
        }
        if (hook.kind().equals("mixin")) {
            out.append(", \"anchors\": []");
        }
        if (!hook.supertypes().isEmpty()) {
            out.append(", \"supertypes\": ").append(array(hook.supertypes()));
        }
        if (!hook.members().isEmpty()) {
            out.append(", \"members\": [");
            for (int m = 0; m < hook.members().size(); m++) {
                Hook.Member member = hook.members().get(m);
                out.append(m == 0 ? "" : ", ").append("{\"kind\": ").append(quote(member.kind())).append(", \"owner\": ").append(quote(member.owner()))
                        .append(", \"name\": ").append(quote(member.name())).append(", \"desc\": ").append(quote(member.desc()));
                List<String> access = schemaAccess(member);
                if (!access.isEmpty()) {
                    out.append(", \"access\": ").append(array(access));
                }
                out.append("}");
            }
            out.append("]");
        }
        return out.append("}").toString();
    }

    /** The access flags of the member the manifest can say, in their order. */
    public static List<String> schemaAccess(Hook.Member member) {
        List<String> access = new ArrayList<>();
        for (String flag : member.access()) {
            if (SCHEMA_FLAGS.contains(flag.startsWith("!") ? flag.substring(1) : flag)) {
                access.add(flag);
            }
        }
        return access;
    }

    private static String array(List<String> values) {
        StringBuilder out = new StringBuilder("[");
        for (int index = 0; index < values.size(); index++) {
            out.append(index == 0 ? "" : ", ").append(quote(values.get(index)));
        }
        return out.append("]").toString();
    }

    private static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20 || c > 0x7e) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
