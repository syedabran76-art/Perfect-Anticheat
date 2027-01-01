# Protocol & World/Entity Replication

Perfect Anticheat integrates with **PacketEvents** (`2.7.0`+ / `2.15.1`) via `PacketEventsBridge` (`:paper`) and translates client/server packets into transport-agnostic `PacketFrame` records (`:api`).

## Inbound Client Packets Decoded
- `FLYING`, `POSITION`, `POSITION_LOOK`, `LOOK` -> movement & rotation evaluation
- `INTERACT_ENTITY` (`ATTACK`) -> combat reach/aim with `CompensatedEntities` RTT+jitter hitbox rewind
- `USE_ITEM`, `PLAYER_DIGGING`, `HELD_ITEM_CHANGE` -> item-use state (`NoSlow`), digging/offhand-swap
- `VEHICLE_MOVE` -> `Movement.Vehicle` boat/mount evaluation
- `PLAYER_BLOCK_PLACEMENT`, `CLICK_WINDOW` -> interaction & inventory sequence tracking
- `KEEP_ALIVE`, `PONG` -> `LatencyCompensator` RTT & jitter measurement

## Outbound Server Packets Tracked
- `KEEP_ALIVE`, `PING` -> pending ping registration
- `ENTITY_VELOCITY` -> player knockback grace + tracked entity velocity
- `PLAYER_POSITION_AND_LOOK` -> teleport grace & setback anchor clear
- `CHUNK_DATA`, `UNLOAD_CHUNK`, `BLOCK_CHANGE`, `MULTI_BLOCK_CHANGE`, `RESPAWN` -> per-player `CompensatedWorld`
- `SPAWN_ENTITY`, `ENTITY_RELATIVE_MOVE`, `ENTITY_TELEPORT`, `DESTROY_ENTITIES`, `SET_PASSENGERS` -> per-player `CompensatedEntities`
