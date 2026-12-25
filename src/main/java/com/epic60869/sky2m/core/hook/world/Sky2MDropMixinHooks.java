package com.epic60869.sky2m.core.hook.world;

import com.epic60869.sky2m.core.hook.HookSlot;

public interface Sky2MDropMixinHooks {
    HookSlot<Sky2MDropMixinHooks> SLOT = HookSlot.of(new Sky2MDropMixinHooks() {});

    /** True while the selected hotbar slot is locked: the drop key does nothing. */
    default boolean blockDrop() {
        return false;
    }
}
