package com.example.weatherx;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;

public class WeatherX implements ModInitializer {
    private static final Identifier BUFF = Identifier.fromNamespaceAndPath("weatherx", "blood_moon");
    private static final int SLIME_RAIN_TICKS = 20 * 90;
    private static final int MAX_SLIMES = 40;

    private boolean bloodMoon;
    private boolean wasDark;
    private int slimeTicks;
    private int slimesSpawned;
    private int cleanupDelay;
    private long ticks;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
            Commands.literal("weatherx")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.literal("bloodmoon").executes(c -> {
                    startBloodMoon(c.getSource().getServer());
                    return 1;
                }))
                .then(Commands.literal("slimerain").executes(c -> {
                    startSlimeRain(c.getSource().getServer());
                    return 1;
                }))
                .then(Commands.literal("clear").executes(c -> {
                    clear(c.getSource().getServer());
                    return 1;
                }))));
    }

    private void tick(MinecraftServer server) {
        ticks++;
        ServerLevel level = server.overworld();
        RandomSource random = level.getRandom();
        boolean dark = level.isDarkOutside();

        // Thunderstorms also darken the sky, so they count as night here
        if (dark && !wasDark && !level.isThundering() && random.nextFloat() < 0.10f) {
            startBloodMoon(server);
        }
        if (!dark && wasDark) {
            bloodMoon = false;
            if (slimeTicks == 0 && random.nextFloat() < 0.08f) startSlimeRain(server);
        }
        wasDark = dark;

        if (ticks % 40 == 0) updateMobs(level);

        if (slimeTicks > 0) {
            slimeTicks--;
            if (slimeTicks % 20 == 0) spawnSlimes(server, level);
            if (slimeTicks == 0) cleanupDelay = 20 * 30;
        } else if (cleanupDelay > 0) {
            cleanupDelay--;
        } else if (ticks % 200 == 0) {
            removeSlimes(server);
        }
    }

    private void startBloodMoon(MinecraftServer server) {
        bloodMoon = true;
        announce(server, "§4ماه خونین طلوع کرد...");
    }

    private void startSlimeRain(MinecraftServer server) {
        slimeTicks = SLIME_RAIN_TICKS;
        slimesSpawned = 0;
        announce(server, "§aباران اسلایم شروع شد!");
    }

    private void clear(MinecraftServer server) {
        bloodMoon = false;
        slimeTicks = 0;
        cleanupDelay = 0;
        updateMobs(server.overworld());
        removeSlimes(server);
        announce(server, "آب‌وهوای ویژه تمام شد.");
    }

    private void announce(MinecraftServer server, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(text), false);
    }

    private void updateMobs(ServerLevel level) {
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof Enemy) || !(entity instanceof LivingEntity mob)) continue;
            boolean added = setBuff(mob.getAttribute(Attributes.MAX_HEALTH));
            setBuff(mob.getAttribute(Attributes.ATTACK_DAMAGE));
            if (added) mob.setHealth(mob.getMaxHealth());
            if (!bloodMoon && mob.getHealth() > mob.getMaxHealth()) mob.setHealth(mob.getMaxHealth());
        }
    }

    // Returns true only when the buff was newly added
    private boolean setBuff(AttributeInstance attribute) {
        if (attribute == null) return false;
        if (!bloodMoon) {
            attribute.removeModifier(BUFF);
            return false;
        }
        if (attribute.hasModifier(BUFF)) return false;
        attribute.addPermanentModifier(new AttributeModifier(BUFF, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        return true;
    }

    private void spawnSlimes(MinecraftServer server, ServerLevel level) {
        RandomSource random = level.getRandom();
        for (ServerPlayer player : level.players()) {
            if (slimesSpawned >= MAX_SLIMES) return;
            if (player.isSpectator() || !level.canSeeSky(player.blockPosition())) continue;
            int x = player.blockPosition().getX() + random.nextInt(25) - 12;
            int y = player.blockPosition().getY() + 15;
            int z = player.blockPosition().getZ() + random.nextInt(25) - 12;
            // Size 0 = small, 1 = medium
            run(server, "summon minecraft:slime " + x + " " + y + " " + z
                + " {Size:" + random.nextInt(2) + ",Tags:[\"weatherx_slime\"],"
                + "attributes:[{id:\"minecraft:fall_damage_multiplier\",base:0.0d}]}");
            slimesSpawned++;
        }
    }

    private void removeSlimes(MinecraftServer server) {
        run(server, "execute as @e[type=minecraft:slime,tag=weatherx_slime] at @s run tp @s ~ -500 ~");
    }

    private void run(MinecraftServer server, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, command);
    }
}
