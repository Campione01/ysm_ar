package ysmar.hooks;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Whether a hook is there, from class files read without loading a class. */
public final class Guard {
    /** Hands out the class file of a class by its internal name; null when there is none. */
    public interface ClassSource {
        ClassNode get(String internalName) throws Exception;
    }

    private Guard() {
    }

    /** The access flags a member may ask for, each also with "!" in front for "not". */
    private static final Map<String, Integer> FLAGS = Map.of("public", Opcodes.ACC_PUBLIC, "private", Opcodes.ACC_PRIVATE,
            "protected", Opcodes.ACC_PROTECTED, "static", Opcodes.ACC_STATIC, "final", Opcodes.ACC_FINAL, "abstract", Opcodes.ACC_ABSTRACT);

    /**
     * What is missing of the hook, as the parenthesis of its WARN line says it ("class a/b/C", "method a/b/C#name desc",
     * "supertype a/b/S of class a/b/C"), or null when everything the hook needs is there. A hook in a registry is not
     * looked at here.
     */
    public static String missing(Hook hook, ClassSource classes) throws Exception {
        ClassNode owner = classes.get(hook.owner());
        if (owner == null) {
            return "class " + hook.owner();
        }
        if (HookTable.isRegistryEntry(hook)) {
            return null;
        }
        if (hook.host().equals(HookTable.YSM) && (owner.access & Opcodes.ACC_PUBLIC) == 0) {
            // The take-over can only use public classes of Yes Steve Model, and so their members.
            return "class " + hook.owner();
        }
        String supertype = missingSupertype(owner, hook.supertypes(), classes);
        if (supertype != null) {
            return "supertype " + supertype + " of class " + hook.owner();
        }
        if (hook.kind().equals("mixin")) {
            for (MethodNode method : owner.methods) {
                if (method.name.equals(hook.name()) && method.desc.equals(hook.desc())) {
                    return null;
                }
            }
            return "method " + hook.owner() + "#" + hook.name() + " " + hook.desc();
        }
        for (Hook.Member member : hook.members()) {
            if (!present(member, classes)) {
                return classes.get(member.owner()) == null ? "class " + member.owner() : member.toString();
            }
        }
        return null;
    }

    /**
     * The first of the supertypes the class does not extend or implement, or null. A class counts by the name its
     * subclass gives, also when its own class file is not there to look further up.
     */
    private static String missingSupertype(ClassNode type, List<String> supertypes, ClassSource classes) throws Exception {
        if (supertypes.isEmpty()) {
            return null;
        }
        Set<String> seen = new HashSet<>();
        Deque<String> next = new ArrayDeque<>(type.interfaces);
        if (type.superName != null) {
            next.add(type.superName);
        }
        while (!next.isEmpty()) {
            String name = next.poll();
            if (!seen.add(name)) {
                continue;
            }
            ClassNode node = classes.get(name);
            if (node != null) {
                next.addAll(node.interfaces);
                if (node.superName != null) {
                    next.add(node.superName);
                }
            }
        }
        for (String supertype : supertypes) {
            if (!seen.contains(supertype)) {
                return supertype;
            }
        }
        return null;
    }

    /**
     * The member in its class or in what that class extends or implements, the way the Java VM resolves a reference to
     * it; a constructor only in the class itself. Its access has to be what the member asks for.
     */
    private static boolean present(Hook.Member member, ClassSource classes) throws Exception {
        Deque<String> next = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        next.add(member.owner());
        boolean field = member.kind().equals("field");
        while (!next.isEmpty()) {
            String name = next.poll();
            if (!seen.add(name)) {
                continue;
            }
            ClassNode node = classes.get(name);
            if (node == null) {
                continue;
            }
            if (field) {
                for (FieldNode candidate : node.fields) {
                    if (candidate.name.equals(member.name()) && candidate.desc.equals(member.desc())) {
                        return fits(candidate.access, node, member);
                    }
                }
            } else {
                for (MethodNode candidate : node.methods) {
                    if (candidate.name.equals(member.name()) && candidate.desc.equals(member.desc())) {
                        return fits(candidate.access, node, member);
                    }
                }
            }
            if (member.name().equals("<init>")) {
                return false;
            }
            if (node.superName != null) {
                next.add(node.superName);
            }
            next.addAll(node.interfaces);
        }
        return false;
    }

    /**
     * Each flag of the member's access, as Members.method asks it at run time: "public" also of the class that declares
     * the member, "abstract" only of a member declared in its owner itself.
     */
    private static boolean fits(int access, ClassNode declaring, Hook.Member member) {
        for (String flag : member.access()) {
            boolean not = flag.startsWith("!");
            String name = not ? flag.substring(1) : flag;
            if (((access & FLAGS.get(name)) != 0) == not) {
                return false;
            }
            if (!not && name.equals("public") && (declaring.access & Opcodes.ACC_PUBLIC) == 0) {
                return false;
            }
            if (!not && name.equals("abstract") && !declaring.name.equals(member.owner())) {
                return false;
            }
        }
        return true;
    }
}
