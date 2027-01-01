package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.entities.CompensatedEntities;
import com.narostudios.perfectanticheat.core.world.BlockCategory;
import com.narostudios.perfectanticheat.core.world.CompensatedWorld;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CompensatedWorldAndEntitiesTest {

    @Test
    void unloadedChunkReturnsIncompleteAndPhaseCheckStaysSilent() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        long t = 1_000_000_000L;

        // No chunks loaded for player -> world sample must be incomplete
        CompensatedWorld.WorldSample sample = engine.stateEngine().getOrCreate(player).world()
                .sampleCollision(10.5, 64.0, 10.5, 0.25, 1.8);
        assertTrue(sample.incomplete(), "Unloaded chunk must be marked incomplete");

        PacketFrame f1 = new PacketFrame(player, PacketType.POSITION, t, 10.0, 64.0, 10.0, 0f, 0f, true, false, false, 0.0, 1L);
        PacketFrame f2 = new PacketFrame(player, PacketType.POSITION, t + 50_000_000L, 10.5, 64.0, 10.0, 0f, 0f, true, false, false, 0.0, 2L);
        engine.process("Tester", f1, EnvironmentContext.NORMAL);
        List<ViolationEvent> alerts = engine.process("Tester", f2, EnvironmentContext.NORMAL);
        assertTrue(alerts.stream().noneMatch(a -> a.checkName().equals("Movement.PhaseAndStep")),
                "Must never flag PhaseAndStep on unloaded chunks");
    }

    @Test
    void loadedChunkDetectsSolidBlockPhaseAndEvictsAtMaxChunks() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        CompensatedWorld world = engine.stateEngine().getOrCreate(player).world();
        world.loadChunk(0, 0);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                world.setBlock(x, 63, z, BlockCategory.SOLID);
            }
        }
        // Place solid wall at x=5, y=64..65, z=5
        world.applyMultiBlockChange(
                new int[]{5, 5},
                new int[]{64, 65},
                new int[]{5, 5},
                new BlockCategory[]{BlockCategory.SOLID, BlockCategory.SOLID}
        );

        CompensatedWorld.WorldSample sample = world.sampleCollision(5.2, 64.0, 5.2, 0.25, 1.8);
        assertFalse(sample.incomplete());
        assertTrue(sample.collision().groundSupported());
        assertTrue(sample.collision().horizontallyCollided());

        long t = 2_000_000_000L;
        engine.process("Phaser", new PacketFrame(player, PacketType.POSITION, t, 4.5, 64.0, 5.2, 0f, 0f, true, false, false, 0.0, 1L), EnvironmentContext.NORMAL);
        engine.process("Phaser", new PacketFrame(player, PacketType.POSITION, t + 50_000_000L, 5.0, 64.0, 5.2, 0f, 0f, true, false, false, 0.0, 2L), EnvironmentContext.NORMAL);
        engine.process("Phaser", new PacketFrame(player, PacketType.POSITION, t + 100_000_000L, 5.3, 64.0, 5.2, 0f, 0f, true, false, false, 0.0, 3L), EnvironmentContext.NORMAL);
        assertTrue(engine.violationEngine().currentVl(player, "Movement.PhaseAndStep") > 0.0,
                "Confirmed loaded solid wall phase should accumulate Movement.PhaseAndStep VL");

        // Verify LRU bound at MAX_CHUNKS
        for (int i = 1; i <= CompensatedWorld.MAX_CHUNKS + 20; i++) {
            world.loadChunk(i, 10);
        }
        assertEquals(CompensatedWorld.MAX_CHUNKS, world.loadedChunkCount());
    }

    @Test
    void compensatedEntitiesRewindsMovingTargetWithinRttWindow() {
        CompensatedEntities entities = new CompensatedEntities();
        long t0 = 10_000_000_000L;
        entities.spawnEntity(42, "PLAYER", 0.0, 64.0, 2.8, 769, t0);
        // Target moves away to z = 4.6 at t0 + 80ms, player has 120ms RTT
        entities.moveEntityRelative(42, 0.0, 0.0, 1.8, t0 + 80_000_000L);
        entities.setPassengers(99, new int[]{42});
        assertEquals(99, entities.get(42).vehicleId());

        double rewoundDist = entities.rewindDistance(42, 0.0, 65.62, 0.0, t0 + 100_000_000L, 120.0, 20.0);
        assertTrue(rewoundDist <= 2.6, "RTT rewind should recover earlier 2.8-z (<=2.6 edge) position, got " + rewoundDist);

        entities.destroyEntities(new int[]{42});
        assertNull(entities.get(42));
    }

    @Test
    void noSlowAndVehicleChecksSeparateLegitimateFromCheating() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        long t = 5_000_000_000L;

        // Legitimate eating walk (0.09 blocks/tick)
        engine.process("Legit", new PacketFrame(player, PacketType.USE_ITEM, t, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 1L));
        for (int i = 1; i <= 8; i++) {
            List<ViolationEvent> res = engine.process("Legit", new PacketFrame(player, PacketType.POSITION, t + i * 50_000_000L, i * 0.09, 64, 0, 0f, 0f, true, false, false, 0.0, i + 1L));
            assertTrue(res.stream().noneMatch(v -> v.checkName().equals("Movement.NoSlow")));
        }

        // Cheating NoSlow (0.31 blocks/tick while using item)
        UUID cheater = UUID.randomUUID();
        engine.process("NoSlowUser", new PacketFrame(cheater, PacketType.USE_ITEM, t, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 1L));
        for (int i = 1; i <= 8; i++) {
            engine.process("NoSlowUser", new PacketFrame(cheater, PacketType.POSITION, t + i * 50_000_000L, i * 0.31, 64, 0, 0f, 0f, true, false, false, 0.0, i + 1L));
        }
        assertTrue(engine.violationEngine().currentVl(cheater, "Movement.NoSlow") > 0.0,
                "Sustained sprint-speed item use should accumulate Movement.NoSlow VL");

        // Vehicle speed cheat (1.8 blocks/tick without ice)
        UUID boatCheater = UUID.randomUUID();
        for (int i = 0; i <= 6; i++) {
            engine.process("BoatFly", new PacketFrame(boatCheater, PacketType.VEHICLE_MOVE, t + i * 50_000_000L, i * 1.8, 64, 0, 0f, 0f, false, true, false, 0.0, i + 1L));
        }
        assertTrue(engine.violationEngine().currentVl(boatCheater, "Movement.Vehicle") > 0.0,
                "Impossible non-ice boat speed should accumulate Movement.Vehicle VL");
    }
}
