package org.Cry_Legende.sHTempFly.hook;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.fly.FlyManager;
import org.Cry_Legende.sHTempFly.jump.DoubleJump;

/**
 * Signal de LuckPerms : les droits d'un joueur (fly illimité, bypass, paliers du double saut) sont relus seulement quand ses données sont
 * recalculées, au lieu d'être demandés à chaque seconde. Cette classe n'est chargée que si LuckPerms est présent.
 */
public final class LuckPermsHook {

    private final EventSubscription<UserDataRecalculateEvent> subscription;

    public LuckPermsHook(SHTempFly plugin) {
        LuckPerms luckPerms = LuckPermsProvider.get();
        // L'évènement arrive sur un fil de LuckPerms : il ne fait que lever un drapeau.
        this.subscription = luckPerms.getEventBus().subscribe(plugin, UserDataRecalculateEvent.class, event -> {
            FlyManager manager = plugin.flyManager();
            if (manager != null) {
                manager.markPermissionsDirty(event.getUser().getUniqueId());
            }
            DoubleJump jump = plugin.doubleJump();
            if (jump != null) {
                jump.markPermissionsDirty(event.getUser().getUniqueId());
            }
        });
    }

    public void close() {
        subscription.close();
    }
}
