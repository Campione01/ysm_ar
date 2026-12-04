package ysmar.takeover;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL45;

import ysmar.hooks.Hook;
import ysmar.hooks.HookTable;
import ysmar.hooks.Hooks;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The public members of Yes Steve Model this mod reads, looked up by name and descriptor at run time: the hooks of
 * HookTable, whatever version of the mod is installed. Every hook that is not there is named in one WARN line; one
 * of the take-over's own and nothing is resolved, one of an optional group and that group is left out whole. No
 * class of that mod (or of Touhou Little Maid) is named in code.
 */
final class YsmHandles implements Bindings.Source {
    static final String MOD_ID = HookTable.YSM;

    /** Hands out a registered attachment type by its id, or null. */
    interface Attachments {
        AttachmentType<?> get(String id);
    }

    /** The renderer class both the player and the maid renderer extend, and the interface its draw steps come from. */
    final Class<?> rendererBase;
    final Class<?> rendererInterface;
    final Class<?> livingAnimatable;
    final Class<?> bone;
    final AttachmentType<?> playerAnimatable;
    /** Null while Touhou Little Maid is not installed. */
    final AttachmentType<?> maidAnimatable;

    final Method animatedModel;
    /** The one member that is called for an effect: marks the entity as drawn this frame. */
    final Method markRendered;
    final Method widthScale;
    final Method heightScale;
    final Method modelId;
    final Method modelReady;
    final Method textureName;
    final Method textureLocation;
    final Method liveFloats;
    final Method model;
    final Method bones;
    final Method boneName;

    /** Optional: the array of 4 floats per bone behind the Molang function bone_pivot_abs. */
    final Method pivotFloats;
    /** Optional, three getters each or null. */
    final Method[] bonePivot;
    final Method[] boneRotation;
    /** Optional, all or none: the chain getters, and the name of a bone in such a chain. */
    final List<Method> chains = new ArrayList<>();
    final List<Method> chainGroups = new ArrayList<>();
    final Class<?> runtimeBone;
    final Method runtimeBoneName;
    /** Optional: the event the player renderer posts before a render, its player and the texture a listener set. */
    final Class<?> playerTextureEvent;
    final Method eventPlayer;
    final Method eventTexture;

    /** Every hook that was looked at, and those of them that are missing; the installed version of the mod. */
    final List<Hook> asked = new ArrayList<>();
    final List<Hook> missing = new ArrayList<>();
    /** The WARN lines of the missing hooks, as they were written. */
    final List<String> warnings = new ArrayList<>();
    String version = "";

    private final ClassLoader loader;
    /** The hooks missing in the group being resolved at the moment. */
    private int missingInGroup;

    YsmHandles(ClassLoader loader, Attachments attachments, boolean maidsInstalled) {
        this.loader = loader;
        Class<?> base = type(HookTable.RENDERER_BASE_CLASS);
        Class<?> animatableBase = type(HookTable.ANIMATABLE_BASE_CLASS);
        Class<?> holder = type(HookTable.ANIMATABLE_HOLDER_CLASS);
        Class<?> living = type(HookTable.ANIMATABLE_LIVING_CLASS);
        Class<?> animated = type(HookTable.ANIMATED_MODEL_CLASS);
        Class<?> modelType = type(HookTable.MODEL_CLASS);
        Class<?> boneType = type(HookTable.BONE_CLASS);

        animatedModel = method(HookTable.ANIMATED_MODEL_GETTER, animatableBase);
        markRendered = method(HookTable.MARK_RENDERED, animatableBase);
        widthScale = method(HookTable.WIDTH_SCALE, animatableBase);
        heightScale = method(HookTable.HEIGHT_SCALE, animatableBase);
        modelId = method(HookTable.MODEL_ID, holder);
        modelReady = method(HookTable.MODEL_READY, holder);
        textureName = method(HookTable.TEXTURE_NAME, living);
        textureLocation = method(HookTable.TEXTURE_LOCATION, living);
        liveFloats = method(HookTable.LIVE_FLOATS, animated);
        model = method(HookTable.MODEL_GETTER, animated);
        bones = method(HookTable.BONES, modelType);
        boneName = method(HookTable.BONE_NAME, boneType);
        AttachmentType<?> players = attachment(HookTable.PLAYER_ATTACHMENT, attachments);
        boolean takeover = missingInGroup == 0;
        rendererBase = base;
        livingAnimatable = living;
        bone = boneType;
        playerAnimatable = players;

        missingInGroup = 0;
        Method pivots = method(HookTable.PIVOT_FLOATS, animated);
        pivotFloats = whole() ? pivots : null;
        Method[] pivot = methods(HookTable.BONE_PIVOT, boneType);
        bonePivot = whole() ? pivot : null;
        Method[] rotation = methods(HookTable.BONE_ROTATION, boneType);
        boneRotation = whole() ? rotation : null;

        Class<?> chainBone = type(HookTable.RUNTIME_BONE_CLASS);
        Method chainBoneName = method(HookTable.RUNTIME_BONE_NAME, chainBone);
        Method[] chainGetters = methods(HookTable.CHAINS, animated);
        Method[] groupGetters = methods(HookTable.CHAIN_GROUPS, animated);
        boolean chainsThere = whole();
        runtimeBone = chainsThere ? chainBone : null;
        runtimeBoneName = chainsThere ? chainBoneName : null;
        if (chainsThere) {
            chains.addAll(List.of(chainGetters));
            chainGroups.addAll(List.of(groupGetters));
        }

        Class<?> event = type(HookTable.TEXTURE_EVENT_CLASS);
        Method player = method(HookTable.EVENT_PLAYER, event);
        Method texture = method(HookTable.EVENT_TEXTURE, event);
        boolean eventThere = whole();
        playerTextureEvent = eventThere ? event : null;
        eventPlayer = eventThere ? player : null;
        eventTexture = eventThere ? texture : null;

        Class<?> rendererFace = type(HookTable.RENDERER_INTERFACE_CLASS);
        rendererInterface = whole() ? rendererFace : null;

        AttachmentType<?> maids = maidsInstalled ? attachment(HookTable.MAID_ATTACHMENT, attachments) : null;
        maidAnimatable = whole() ? maids : null;
        if (!takeover) {
            // Reported through missing: the take-over stays off and Takeover says why.
            missingInGroup = -1;
        }
    }

    /** False when a hook the take-over cannot work without is missing; each one has its WARN line already. */
    boolean usable() {
        return missingInGroup != -1;
    }

    /**
     * Looks the hooks up in the installed Yes Steve Model, whatever its version. Throws when it is not installed or a
     * hook the take-over needs is missing.
     */
    static YsmHandles resolve() throws Members.Missing {
        ModList mods = ModList.get();
        String version = mods == null ? null : mods.getModContainerById(MOD_ID)
                .map(container -> container.getModInfo().getVersion().toString()).orElse(null);
        if (version == null) {
            Hooks.result(MOD_ID, "not installed");
            throw new Members.Missing("Yes Steve Model is not installed");
        }
        YsmHandles handles = new YsmHandles(YsmHandles.class.getClassLoader(),
                id -> NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.parse(id)), mods.isLoaded(HookTable.MAIDS_MOD));
        handles.version = version;
        Hooks.result(MOD_ID, (handles.asked.size() - handles.missing.size()) + "/" + handles.asked.size() + " there");
        if (!handles.usable()) {
            throw new Members.Missing("Yes Steve Model " + version + ": " + handles.missing.size()
                    + " of its hooks are unavailable, the take-over stays off (the WARN lines [ysm_ar] hook unavailable name them)");
        }
        return handles;
    }

    /** Which optional members are there, for the log and the status. listening: the listener for the event is registered. */
    String describeOptional(boolean listening) {
        return "bone_pivot_abs array " + yes(pivotFloats != null)
                + ", player texture event " + (playerTextureEvent == null ? "no" : listening ? "yes (listener registered)" : "yes, BUT THE LISTENER COULD NOT BE REGISTERED")
                + ", bone pivots " + yes(bonePivot != null)
                + ", bone rest rotations " + yes(boneRotation != null)
                + ", locator chain lists " + (chains.size() + chainGroups.size()) + " of " + (HookTable.CHAINS.size() + HookTable.CHAIN_GROUPS.size());
    }

    /** The animatable 2.6.5 keeps for the entity, or null. Never creates one. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    Object animatable(LivingEntity entity) {
        AttachmentType<?> type = entity instanceof Player ? playerAnimatable : maidAnimatable;
        if (type == null) {
            return null;
        }
        Optional<?> data = entity.getExistingData((AttachmentType) type);
        Object animatable = data.orElse(null);
        return livingAnimatable.isInstance(animatable) ? animatable : null;
    }

    @Override
    public Bindings.Bones bones(Object model) throws ReflectiveOperationException {
        Object list = bones.invoke(model);
        if (!(list instanceof List<?> all)) {
            return new Bindings.Bones(null, "2.6.5 gives no bone list for the model");
        }
        String[] names = new String[all.size()];
        for (int index = 0; index < names.length; index++) {
            Object element = all.get(index);
            if (!bone.isInstance(element)) {
                return new Bindings.Bones(null, "the bone list of 2.6.5 holds objects of an unexpected class");
            }
            names[index] = (String) boneName.invoke(element);
        }
        return new Bindings.Bones(names, null);
    }

    @Override
    public ContentGuards.Theirs content(Object model, Object animated, String[] names) {
        ContentGuards.Theirs theirs = new ContentGuards.Theirs();
        try {
            Object list = bones.invoke(model);
            if (list instanceof List<?> all && all.size() == names.length) {
                theirs.pivots = floats(all, bonePivot);
                theirs.rotations = floats(all, boneRotation);
            }
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            theirs.pivots = null;
            theirs.rotations = null;
        }
        if (animated != null && runtimeBone != null && !chains.isEmpty()) {
            try {
                Map<String, Integer> positions = Bindings.index(names);
                List<int[]> found = new ArrayList<>();
                for (Method getter : chains) {
                    chain(found, getter.invoke(animated), positions);
                }
                for (Method getter : chainGroups) {
                    if (getter.invoke(animated) instanceof List<?> group) {
                        for (Object element : group) {
                            chain(found, element, positions);
                        }
                    }
                }
                theirs.chains = found.toArray(new int[0][]);
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                theirs.chains = null;
            }
        }
        return theirs;
    }

    /** The size of level 0 of the texture as it is on the graphics card; nothing is bound and nothing is read back. */
    @Override
    public int[] textureSize(Object texture) {
        if (!(texture instanceof ResourceLocation location) || !GL.getCapabilities().OpenGL45) {
            return null;
        }
        AbstractTexture uploaded = Minecraft.getInstance().getTextureManager().getTexture(location, null);
        if (uploaded == null) {
            return null;
        }
        return ContentGuards.textureSize(GL_TEXTURES, uploaded.getId());
    }

    private static final ContentGuards.TextureQuery GL_TEXTURES = new ContentGuards.TextureQuery() {
        @Override
        public boolean exists(int id) {
            return GL11.glIsTexture(id);
        }

        @Override
        public int width(int id) {
            return GL45.glGetTextureLevelParameteri(id, 0, GL11.GL_TEXTURE_WIDTH);
        }

        @Override
        public int height(int id) {
            return GL45.glGetTextureLevelParameteri(id, 0, GL11.GL_TEXTURE_HEIGHT);
        }
    };

    private float[] floats(List<?> all, Method[] getters) throws ReflectiveOperationException {
        if (getters == null) {
            return null;
        }
        float[] values = new float[all.size() * 3];
        for (int index = 0; index < all.size(); index++) {
            Object element = all.get(index);
            if (!bone.isInstance(element)) {
                return null;
            }
            for (int axis = 0; axis < 3; axis++) {
                values[index * 3 + axis] = (Float) getters[axis].invoke(element);
            }
        }
        return values;
    }

    private void chain(List<int[]> found, Object value, Map<String, Integer> positions) throws ReflectiveOperationException {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        int[] indices = new int[list.size()];
        for (int index = 0; index < indices.length; index++) {
            Object element = list.get(index);
            Integer position = runtimeBone.isInstance(element) ? positions.get((String) runtimeBoneName.invoke(element)) : null;
            indices[index] = position == null ? -1 : position;
        }
        found.add(indices);
    }

    private static String yes(boolean there) {
        return there ? "yes" : "no";
    }

    /** True when no hook of the group resolved since the last call is missing; starts the next group. */
    private boolean whole() {
        boolean whole = missingInGroup == 0;
        missingInGroup = 0;
        return whole;
    }

    private void absent(Hook hook, String what) {
        missing.add(hook);
        warnings.add(Hooks.line(hook, what));
        missingInGroup++;
        Hooks.warn(hook, what);
    }

    /**
     * The public class of the hook. One that does not extend or implement each supertype of the hook is missing as
     * well, its group with it; it is handed out all the same, so that its members get no lines of their own.
     */
    private Class<?> type(Hook hook) {
        asked.add(hook);
        Class<?> type;
        try {
            type = Members.type(hook.owner().replace('/', '.'), loader);
        } catch (Members.Missing gone) {
            absent(hook, "class " + hook.owner());
            return null;
        }
        for (String supertype : hook.supertypes()) {
            if (!extending(type, supertype)) {
                absent(hook, "supertype " + supertype + " of class " + hook.owner());
                break;
            }
        }
        return type;
    }

    private Method method(Hook hook, Class<?> owner) {
        asked.add(hook);
        Hook.Member member = hook.members().get(0);
        if (owner == null) {
            absent(hook, "class " + hook.owner());
            return null;
        }
        try {
            Method found = Members.method(owner, member.name(), member.desc(), member.isStatic());
            if (member.access().contains("abstract") && (!Modifier.isAbstract(found.getModifiers()) || found.getDeclaringClass() != owner)) {
                absent(hook, member.toString());
                return null;
            }
            return found;
        } catch (Members.Missing | LinkageError gone) {
            absent(hook, member.toString());
            return null;
        }
    }

    private Method[] methods(List<Hook> hooks, Class<?> owner) {
        Method[] found = new Method[hooks.size()];
        for (int index = 0; index < found.length; index++) {
            found[index] = method(hooks.get(index), owner);
        }
        return found;
    }

    /** A cheap check of a class relation the take-over relies on, by the internal name of the supertype. */
    private boolean extending(Class<?> type, String supertype) {
        try {
            return Class.forName(supertype.replace('/', '.'), false, loader).isAssignableFrom(type);
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }

    private AttachmentType<?> attachment(Hook hook, Attachments attachments) {
        asked.add(hook);
        AttachmentType<?> found;
        try {
            found = attachments.get(hook.name());
        } catch (RuntimeException | LinkageError unreadable) {
            found = null;
        }
        if (found == null) {
            absent(hook, "attachment " + hook.name());
        }
        return found;
    }
}
