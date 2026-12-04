package ysmar.hooks;

import java.util.ArrayList;
import java.util.List;

/**
 * The hooks that are not found in the compiled code: the members of Yes Steve Model the take-over looks up by name
 * at run time, its attachment types, and the vanilla methods the two mixins inject into. YsmHandles resolves exactly
 * these objects; build.py writes them, with the hooks References finds in the compiled classes, into the manifest.
 */
public final class HookTable {
    public static final String AR = "acceleratedrendering";
    public static final String YSM = "yes_steve_model";
    public static final String MINECRAFT = "minecraft";
    /** Touhou Little Maid: only while it is installed does Yes Steve Model register the attachment type of maids. */
    public static final String MAIDS_MOD = "touhou_little_maid";

    public static final String DRAW = "draw";
    public static final String TAKEOVER = "takeover";
    public static final String LATE_READ = "takeover/late-read";
    public static final String PIVOT_ABS = "takeover/pivot-abs";
    public static final String TEXTURE_EVENT = "takeover/texture-event";
    public static final String IDENTITY_PIVOTS = "takeover/identity-pivots";
    public static final String IDENTITY_ROTATIONS = "takeover/identity-rotations";
    public static final String IDENTITY_CHAINS = "takeover/identity-chains";
    public static final String MAIDS = "takeover/maids";
    public static final String RENDERER_INTERFACE_STATUS = "status/renderer-interface";

    /** Where the compiled code refers to the classes of a host directly, by package. */
    public static final String AR_PACKAGE = "com/github/argon4w/acceleratedrendering/";

    public static final String ATTACHMENT_TYPE = "net/neoforged/neoforge/attachment/AttachmentType";

    private static final String P = "com/elfmcys/yesstevemodel/";
    private static final String RENDERER_BASE = P + "OO0OOoo0ooooOoO0O0o00Ooo";
    private static final String RENDERER_INTERFACE = P + "ooo0000oO0O0ooOO0ooOO0o0";
    private static final String ANIMATABLE_BASE = P + "OoO0oo0o0o0oOoo0oOOO0Ooo";
    private static final String ANIMATABLE_HOLDER = P + "o0o0OO0O00000oOo00o0oOOO";
    private static final String ANIMATABLE_LIVING = P + "O0OOoooOOoOo0O00O0oOoo0O";
    private static final String ANIMATED_MODEL = P + "o0ooO0ooO00oo0o00Oo00000";
    private static final String MODEL = P + "O0OOo0OoOoo0o0o0oO000o00";
    private static final String BONE = P + "O0o0OoO0O0ooo0o0ooo0OOOo";
    private static final String RUNTIME_BONE = P + "ooOO0OoOoO0o0o00oO0oo00o";
    private static final String PLAYER_TEXTURE_EVENT = P + "O00O000ooOOooOoOoOo0oo0o";
    private static final String M0 = "oOo0OO0O0o000OO0O000oo0o";
    private static final String LIST = "()Ljava/util/List;";
    private static final String TEXT = "()Ljava/lang/String;";
    private static final String LOCATION = "()Lnet/minecraft/resources/ResourceLocation;";
    /** What Members.method asks of every member it hands out: public, in a public class, and not static. */
    private static final List<String> PUBLIC_INSTANCE = List.of("public", "!static");
    /** 2.6.5 declares the two scale getters abstract in the animatable base; a version that does not is not taken for one. */
    private static final List<String> PUBLIC_ABSTRACT = List.of("public", "!static", "abstract");

    // The take-over: classes, then the twelve members it cannot work without, then the attachment of players.
    public static final Hook RENDERER_BASE_CLASS = Hook.type(YSM, TAKEOVER, RENDERER_BASE, "net/minecraft/client/renderer/entity/LivingEntityRenderer");
    public static final Hook ANIMATABLE_BASE_CLASS = Hook.type(YSM, TAKEOVER, ANIMATABLE_BASE);
    public static final Hook ANIMATABLE_HOLDER_CLASS = Hook.type(YSM, TAKEOVER, ANIMATABLE_HOLDER, ANIMATABLE_BASE);
    public static final Hook ANIMATABLE_LIVING_CLASS = Hook.type(YSM, TAKEOVER, ANIMATABLE_LIVING, ANIMATABLE_HOLDER);
    public static final Hook ANIMATED_MODEL_CLASS = Hook.type(YSM, TAKEOVER, ANIMATED_MODEL);
    public static final Hook MODEL_CLASS = Hook.type(YSM, TAKEOVER, MODEL);
    public static final Hook BONE_CLASS = Hook.type(YSM, TAKEOVER, BONE);
    public static final Hook ANIMATED_MODEL_GETTER = ysm(TAKEOVER, ANIMATABLE_BASE, "O00OOOo00Oo0OO0000oOo0oo", "()L" + ANIMATED_MODEL + ";");
    public static final Hook MARK_RENDERED = ysm(TAKEOVER, ANIMATABLE_BASE, "o00o00Oo0OO00oooO0OOo00o", "()V");
    public static final Hook WIDTH_SCALE = Hook.method(YSM, TAKEOVER, ANIMATABLE_BASE, "c_", "()F", PUBLIC_ABSTRACT);
    public static final Hook HEIGHT_SCALE = Hook.method(YSM, TAKEOVER, ANIMATABLE_BASE, "e_", "()F", PUBLIC_ABSTRACT);
    public static final Hook MODEL_ID = ysm(TAKEOVER, ANIMATABLE_HOLDER, "O000OOo000oOOo0OO0oo0o0O", TEXT);
    public static final Hook MODEL_READY = ysm(TAKEOVER, ANIMATABLE_HOLDER, "OOO0oooOOo00OOooo0OooOOo", "()Z");
    public static final Hook TEXTURE_NAME = ysm(TAKEOVER, ANIMATABLE_LIVING, "oO0o0O0OoOOooooOo00O0o0o", TEXT);
    public static final Hook TEXTURE_LOCATION = ysm(TAKEOVER, ANIMATABLE_LIVING, "b_", LOCATION);
    public static final Hook LIVE_FLOATS = ysm(TAKEOVER, ANIMATED_MODEL, M0, "()[F");
    public static final Hook MODEL_GETTER = ysm(TAKEOVER, ANIMATED_MODEL, "OOo0o0000Ooo0o00OO0oOOoO", "()L" + MODEL + ";");
    public static final Hook BONES = ysm(TAKEOVER, MODEL, M0, LIST);
    public static final Hook BONE_NAME = ysm(TAKEOVER, BONE, M0, TEXT);
    public static final Hook PLAYER_ATTACHMENT = attachment(TAKEOVER, YSM + ":animatable");

    // What only adds to the take-over: each group is used whole or not at all.
    public static final Hook PIVOT_FLOATS = ysm(PIVOT_ABS, ANIMATED_MODEL, "oOoo00O0o0oO0o0oO00OO0O0", "()[F");
    public static final List<Hook> BONE_PIVOT = ysm(IDENTITY_PIVOTS, BONE, "()F",
            "O0o0OoOOooOo0O0OOoo0Oo00", "OoooO0OO0000O00oo0Oo00OO", "oOOO00ooO0oOOoOOo0OoOOOo");
    public static final List<Hook> BONE_ROTATION = ysm(IDENTITY_ROTATIONS, BONE, "()F",
            "ooOooOO0oO00o00o0o0oOOoO", "OOo0O00Ooo00O0Ooo0OoOo0o", "OO0Oo0O00OOOo0oOo0oooooO");
    public static final Hook RUNTIME_BONE_CLASS = Hook.type(YSM, IDENTITY_CHAINS, RUNTIME_BONE);
    public static final Hook RUNTIME_BONE_NAME = ysm(IDENTITY_CHAINS, RUNTIME_BONE, "OOO0oooOOo00OOooo0OooOOo", TEXT);
    /**
     * Getters of the animated model whose lists 2.6.5 hands to its one method that walks a bone chain from a root to
     * a locator bone: nine give one chain, three a list of chains.
     */
    public static final List<Hook> CHAINS = ysm(IDENTITY_CHAINS, ANIMATED_MODEL, LIST, "Oo0O0OoOo0O0oOoo0000O0oO", "OoooO0OO0000O00oo0Oo00OO",
            "OOo0O00Ooo00O0Ooo0OoOo0o", "O0O0Oo0Oooo0OOoOOO0ooo0O", "OoOO0o0O00o00OoOO0OO0OOo", "O0OO0O0o00o0o00oOoO0o0oO", "oo000ooO0O00oo0OO0ooO000",
            "oO0O000o0oooOOO0O0oooOO0", "OO0Oo0O00OOOo0oOo0oooooO");
    public static final List<Hook> CHAIN_GROUPS = ysm(IDENTITY_CHAINS, ANIMATED_MODEL, LIST,
            "O0o0OoOOooOo0O0OOoo0Oo00", "oOOO00ooO0oOOoOOo0OoOOOo", "ooOooOO0oO00o00o0o0oOOoO");
    public static final Hook TEXTURE_EVENT_CLASS = Hook.type(YSM, TEXTURE_EVENT, PLAYER_TEXTURE_EVENT, "net/neoforged/bus/api/Event",
            "net/neoforged/bus/api/ICancellableEvent");
    public static final Hook EVENT_PLAYER = ysm(TEXTURE_EVENT, PLAYER_TEXTURE_EVENT, M0, "()Lnet/minecraft/world/entity/player/Player;");
    public static final Hook EVENT_TEXTURE = ysm(TEXTURE_EVENT, PLAYER_TEXTURE_EVENT, "OOo0o0000Ooo0o00OO0oOOoO", LOCATION);
    public static final Hook MAID_ATTACHMENT = attachment(MAIDS, YSM + ":ysm_maid");
    public static final Hook RENDERER_INTERFACE_CLASS = Hook.type(YSM, RENDERER_INTERFACE_STATUS, RENDERER_INTERFACE);

    // The vanilla methods the two mixins of this mod inject into (@At HEAD and @At RETURN).
    public static final Hook BODY_VISIBLE = Hook.mixin(MINECRAFT, TAKEOVER, "net/minecraft/client/renderer/entity/LivingEntityRenderer", "isBodyVisible",
            "(Lnet/minecraft/world/entity/LivingEntity;)Z");
    public static final Hook POSE_SCALE = Hook.mixin(MINECRAFT, LATE_READ, "com/mojang/blaze3d/vertex/PoseStack", "scale", "(FFF)V");

    private HookTable() {
    }

    /** The take-over's hooks on Yes Steve Model that are classes or members, in the order they are resolved. */
    public static List<Hook> ysmMembers() {
        List<Hook> all = new ArrayList<>(List.of(RENDERER_BASE_CLASS, ANIMATABLE_BASE_CLASS, ANIMATABLE_HOLDER_CLASS, ANIMATABLE_LIVING_CLASS,
                ANIMATED_MODEL_CLASS, MODEL_CLASS, BONE_CLASS, ANIMATED_MODEL_GETTER, MARK_RENDERED, WIDTH_SCALE, HEIGHT_SCALE, MODEL_ID, MODEL_READY,
                TEXTURE_NAME, TEXTURE_LOCATION, LIVE_FLOATS, MODEL_GETTER, BONES, BONE_NAME, PIVOT_FLOATS));
        all.addAll(BONE_PIVOT);
        all.addAll(BONE_ROTATION);
        all.add(RUNTIME_BONE_CLASS);
        all.add(RUNTIME_BONE_NAME);
        all.addAll(CHAINS);
        all.addAll(CHAIN_GROUPS);
        all.addAll(List.of(TEXTURE_EVENT_CLASS, EVENT_PLAYER, EVENT_TEXTURE, RENDERER_INTERFACE_CLASS));
        return all;
    }

    /** Every hook of this table: the members above, the two attachment types and the two mixin targets. */
    public static List<Hook> all() {
        List<Hook> all = ysmMembers();
        all.add(PLAYER_ATTACHMENT);
        all.add(MAID_ATTACHMENT);
        all.add(BODY_VISIBLE);
        all.add(POSE_SCALE);
        return all;
    }

    /** True for a hook that lives in a registry, not in a class file. */
    public static boolean isRegistryEntry(Hook hook) {
        return hook.owner().equals(ATTACHMENT_TYPE) && !hook.name().isEmpty();
    }

    private static Hook ysm(String branch, String owner, String name, String desc) {
        return Hook.method(YSM, branch, owner, name, desc, PUBLIC_INSTANCE);
    }

    private static List<Hook> ysm(String branch, String owner, String desc, String... names) {
        List<Hook> hooks = new ArrayList<>();
        for (String name : names) {
            hooks.add(ysm(branch, owner, name, desc));
        }
        return List.copyOf(hooks);
    }

    private static Hook attachment(String branch, String id) {
        return new Hook(YSM, branch, "api", ATTACHMENT_TYPE, id, "", List.of(), List.of());
    }
}
