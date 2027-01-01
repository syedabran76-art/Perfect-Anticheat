# Physics & Prediction Model

`MovementPredictor` (`:core`) evaluates legitimate candidate trajectories instead of relying on single rigid thresholds.

## Core Constants & Uncertainty
- `GRAVITY = 0.08`
- `VERTICAL_DRAG = 0.98`
- `JUMP_VELOCITY = 0.42`
- `STEP_HEIGHT = 0.60`
- `POSITION_COMPRESSION_UNCERTAINTY = 0.03` (accounts for client 0.03-block position-compression / tick quantization)

## Evaluated Vertical Candidates (`minVerticalResidual`)
1. Standard gravity & drag: `(previousDeltaY - 0.08) * 0.98`
2. Grounded support (`wasOnGround && collision.groundSupported()`): `actualDy ≈ 0.0`
3. Ceiling bonk (`collision.headBlocked()`): upward velocity clamped to `<= 0`
4. Step-up (`collision.horizontallyCollided() && wasOnGround && 0 <= dy <= 0.62`)
5. Cobweb (`collision.inCobweb()`): `previousDeltaY * 0.05` and `[-0.08, 0.06]`
6. Honey block slide (`collision.onHoney()`): `[-0.13, 0.02]` and `previousDeltaY * 0.4`
7. Liquid swim (`inLiquid`): `[-0.25, 0.45]`
8. Knockback / Explosion grace (`env.knockbackGrace()`): suppressed to `0.0` residual
9. Legacy 1.8 client margin (`env.isLegacy18Client()`)

## Horizontal Envelope (`maxHorizontalEnvelope`)
Multiplies base sprint-jump limit by verified environment factors:
- Ice / Blue Ice (`1.45x`), Slime (`1.25x`), Head-hitter ceiling (`1.22x`), Soul Sand / Soul Speed (`1.30x`), Speed effect (`1.40x`), Knockback grace (`1.85x`), Cobweb (`0.65x`), Honey (`0.85x`), TPS tolerance factor, RTT latency grace, and ViaVersion / Floodgate margins.
