package com.czqwq.EZMiner.mixin.early;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.czqwq.EZMiner.utils.FortuneCompatHelper;
import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

/**
 * Removes the {@code fortune > 3} clamp in BartWorks' new-generation ore adapter and lets
 * placed (non-natural) ore keep its fortune level.
 *
 * <p>
 * <strong>Generation scope:</strong> targets {@code gregtech.common.ores.BWOreAdapter}, which
 * only exists on GT5U generations shipping the new ore system ({@code gregtech.common.ores.*}
 * — the generation this project compiles against). The older 5.09.x line has no such package,
 * so on that line the feature is a silent no-op. {@code mixins.EZMiner.json} keeps
 * {@code "required": false} and the injections carry no {@code require}, so a missing target
 * degrades to a logged skip instead of a startup failure.
 * </p>
 */
@Pseudo
@Mixin(targets = "gregtech.common.ores.BWOreAdapter", remap = false)
public abstract class MixinBWOreAdapter {

    @ModifyExpressionValue(
        method = "getOreDrops(Ljava/util/Random;Lgregtech/common/ores/OreInfo;ZI)Ljava/util/ArrayList;",
        at = @At(value = "FIELD", target = "Lgregtech/common/ores/OreInfo;isNatural:Z", opcode = Opcodes.GETFIELD))
    private boolean ezminer$allowPlacedOreFortune(boolean isNatural) {
        return FortuneCompatHelper.shouldTreatOreAsNatural(isNatural);
    }

    @Definition(id = "fortuneLevel", local = @Local(type = int.class, argsOnly = true))
    @Expression("fortuneLevel > 3")
    @ModifyExpressionValue(
        method = "getBigOreDrops(Ljava/util/Random;Lgregtech/common/GTProxy$OreDropSystem;Lgregtech/common/ores/OreInfo;I)Ljava/util/ArrayList;",
        at = @At(value = "MIXINEXTRAS:EXPRESSION"))
    private boolean ezminer$removeOreFortuneCap(boolean original) {
        return FortuneCompatHelper.shouldKeepFortuneCapCheck(original);
    }
}
