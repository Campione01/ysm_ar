package ysmar.takeover;

import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.IClassBytecodeProvider;
import org.spongepowered.asm.service.MixinService;
import ysmar.YsmArConfig;
import ysmar.hooks.Guard;
import ysmar.hooks.Hook;
import ysmar.hooks.HookTable;
import ysmar.hooks.Hooks;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Applies the two mixins of this mod, both on vanilla classes, while Yes Steve Model is installed, whatever its
 * version: while the take-over is off they only read one field (PoseStack.scale) or return at once (isBodyVisible).
 * A mixin whose target method is not there is left out, with its WARN line; without the one on isBodyVisible the
 * take-over stays off. The mixin on PoseStack.scale is for the late read alone and is left out as well when the
 * settings file says takeover.late_read=false at this moment.
 */
public final class TakeoverMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("ysm_ar");
    private static final String SCALE_MIXIN = ".PoseStackMixin";

    private boolean apply;
    private boolean lateRead;

    @Override
    public void onLoad(String mixinPackage) {
        String version = null;
        try {
            for (ModInfo mod : LoadingModList.get().getMods()) {
                if (mod.getModId().equals(HookTable.YSM)) {
                    version = mod.getVersion().toString();
                }
            }
        } catch (Throwable problem) {
            apply = false;
            LOGGER.warn("ysm_ar: the mod list could not be read, no mixin of this mod is applied: {}", problem.toString());
            return;
        }
        boolean[] decided = decide(version, version == null ? null : bytecode(), TakeoverMixinPlugin::lateReadSetting);
        apply = decided[0];
        lateRead = decided[1];
    }

    /**
     * Which of the two mixins to apply: {isBodyVisible, PoseStack.scale}. version: that of the installed Yes Steve
     * Model, null when it is not installed; classes: the class files of the game, null when they cannot be read.
     */
    static boolean[] decide(String version, Guard.ClassSource classes, BooleanSupplier lateReadSetting) {
        boolean body = version != null && there(HookTable.BODY_VISIBLE, classes);
        boolean scale = version != null && there(HookTable.POSE_SCALE, classes);
        boolean late = body && scale && lateReadSetting.getAsBoolean();
        LOGGER.debug("ysm_ar: mixins: LivingEntityRenderer.isBodyVisible {}, PoseStack.scale {} (Yes Steve Model: {})",
                body ? "applied" : version == null ? "not applied" : "not applied (hook unavailable)",
                late ? "applied" : !body ? "not applied" : !scale ? "not applied (hook unavailable)" : "not applied (takeover.late_read=false)",
                version == null ? "not installed" : version);
        return new boolean[]{body, late};
    }

    /** The class files of the game, read without loading a class; null when they cannot be read. */
    private static Guard.ClassSource bytecode() {
        try {
            IClassBytecodeProvider provider = MixinService.getService().getBytecodeProvider();
            return name -> {
                try {
                    return provider.getClassNode(name);
                } catch (ClassNotFoundException absent) {
                    return null;
                }
            };
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /**
     * True when the target method of the hook is there, or when the class files cannot be read at all: then the mixin
     * is applied as before and, being optional (defaultRequire 0), does nothing if its target is missing.
     */
    private static boolean there(Hook hook, Guard.ClassSource classes) {
        if (classes == null) {
            return true;
        }
        try {
            String missing = Guard.missing(hook, classes);
            if (missing != null) {
                Hooks.warn(hook, missing);
                return false;
            }
        } catch (Exception | LinkageError unreadable) {
            LOGGER.debug("ysm_ar: {} could not be looked at: {}", hook.head(), unreadable.toString());
        }
        return true;
    }

    /** The settings file as it is before the game starts; whatever goes wrong leaves the default, true. */
    private static boolean lateReadSetting() {
        try {
            return YsmArConfig.lateReadAtStartup(FMLPaths.CONFIGDIR.get());
        } catch (Throwable problem) {
            return true;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return mixinClassName != null && mixinClassName.endsWith(SCALE_MIXIN) ? apply && lateRead : apply;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
