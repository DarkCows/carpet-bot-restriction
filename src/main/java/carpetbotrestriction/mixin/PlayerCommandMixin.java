package carpetbotrestriction.mixin;

import carpet.commands.PlayerCommand;
import carpet.patches.EntityPlayerMPFake;
import carpetbotrestriction.BotRoster;
import carpetbotrestriction.CarpetBotRestriction;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@Mixin(value = PlayerCommand.class, remap = false)
public abstract class PlayerCommandMixin {
    @WrapOperation(method = "register", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/commands/suggestions/SuggestionProviders;serverOnly(Lnet/minecraft/commands/suggestions/ServerOnlyCustomSuggestion;)Lcom/mojang/brigadier/suggestion/SuggestionProvider;"))
    private static SuggestionProvider<CommandSourceStack> cbr$suggestBotNames(ServerOnlyCustomSuggestion vanilla,
            Operation<SuggestionProvider<CommandSourceStack>> original) {
        ServerOnlyCustomSuggestion managed = (server, context, builder) -> {
            ServerPlayer requester = context.getSource().entity() instanceof ServerPlayer player ? player : null;
            UUID owner = requester == null ? null : requester.getUUID();
            var names = new LinkedHashSet<>(List.of(server.getPlayerNames()));
            if (requester == null || BotRoster.get(server).spawnDenial(requester.createCommandSourceStack()) == null) {
                names.addAll(BotRoster.get(server).available(server, owner));
            }
            // This argument also targets existing players for shadow, kill and control.
            return SuggestionContext.suggest(names, builder);
        };
        return original.call(managed);
    }

    @Shadow
    private static ServerPlayer getPlayer(CommandContext<CommandSourceStack> context) {
        throw new AssertionError();
    }

    @Inject(method = "cantManipulate", at = @At("HEAD"), cancellable = true)
    private static void cbr$checkOwnership(CommandContext<CommandSourceStack> context, CallbackInfoReturnable<Boolean> cir) {
        CommandSourceStack source = context.getSource();
        ServerPlayer requester = source.getPlayer();
        if (requester == null || Permissions.check(source, "carpetbotrestriction.admin.manipulate_all", PermissionLevel.GAMEMASTERS)) return;
        if (!(getPlayer(context) instanceof EntityPlayerMPFake bot)) return;
        if (!Permissions.check(source, "carpetbotrestriction.user.manipulate_own", true)) {
            CarpetBotRestriction.error(source, "You are not allowed to manipulate bots.");
            cir.setReturnValue(true);
        } else if (!requester.getUUID().equals(bot.getUUID())
                && !BotRoster.get(source.getServer()).isOwner(bot.getUUID(), requester.getUUID())) {
            CarpetBotRestriction.error(source, "You cannot manipulate a bot you do not own.");
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "cantSpawn", at = @At("HEAD"), cancellable = true)
    private static void cbr$checkSpawnPermission(CommandContext<CommandSourceStack> context, CallbackInfoReturnable<Boolean> cir) {
        CommandSourceStack source = context.getSource();
        BotRoster roster = BotRoster.get(source.getServer());
        String name = StringArgument.getString(context, "player");
        boolean managed = BotRoster.isManagedName(name);
        String denial = roster.spawnDenial(source);
        if (denial == null) {
            denial = managed ? roster.managedSpawnDenial(source, name) : BotRoster.ordinarySpawnDenial(source);
        }
        if (denial != null) {
            CarpetBotRestriction.error(source, denial);
            cir.setReturnValue(true);
        } else if (managed) {
            // Managed names never go through Carpet's Mojang/name-cache lookup.
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "shadow", at = @At("HEAD"), cancellable = true)
    private static void cbr$checkShadowPermission(CommandContext<CommandSourceStack> context, CallbackInfoReturnable<Integer> cir) {
        CommandSourceStack source = context.getSource();
        if (!Permissions.check(source, "carpetbotrestriction.user.shadow", true)) {
            CarpetBotRestriction.error(source, "You are not allowed to shadow.");
            cir.setReturnValue(0);
        }
    }

    @WrapMethod(method = "spawn")
    private static int cbr$captureSpawnSource(CommandContext<CommandSourceStack> context, Operation<Integer> original) {
        CommandSourceStack source = context.getSource();
        try {
            return ScopedValue.where(BotRoster.SPAWN_SOURCE, source).call(() -> original.call(context));
        } catch (BotRoster.SpawnDenied denied) {
            CarpetBotRestriction.error(source, denied.getMessage());
            return 0;
        }
    }
}
