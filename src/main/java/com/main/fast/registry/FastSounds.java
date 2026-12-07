package com.main.fast.registry;

import com.main.fast.Fast;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组自己带的声音。
 *
 * <p>打铁那两下用的是 OpenGameArt 上的 CC0 素材（可商用、免署名）：
 * {@code blank_strike} = "Blacksmith's Hammer"（单下铁锤砸铁砧，themightyglider 同站素材系列），
 * {@code blank_form} = "Hammer on Anvil"（三连敲击，themightyglider，CC0）。</p>
 */
public class FastSounds {

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, Fast.MODID);

    /** 胚在铁砧上被敲一下。 */
    public static final RegistryObject<SoundEvent> BLANK_STRIKE = register("blank_strike");

    /** 胚敲成型的那一下。 */
    public static final RegistryObject<SoundEvent> BLANK_FORM = register("blank_form");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Fast.id(name)));
    }
}
