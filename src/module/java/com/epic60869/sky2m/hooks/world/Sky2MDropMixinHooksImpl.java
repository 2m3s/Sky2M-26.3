package com.epic60869.sky2m.hooks.world;

import com.epic60869.sky2m.core.hook.world.Sky2MDropMixinHooks;
import com.epic60869.sky2m.features.misc.items.SlotLocking;

public final class Sky2MDropMixinHooksImpl implements Sky2MDropMixinHooks {
    @Override
    public boolean blockDrop() {
        return SlotLocking.blockDrop();
    }
}
