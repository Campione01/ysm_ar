package ysmar.hooks;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Type;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The hooks of this mod at run time: the manifest in its own jar, the checks of a branch's hooks, the one WARN line
 * per missing hook and the one INFO line with the result.
 */
public final class Hooks {
    public static final String ADDON = "ysm_ar";
    public static final String MANIFEST = "META-INF/hooks/" + ADDON + ".json";

    private static final Logger LOGGER = LogManager.getLogger(ADDON);
    private static final Set<String> WRITTEN = ConcurrentHashMap.newKeySet();
    /** Per host: "n/m" or a word, for the INFO line. */
    private static final Map<String, String> RESULTS = new TreeMap<>();
    private static volatile List<Hook> manifest;
    private static boolean informed;

    private Hooks() {
    }

    /** The WARN line of a missing hook. */
    public static String line(Hook hook, String missing) {
        return "[" + ADDON + "] hook unavailable: " + hook.branch() + " -> " + hook.head() + " (" + missing + ")";
    }

    /** Writes the WARN line of a missing hook, once per session. */
    public static void warn(Hook hook, String missing) {
        write(line(hook, missing));
    }

    /**
     * The last net: a branch whose hooks were all there met a class or member that is not, as the Java VM tells it.
     * One WARN line in the same form, for the hook of the manifest the error names.
     */
    public static void warnLinkage(String host, String branch, Throwable error) {
        write(linkageLine(host, branch, manifest(host), error));
    }

    /**
     * The WARN line for a linkage error: that of the hook among `hooks` (of the branch) whose member or class the Java
     * VM names, the member before its class; else the host as the head, with the error in the parenthesis.
     */
    public static String linkageLine(String host, String branch, List<Hook> hooks, Throwable error) {
        String message = error.getMessage() == null ? "" : error.getMessage().strip();
        String mapped;
        try {
            mapped = mapped(branch, hooks, message.replace('/', '.'));
        } catch (RuntimeException unreadable) {
            // A manifest entry that cannot be read as a descriptor: this last net still writes its line.
            mapped = null;
        }
        return mapped != null ? mapped
                : "[" + ADDON + "] hook unavailable: " + branch + " -> " + host + " (" + error.getClass().getSimpleName() + (message.isEmpty() ? "" : ": " + message) + ")";
    }

    /** The WARN line of the hook the message names, or null. */
    private static String mapped(String branch, List<Hook> hooks, String text) {
        for (Hook hook : hooks) {
            if (hook.branch().equals(branch)) {
                for (Hook.Member member : hook.members()) {
                    if (names(text, member)) {
                        return line(hook, member.toString());
                    }
                }
            }
        }
        for (Hook hook : hooks) {
            // A class that is gone: NoClassDefFoundError gives its name alone.
            if (hook.branch().equals(branch) && text.equals(hook.owner().replace('/', '.'))) {
                return line(hook, "class " + hook.owner());
            }
        }
        return null;
    }

    /**
     * Whether the message of the Java VM names the member: a method as 'void a.b.C.name(int, a.b.D)', a field as
     * "Class a.b.C does not have member field 'a.b.D NAME'".
     */
    private static boolean names(String text, Hook.Member member) {
        String owner = member.owner().replace('/', '.');
        if (member.kind().equals("method")) {
            List<String> arguments = new ArrayList<>();
            for (Type argument : Type.getArgumentTypes(member.desc())) {
                arguments.add(argument.getClassName());
            }
            return text.contains(Type.getReturnType(member.desc()).getClassName() + " " + owner + "." + member.name() + "(" + String.join(", ", arguments) + ")");
        }
        return names(text, member.owner()) && text.contains("'" + Type.getType(member.desc()).getClassName() + " " + member.name() + "'");
    }

    /** Whether the message names the class, as a whole name and not as the start of a longer one. */
    private static boolean names(String text, String internalName) {
        String name = internalName.replace('/', '.');
        for (int at = text.indexOf(name); at >= 0; at = text.indexOf(name, at + 1)) {
            int end = at + name.length();
            boolean before = at == 0 || !Character.isJavaIdentifierPart(text.charAt(at - 1)) && text.charAt(at - 1) != '.';
            boolean after = end == text.length() || !Character.isJavaIdentifierPart(text.charAt(end)) && text.charAt(end) != '.';
            if (before && after) {
                return true;
            }
        }
        return false;
    }

    private static void write(String line) {
        if (WRITTEN.add(line)) {
            LOGGER.warn("{}", line);
        }
    }

    /**
     * Looks at every hook and writes a WARN line for each one that is missing. Returns the missing hooks, or null when
     * the class files could not be read at all, which is not the same as a hook being gone.
     */
    public static List<Hook> check(List<Hook> hooks, Guard.ClassSource classes) {
        List<Hook> missing = new ArrayList<>();
        try {
            for (Hook hook : hooks) {
                String gone = Guard.missing(hook, classes);
                if (gone != null) {
                    missing.add(hook);
                    warn(hook, gone);
                }
            }
        } catch (Exception | LinkageError unreadable) {
            LOGGER.warn("[{}] the hooks could not be checked before use: {}", ADDON, unreadable.toString());
            return null;
        }
        return missing;
    }

    /** Notes the result for one host for the INFO line: how many of its hooks are there, or why none were looked at. */
    public static synchronized void result(String host, String result) {
        RESULTS.put(host, result);
    }

    public static synchronized String result(String host) {
        return RESULTS.get(host);
    }

    /** The one INFO line with the result of the checks, written once. */
    public static synchronized void inform() {
        if (informed) {
            return;
        }
        informed = true;
        StringBuilder text = new StringBuilder();
        for (String host : List.of(HookTable.AR, HookTable.YSM, HookTable.MINECRAFT)) {
            text.append(text.length() == 0 ? "" : ", ").append(host).append(' ').append(RESULTS.getOrDefault(host, "not checked"));
        }
        LOGGER.info("[{}] hooks: {} ({})", ADDON, text, MANIFEST);
    }

    /** The hooks of one host as the manifest of this jar lists them; empty when it cannot be read. */
    public static List<Hook> manifest(String host) {
        List<Hook> all = manifest;
        if (all == null) {
            all = read();
            manifest = all;
        }
        List<Hook> ofHost = new ArrayList<>();
        for (Hook hook : all) {
            if (hook.host().equals(host)) {
                ofHost.add(hook);
            }
        }
        return ofHost;
    }

    private static List<Hook> read() {
        try (InputStream in = Hooks.class.getResourceAsStream("/" + MANIFEST)) {
            if (in == null) {
                LOGGER.warn("[{}] {} is missing from the jar: no hook can be checked", ADDON, MANIFEST);
                return List.of();
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return parse(JsonParser.parseReader(reader).getAsJsonObject());
            }
        } catch (Exception | LinkageError unreadable) {
            LOGGER.warn("[{}] {} cannot be read: {}", ADDON, MANIFEST, unreadable.toString());
            return List.of();
        }
    }

    /** The hooks of a manifest of schema 1. */
    public static List<Hook> parse(JsonObject manifest) {
        List<Hook> hooks = new ArrayList<>();
        for (JsonElement hostElement : manifest.getAsJsonArray("hosts")) {
            JsonObject host = hostElement.getAsJsonObject();
            String modId = host.get("modId").getAsString();
            for (JsonElement hookElement : host.getAsJsonArray("hooks")) {
                JsonObject hook = hookElement.getAsJsonObject();
                List<Hook.Member> members = new ArrayList<>();
                JsonArray memberArray = hook.has("members") ? hook.getAsJsonArray("members") : new JsonArray();
                for (JsonElement memberElement : memberArray) {
                    JsonObject member = memberElement.getAsJsonObject();
                    members.add(new Hook.Member(member.get("kind").getAsString(), member.get("owner").getAsString(), member.get("name").getAsString(),
                            member.get("desc").getAsString(), strings(member, "access")));
                }
                hooks.add(new Hook(modId, hook.get("branch").getAsString(), hook.get("kind").getAsString(), hook.get("class").getAsString(),
                        text(hook, "method"), text(hook, "desc"), members, strings(hook, "supertypes")));
            }
        }
        return List.copyOf(hooks);
    }

    /** A hook on a class leaves method and desc out, one on an attachment type desc. */
    private static String text(JsonObject hook, String key) {
        return hook.has(key) ? hook.get(key).getAsString() : "";
    }

    private static List<String> strings(JsonObject object, String key) {
        List<String> values = new ArrayList<>();
        if (object.has(key)) {
            object.getAsJsonArray(key).forEach(value -> values.add(value.getAsString()));
        }
        return values;
    }
}
