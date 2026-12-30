package com.narostudios.perfectanticheat.paper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Client;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Server;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/**
 * Paper & Folia entrypoint integrating PacketEvents wrappers, commands, and lifecycle cleanup.
 */
public final class PerfectAnticheatPlugin extends JavaPlugin implements Listener {
    private PacketEngine packetEngine;
    private PaperEnvironmentSampler environmentSampler;
    private PacketListenerCommon packetListener;
    private boolean viaVersionEnabled;
    private boolean viaBackwardsEnabled;
    private boolean viaRewindEnabled;

    @Override
    public void onEnable() {
        AnticheatConfig config = loadConfig();
        this.packetEngine = new PacketEngine(config);
        this.environmentSampler = new PaperEnvironmentSampler(this);
        var pm = getServer().getPluginManager();
        this.viaVersionEnabled = pm.isPluginEnabled("ViaVersion");
        this.viaBackwardsEnabled = pm.isPluginEnabled("ViaBackwards");
        this.viaRewindEnabled = pm.isPluginEnabled("ViaRewind");
        pm.registerEvents(this, this);
        pm.registerEvents(environmentSampler, this);
        environmentSampler.startAllOnline();

        getLifecycleManager().registerEventHandler(
                io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS,
                event -> event.registrar().register(
                        "perfectac",
                        "Perfect Anticheat administrative diagnostics and configuration.",
                        new PerfectAcCommand(this, packetEngine)
                )
        );

        this.packetListener = PacketEvents.getAPI().getEventManager().registerListener(new PacketListenerAbstract(PacketListenerPriority.NORMAL) {
            @Override
            public void onPacketSend(PacketSendEvent event) {
                if (event.getUser() == null || event.getUser().getUUID() == null) {
                    return;
                }
                UUID playerId = event.getUser().getUUID();
                long now = System.nanoTime();
                if (event.getPacketType() == Server.KEEP_ALIVE) {
                    long id = new WrapperPlayServerKeepAlive(event).getId();
                    packetEngine.stateEngine().getOrCreate(playerId).registerPendingPing(id, now);
                } else if (event.getPacketType() == Server.PING) {
                    int id = new WrapperPlayServerPing(event).getId();
                    packetEngine.stateEngine().getOrCreate(playerId).registerPendingPing(id, now);
                }
            }

            @Override
            public void onPacketReceive(PacketReceiveEvent event) {
                if (event.getUser() == null || event.getUser().getUUID() == null) {
                    return;
                }
                UUID playerId = event.getUser().getUUID();
                String name = event.getUser().getName() != null ? event.getUser().getName() : playerId.toString();
                var clientVersion = event.getUser().getClientVersion();
                if (clientVersion != null && clientVersion.getProtocolVersion() > 0) {
                    environmentSampler.recordClientProtocolVersion(playerId, clientVersion.getProtocolVersion());
                }
                PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
                PacketFrame frame = decodeFrame(event, playerId, state);
                if (frame == null) {
                    return;
                }

                EnvironmentContext env = environmentSampler.environmentFor(playerId);
                List<ViolationEvent> alerts = packetEngine.process(name, frame, env);
                if (!alerts.isEmpty()) {
                    getServer().getAsyncScheduler().runNow(PerfectAnticheatPlugin.this, task -> {
                        for (ViolationEvent alert : alerts) {
                            getLogger().info("[PerfectAC] " + alert.playerName() + " flagged " + alert.checkName()
                                    + " VL=" + String.format("%.2f", alert.totalViolationLevel())
                                    + " (" + alert.evidence() + ")");
                        }
                    });
                }
            }

            @Override
            public void onUserDisconnect(UserDisconnectEvent event) {
                if (event.getUser() == null || event.getUser().getUUID() == null) {
                    return;
                }
                UUID playerId = event.getUser().getUUID();
                if (environmentSampler != null) {
                    environmentSampler.removePlayer(playerId);
                }
                packetEngine.removePlayer(playerId);
            }
        });
        getLogger().info("Perfect Anticheat enabled (Java 21 / Paper 26.4 | " + viaStatusSummary() + ").");
    }

    @Override
    public void onDisable() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
        if (environmentSampler != null) {
            environmentSampler.clearAll();
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (environmentSampler != null) {
            environmentSampler.removePlayer(playerId);
            environmentSampler.removeEntityBounds(event.getPlayer().getEntityId());
        }
        packetEngine.removePlayer(playerId);
    }

    private AnticheatConfig loadConfig() {
        Path cfgPath = getDataFolder().toPath().resolve("config.properties");
        if (Files.isRegularFile(cfgPath)) {
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(cfgPath)) {
                props.load(in);
                return AnticheatConfig.fromProperties(props);
            } catch (IOException | IllegalArgumentException ex) {
                getLogger().warning("Invalid config.properties, falling back to defaults: " + ex.getMessage());
            }
        }
        return AnticheatConfig.defaults();
    }

    private PacketFrame decodeFrame(PacketReceiveEvent event, UUID playerId, PlayerStateEngine.PlayerState state) {
        long now = System.nanoTime();
        var type = event.getPacketType();
        PacketFrame prev = state.lastMovementFrame();
        double px = prev != null ? prev.x() : 0.0;
        double py = prev != null ? prev.y() : 0.0;
        double pz = prev != null ? prev.z() : 0.0;
        float pyaw = prev != null ? prev.yaw() : 0.0f;
        float ppitch = prev != null ? prev.pitch() : 0.0f;
        boolean pground = prev != null && prev.onGround();

        boolean inLiquid = environmentSampler.isInLiquid(playerId);
        boolean gliding = environmentSampler.isGliding(playerId);

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            double x = flying.hasPositionChanged() ? flying.getLocation().getX() : px;
            double y = flying.hasPositionChanged() ? flying.getLocation().getY() : py;
            double z = flying.hasPositionChanged() ? flying.getLocation().getZ() : pz;
            float yaw = flying.hasRotationChanged() ? flying.getLocation().getYaw() : pyaw;
            float pitch = flying.hasRotationChanged() ? flying.getLocation().getPitch() : ppitch;
            PacketType mapped = (flying.hasPositionChanged() && flying.hasRotationChanged()) ? PacketType.POSITION_LOOK
                    : (flying.hasPositionChanged() ? PacketType.POSITION
                    : (flying.hasRotationChanged() ? PacketType.LOOK : PacketType.FLYING));
            return new PacketFrame(playerId, mapped, now, x, y, z, yaw, pitch, flying.isOnGround(), inLiquid, gliding, 0.0, state.nextSequenceId());
        }
        if (type == Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                return null;
            }
            double targetDistance = prev != null
                    ? environmentSampler.computeEyeToEntityDistance(px, py + environmentSampler.eyeHeight(playerId), pz, interact.getEntityId())
                    : 0.0;
            return new PacketFrame(playerId, PacketType.ATTACK_ENTITY, now, px, py, pz, pyaw, ppitch, pground, inLiquid, gliding, targetDistance, state.nextSequenceId());
        }
        if (type == Client.PLAYER_BLOCK_PLACEMENT || type == Client.USE_ITEM) {
            return new PacketFrame(playerId, PacketType.BLOCK_PLACE, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.PLAYER_DIGGING) {
            return new PacketFrame(playerId, PacketType.BLOCK_DIG, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.CLICK_WINDOW) {
            return new PacketFrame(playerId, PacketType.INVENTORY_ACTION, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.KEEP_ALIVE) {
            long id = new WrapperPlayClientKeepAlive(event).getId();
            return new PacketFrame(playerId, PacketType.KEEP_ALIVE_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, id);
        }
        if (type == Client.PONG) {
            int id = new WrapperPlayClientPong(event).getId();
            return new PacketFrame(playerId, PacketType.PING_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, id);
        }
        return null;
    }

    public PacketEngine packetEngine() {
        return packetEngine;
    }

    public PaperEnvironmentSampler environmentSampler() {
        return environmentSampler;
    }

    public String viaStatusSummary() {
        return "ViaVersion=" + viaVersionEnabled
                + ", ViaBackwards=" + viaBackwardsEnabled
                + ", ViaRewind=" + viaRewindEnabled;
    }
}
