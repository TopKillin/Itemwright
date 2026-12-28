package com.example.itemwright.item;

import com.example.itemwright.config.ConfigNode;
import net.minecraft.server.TickTask;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/** {@code pull: 1} brings someone to you. The only skill that works without another mod. */
public final class Pull {
    private static final List<Trigger> WITH_OTHER = List.of(Trigger.HOOK, Trigger.ATTACK, Trigger.HURT);
    /** How much of its speed something keeps every tick, in the air and on normal ground. */
    private static final double AIR = 0.91, GROUND = 0.546;

    public static void start() { SkillReaders.add("pull", Pull::read, user -> false); }

    @Nullable
    private static BiFunction<LivingEntity, LivingEntity, Long> read(String item, int number, Trigger trigger, ConfigNode node) {
        double strength = node.number("pull", 1, 0.1, 3);
        double chance = node.chance("chance", 1);
        int cooldown = SkillReaders.ticks(node.number("cooldown", 0, 0, 86400));
        node.finish();
        if (!WITH_OTHER.contains(trigger)) {
            node.get("pull").error("there's nobody to pull with when: " + trigger.id() + ". Use hook, attack or hurt");
            return null;
        }
        Map<UUID, Long> readyAt = new HashMap<>();
        return (user, other) -> {
            if (other == null) return 0L;
            long now = user.level().getGameTime();
            // The clock starts over in another world, so never wait longer than the cooldown.
            long left = Math.min(cooldown, readyAt.getOrDefault(user.getUUID(), 0L) - now);
            if (left > 0) return left;
            if (chance < 1 && user.getRandom().nextDouble() >= chance) return 0L;
            if (cooldown > 0) readyAt.put(user.getUUID(), now + cooldown);
            // Afterwards, or the push of a hit or of the fishing line would take its place.
            var server = user.level().getServer();
            server.tell(new TickTask(server.getTickCount(), () -> pull(user, other, strength)));
            return 0L;
        };
    }

    /** Throws it in an arc. With strength 1 it lands about in front of the user, from any distance. */
    private static void pull(LivingEntity user, LivingEntity other, double strength) {
        if (user.isRemoved() || !other.isAlive() || other.level() != user.level()) return;
        strength *= 1 - other.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        Vec3 way = user.position().subtract(other.position());
        double distance = way.horizontalDistance() - 1.5;
        if (distance <= 0 || strength <= 0) return;
        double up = Mth.clamp(0.35 + distance * 0.015 + Math.max(0, way.y) * 0.1, 0.35, 1.2);
        double ticks = up * 2 / 0.08;
        double first = other.onGround() ? GROUND : AIR;
        double blocksPerSpeed = 1 + first * (1 - Math.pow(AIR, ticks - 1)) / (1 - AIR);
        double speed = Math.min(4, distance * strength / blocksPerSpeed);
        other.setDeltaMovement(new Vec3(way.x, 0, way.z).normalize().scale(speed).add(0, up * Math.min(1, strength), 0));
        other.hurtMarked = true; // tells players' games
    }

    private Pull() {}
}
