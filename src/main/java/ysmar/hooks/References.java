package ysmar.hooks;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every class, field and method of a package of another mod that compiled classes refer to: the hooks of a host
 * whose classes the code names directly. build.py writes them into the manifest; the game checks that list.
 */
public final class References {
    private References() {
    }

    /** The hooks on classes whose internal names start with `prefix`, sorted: classes first, then members. */
    public static List<Hook> scan(Iterable<ClassNode> classes, String prefix, String host, String branch) {
        Map<String, Hook> found = new TreeMap<>();
        for (ClassNode node : classes) {
            Collector collector = new Collector(prefix, host, branch, found);
            collector.name(node.superName);
            if (node.interfaces != null) {
                node.interfaces.forEach(collector::name);
            }
            collector.name(node.outerClass);
            collector.signature(node.signature);
            if (node.innerClasses != null) {
                for (InnerClassNode inner : node.innerClasses) {
                    collector.name(inner.name);
                    collector.name(inner.outerName);
                }
            }
            for (FieldNode field : node.fields) {
                collector.descriptor(field.desc);
                collector.signature(field.signature);
            }
            for (MethodNode method : node.methods) {
                collector.descriptor(method.desc);
                collector.signature(method.signature);
                if (method.exceptions != null) {
                    method.exceptions.forEach(collector::name);
                }
                if (method.localVariables != null) {
                    for (LocalVariableNode local : method.localVariables) {
                        collector.descriptor(local.desc);
                        collector.signature(local.signature);
                    }
                }
                for (TryCatchBlockNode block : method.tryCatchBlocks) {
                    collector.name(block.type);
                }
                for (AbstractInsnNode instruction : method.instructions) {
                    collector.instruction(instruction);
                }
            }
        }
        List<Hook> hooks = new ArrayList<>(found.values());
        return List.copyOf(hooks);
    }

    private static final class Collector {
        private static final Pattern OBJECT_TYPE = Pattern.compile("L([^;<]+)[;<]");

        private final String prefix;
        private final String host;
        private final String branch;
        private final Map<String, Hook> found;

        Collector(String prefix, String host, String branch, Map<String, Hook> found) {
            this.prefix = prefix;
            this.host = host;
            this.branch = branch;
            this.found = found;
        }

        void instruction(AbstractInsnNode instruction) {
            if (instruction instanceof TypeInsnNode type) {
                name(type.desc);
            } else if (instruction instanceof FieldInsnNode field) {
                boolean isStatic = field.getOpcode() == Opcodes.GETSTATIC || field.getOpcode() == Opcodes.PUTSTATIC;
                member("field", field.owner, field.name, field.desc, isStatic);
                descriptor(field.desc);
            } else if (instruction instanceof MethodInsnNode method) {
                member("method", method.owner, method.name, method.desc, method.getOpcode() == Opcodes.INVOKESTATIC);
                descriptor(method.desc);
            } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                descriptor(dynamic.desc);
                handle(dynamic.bsm);
                for (Object argument : dynamic.bsmArgs) {
                    constant(argument);
                }
            } else if (instruction instanceof LdcInsnNode ldc) {
                constant(ldc.cst);
            } else if (instruction instanceof MultiANewArrayInsnNode array) {
                descriptor(array.desc);
            }
        }

        void constant(Object value) {
            if (value instanceof Type type) {
                descriptor(type.getDescriptor());
            } else if (value instanceof Handle handle) {
                handle(handle);
            }
        }

        void handle(Handle handle) {
            boolean field = handle.getTag() <= Opcodes.H_PUTSTATIC;
            boolean isStatic = handle.getTag() == Opcodes.H_GETSTATIC || handle.getTag() == Opcodes.H_PUTSTATIC || handle.getTag() == Opcodes.H_INVOKESTATIC;
            member(field ? "field" : "method", handle.getOwner(), handle.getName(), handle.getDesc(), isStatic);
            descriptor(handle.getDesc());
        }

        /** A class by internal name, or an array type: its element class. */
        void name(String name) {
            if (name == null) {
                return;
            }
            if (name.startsWith("[")) {
                descriptor(name);
                return;
            }
            if (name.startsWith(prefix)) {
                found.putIfAbsent("0 " + name, Hook.type(host, branch, name));
            }
        }

        void descriptor(String descriptor) {
            if (descriptor == null) {
                return;
            }
            Matcher matcher = OBJECT_TYPE.matcher(descriptor);
            while (matcher.find()) {
                name(matcher.group(1));
            }
        }

        void signature(String signature) {
            descriptor(signature);
        }

        void member(String kind, String owner, String name, String desc, boolean isStatic) {
            if (owner.startsWith("[")) {
                descriptor(owner);
                return;
            }
            name(owner);
            if (owner.startsWith(prefix)) {
                List<String> access = isStatic ? List.of("static") : List.of();
                Hook hook = kind.equals("field") ? Hook.field(host, branch, owner, name, desc, access) : Hook.method(host, branch, owner, name, desc, access);
                found.putIfAbsent("1 " + owner + " " + name + " " + desc + " " + kind, hook);
            }
        }
    }
}
