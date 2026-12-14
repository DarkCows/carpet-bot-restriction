package carpetbotrestriction.mixin;

import carpet.patches.EntityPlayerMPFake;
import carpetbotrestriction.BotRoster;
import carpetbotrestriction.CarpetBotRestriction;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.UUID;

@Mixin(value = EntityPlayerMPFake.class, remap = false)
public abstract class EntityPlayerMPFakeMixin {
    @WrapMethod(method = "createFake")
    private static boolean cbr$useManagedIdentity(String name, MinecraftServer server, Vec3 position, double yaw,
            double pitch, ResourceKey<Level> dimension, GameType gameType, boolean flying, Operation<Boolean> original) {
        var source = BotRoster.spawnSource();
        GameProfile profile;
        try {
            if (!BotRoster.isManagedName(name)) {
                String denial = BotRoster.ordinarySpawnDenial(source);
                if (denial != null) throw new BotRoster.SpawnDenied(denial);
                return original.call(name, server, position, yaw, pitch, dimension, gameType, flying);
            }
            profile = BotRoster.get(server).claim(server, name);
        } catch (BotRoster.SpawnDenied denied) {
            if (source != null) throw denied;
            CarpetBotRestriction.LOGGER.warn("Blocked Carpet bot spawn: {}", denied.getMessage());
            return false;
        }
        return ScopedValue.where(BotRoster.MANAGED_PROFILE, profile)
                .call(() -> original.call(name, server, position, yaw, pitch, dimension, gameType, flying));
    }

    @WrapOperation(method = "createFake", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/players/OldUsersConverter;convertMobOwnerIfNecessary(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;)Ljava/util/UUID;"))
    private static UUID cbr$skipAccountUuidLookup(MinecraftServer server, String name, Operation<UUID> original) {
        GameProfile managed = BotRoster.managedProfile();
        return managed != null ? managed.id() : original.call(server, name);
    }

    @WrapOperation(method = "createFake", at = @At(value = "INVOKE", target =
            "Lcarpet/patches/EntityPlayerMPFake;fetchGameProfile(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Ljava/util/concurrent/CompletableFuture;"))
    private static CompletableFuture<GameProfile> cbr$skipAccountProfileLookup(MinecraftServer server, UUID id,
            Operation<CompletableFuture<GameProfile>> original) {
        GameProfile managed = BotRoster.managedProfile();
        return managed != null ? CompletableFuture.completedFuture(managed) : original.call(server, id);
    }

    @WrapOperation(method = "createFake", at = @At(value = "INVOKE", target =
            "Ljava/util/concurrent/CompletableFuture;whenCompleteAsync(Ljava/util/function/BiConsumer;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private static CompletableFuture<GameProfile> cbr$carrySpawnSource(CompletableFuture<GameProfile> future,
            BiConsumer<GameProfile, Throwable> callback, Executor executor, Operation<CompletableFuture<GameProfile>> original) {
        CommandSourceStack source = BotRoster.spawnSource();
        BiConsumer<GameProfile, Throwable> guarded = (profile, failure) -> {
            try {
                if (source == null) {
                    callback.accept(profile, failure);
                } else {
                    ScopedValue.where(BotRoster.SPAWN_SOURCE, source).run(() -> callback.accept(profile, failure));
                }
            } catch (BotRoster.SpawnDenied denied) {
                if (source == null) {
                    CarpetBotRestriction.LOGGER.warn("Blocked Carpet bot spawn: {}", denied.getMessage());
                } else {
                    CarpetBotRestriction.error(source, denied.getMessage());
                }
            }
        };
        return original.call(future, guarded, executor);
    }
}
