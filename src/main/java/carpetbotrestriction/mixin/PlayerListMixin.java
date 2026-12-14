package carpetbotrestriction.mixin;

import carpet.patches.EntityPlayerMPFake;
import carpetbotrestriction.BotRoster;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin implements BotRoster.Access {
    @Shadow public abstract MinecraftServer getServer();
    @Unique private final BotRoster cbr$roster = new BotRoster();

    @Override
    public BotRoster cbr$bots() {
        return cbr$roster;
    }

    @Inject(method = "canPlayerLogin", at = @At("HEAD"), cancellable = true)
    private void cbr$reserveManagedLogin(SocketAddress address, NameAndId identity, CallbackInfoReturnable<Component> cir) {
        if (cbr$roster.reservedLogin(getServer(), identity)) {
            cir.setReturnValue(Component.literal("This identity is reserved for a server bot, or the bot registry is unavailable."));
        }
    }

    // Check the actual bot entity, before placement can read or write any player state.
    @Inject(method = "placeNewPlayer", at = @At("HEAD"))
    private void cbr$checkIdentity(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        cbr$roster.beforePlacement(getServer(), player);
    }

    @Inject(method = "placeNewPlayer", at = @At("RETURN"))
    private void cbr$recordJoin(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        cbr$roster.afterPlacement(getServer(), player);
    }

    @Inject(method = "respawn", at = @At("RETURN"))
    private void cbr$preserveShadow(ServerPlayer player, boolean keepEverything, Entity.RemovalReason reason,
            CallbackInfoReturnable<ServerPlayer> cir) {
        // Respawn (including Carpet Bot Relog) keeps the UUID and roster entry but replaces the entity.
        if (player instanceof EntityPlayerMPFake oldBot && cir.getReturnValue() instanceof EntityPlayerMPFake newBot) {
            newBot.isAShadow = oldBot.isAShadow;
        }
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void cbr$removeBotOwnership(ServerPlayer player, CallbackInfo ci) {
        cbr$roster.afterRemoval(getServer(), player);
    }
}
