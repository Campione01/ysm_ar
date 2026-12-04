package ysmar.hooks;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Where the class files of a host come from at run time. */
public final class Sources {
    private Sources() {
    }

    /**
     * The class files in the jar of an installed mod, read from the mod file the loader holds: no class is loaded.
     * Null when the mod is not installed.
     */
    public static Guard.ClassSource modFile(String modId) {
        ModList mods = ModList.get();
        IModFileInfo info = mods == null ? null : mods.getModFileById(modId);
        if (info == null) {
            return null;
        }
        IModFile file = info.getFile();
        return cached(name -> {
            Path path = file.findResource(name + ".class");
            if (path == null || !Files.isRegularFile(path)) {
                return null;
            }
            try (InputStream in = Files.newInputStream(path)) {
                return node(in.readAllBytes());
            }
        });
    }

    /** A class file read for its members only. */
    public static ClassNode node(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    /**
     * The members of classes that the game has loaded already (Minecraft, the mod loader, Mixin), as a class file would
     * list them; classes are looked up without being initialised. For classes of other mods use modFile.
     */
    public static Guard.ClassSource loaded(ClassLoader loader) {
        return cached(name -> {
            Class<?> type;
            try {
                type = Class.forName(name.replace('/', '.'), false, loader);
            } catch (ClassNotFoundException | LinkageError absent) {
                return null;
            }
            ClassNode node = new ClassNode();
            node.name = name;
            node.access = type.getModifiers() | (type.isInterface() ? org.objectweb.asm.Opcodes.ACC_INTERFACE : 0);
            node.superName = type.getSuperclass() == null ? null : Type.getInternalName(type.getSuperclass());
            for (Class<?> implemented : type.getInterfaces()) {
                node.interfaces.add(Type.getInternalName(implemented));
            }
            for (Field field : type.getDeclaredFields()) {
                node.fields.add(new FieldNode(field.getModifiers(), field.getName(), Type.getDescriptor(field.getType()), null, null));
            }
            for (Method method : type.getDeclaredMethods()) {
                node.methods.add(new MethodNode(method.getModifiers(), method.getName(), Type.getMethodDescriptor(method), null, null));
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                node.methods.add(new MethodNode(constructor.getModifiers(), "<init>", Type.getConstructorDescriptor(constructor), null, null));
            }
            return node;
        });
    }

    private static Guard.ClassSource cached(Guard.ClassSource source) {
        Map<String, ClassNode> seen = new HashMap<>();
        Map<String, Boolean> absent = new HashMap<>();
        return name -> {
            if (absent.containsKey(name)) {
                return null;
            }
            ClassNode node = seen.get(name);
            if (node == null) {
                node = source.get(name);
                if (node == null) {
                    absent.put(name, true);
                } else {
                    seen.put(name, node);
                }
            }
            return node;
        };
    }
}
