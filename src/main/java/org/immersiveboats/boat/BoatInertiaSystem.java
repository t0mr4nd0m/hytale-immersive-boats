package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountSystems;
import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatSystems;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.modules.collision.TangiableEntitySpatialSystem;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.asset.EntityStatType;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.boat.BoatTrajectory.SurfaceStep;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.immersiveboats.boat.BoatTrajectory.SHORE_COAST_SPEED;
import static org.immersiveboats.boat.BoatTrajectory.STOP_SPEED;

public final class BoatInertiaSystem extends EntityTickingSystem<EntityStore> {
    private static final double BOAT_TURN_SPEED = 2.2;
    private static final double BANK_TURN_CORRECTION = 0.003;
    private static final double WATER_APPROACH_TIME = 0.15;
    static final double MAX_SPEED = 12.0;
    private static final float GROUND_STAMINA_PER_SECOND = 1.0f;
    private static final float GROUND_STAMINA_REGEN_DELAY = -0.5f;
    private static final double MAX_SAMPLE_DISTANCE = 1.5;
    private static final double IMPACT_SPLASH_INTERVAL = 0.10;
    private static final double ICE_WALL_FRICTION = 0.10;
    private static final double ICE_SPIN_IMPULSE_FACTOR = 1.55;
    private static final double ICE_SPIN_TRANSFER = 0.22;
    private static final double ICE_SPIN_DRAG = 2.8;
    private static final double MAX_ICE_SPIN = 3.0;
    private static final double SPRINT_THRUST_MULTIPLIER = 1.5;

    private final ComponentType<EntityStore, Inertia> inertia;
    private final ComponentType<EntityStore, BoatKnockdownSystem.Pending> pendingKnockdown;
    private final BoatPhysicsSettings physics;
    private final BoatWakeSystem wake;
    private final BoatControllerHandoff controllerHandoff;
    private final Query<EntityStore> query = Query.and(BoatComponent.getComponentType(),
            TransformComponent.getComponentType(), BoundingBox.getComponentType());
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.AFTER, MountSystems.HandleMountInput.class),
            new SystemDependency<>(Order.AFTER, BoatSystems.IdlePhysics.class),
            new SystemDependency<>(Order.AFTER, TangiableEntitySpatialSystem.class),
            new SystemDependency<>(Order.BEFORE, TransformSystems.EntityTrackerUpdate.class),
            new SystemDependency<>(Order.BEFORE, BoatWakeSystem.class));

    public BoatInertiaSystem(ComponentType<EntityStore, Inertia> inertia,
                             ComponentType<EntityStore, BoatKnockdownSystem.Pending> pendingKnockdown,
                             BoatPhysicsSettings physics, BoatWakeSystem wake) {
        this.inertia = inertia;
        this.pendingKnockdown = pendingKnockdown;
        this.physics = physics;
        this.wake = wake;
        this.controllerHandoff = new BoatControllerHandoff(inertia);
    }

    public void registerControls(JavaPlugin plugin) {
        for (var control : BoatControl.values()) {
            plugin.registerInputAction(PlayerInputActionEvent.Started.class, control.action,
                    event -> updateControl(event.getPlayerRef(), control, true));
            plugin.registerInputAction(PlayerInputActionEvent.Completed.class, control.action,
                    event -> updateControl(event.getPlayerRef(), control, false));
            plugin.registerInputAction(PlayerInputActionEvent.Canceled.class, control.action,
                    event -> updateControl(event.getPlayerRef(), control, false));
        }
    }

    private void updateControl(Ref<EntityStore> player, BoatControl control, boolean pressed) {
        var state = findDriverState(player);
        if (state == null) {
            return;
        }
        state.trackDriver(player);
        if (pressed) {
            state.controls.add(control);
        } else {
            state.controls.remove(control);
        }
    }

    private Inertia findDriverState(Ref<EntityStore> player) {
        var store = player.getStore();
        var mounted = store.getComponent(player, MountedComponent.getComponentType());
        var boat = mounted == null ? null : mounted.getMountedToEntity();
        if (boat == null || !boat.isValid() || mounted.getSeatIndex() != MountedComponent.DRIVER_SEAT_INDEX) {
            return null;
        }
        var state = store.getComponent(boat, inertia);
        var settings = physics.state();
        if (state == null || !settings.enabled()) {
            return null;
        }
        return state;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    @Nonnull
    public Set<Dependency<EntityStore>> getDependencies() {
        return dependencies;
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        if (dt <= 0) {
            return;
        }
        try (var fluids = BoatFluidReader.acquire(store.getExternalData().getWorld().getChunkStore());
             var environment = BoatEnvironment.acquire(fluids, commands)) {
            updateBoat(dt, index, chunk, commands, fluids, environment);
        }
    }

    private void updateBoat(float dt, int index, ArchetypeChunk<EntityStore> chunk,
                            CommandBuffer<EntityStore> commands, BoatFluidReader fluids, BoatEnvironment environment) {
        var boat = chunk.getReferenceTo(index);
        var settings = physics.state();
        var state = chunk.getComponent(index, inertia);
        var bounds = settings.enabled()
                ? BoatHull.bounds(chunk.getComponent(index, ModelComponent.getComponentType()),
                        chunk.getComponent(index, BoundingBox.getComponentType()))
                : null;
        if (bounds == null) {
            // Return the mount to its native controller if custom physics cannot run.
            if (state != null) {
                state.animations.clear(commands, boat, state.serverDriver);
                if (state.serverDriver == null) {
                    commands.removeComponent(boat, inertia);
                } else {
                    controllerHandoff.queueControllerChange(commands, state, state.serverDriver, boat, BoatControllerHandoff.Target.NATIVE);
                }
            }
            return;
        }
        var transform = chunk.getComponent(index, TransformComponent.getComponentType());
        assert transform != null;
        var position = transform.getPosition();
        var riders = chunk.getComponent(index, MountedByComponent.getComponentType());
        var driver = riders == null ? null : riders.getPassengerInSeat(MountedComponent.DRIVER_SEAT_INDEX, commands);
        var driverMount = driver != null && driver.isValid()
                ? commands.getComponent(driver, MountedComponent.getComponentType()) : null;
        boolean piloted = BoatControllerHandoff.isDriverMount(driverMount, boat);
        if (state == null) {
            var fresh = new Inertia();
            fresh.previous.set(position);
            fresh.piloted = piloted;
            commands.addComponent(boat, inertia, fresh);
            return;
        }

        state.splashCooldown = Math.max(0, state.splashCooldown - dt);
        state.npcImpactCooldown = Math.max(0, state.npcImpactCooldown - dt);
        boolean iceEnabled = settings.canDriveOnIce();
        var npcTuning = settings.npc();
        state.trackDriver(piloted ? driver : null);
        float yaw = transform.getRotation().yaw();
        boolean nativeDriver = piloted && BoatControllerHandoff.isNativeController(driverMount);
        boolean sameServerDriver = BoatControllerHandoff.hasServerControl(state.serverDriver, driver, boat, driverMount);
        // Native drivers handle their own climbs. Keep an ongoing server climb across the bank.
        if ((piloted && !sameServerDriver) || (!iceEnabled && state.shore.surfaceStep != null
                && state.shore.surfaceStep.support() == BoatHull.Support.ICE)) {
            state.shore.surfaceStep = null;
        }
        int throttle = (state.controls.contains(BoatControl.FORWARD) ? 1 : 0)
                - (state.controls.contains(BoatControl.REVERSE) ? 1 : 0);
        if (throttle < 0) {
            state.cancelStepForReverse();
        }
        var movement = chunk.getComponent(index, MovementStatesComponent.getComponentType());
        var riderMovement = piloted ? commands.getComponent(driver, MovementStatesComponent.getComponentType()) : null;
        state.sprinting = piloted && (throttle > 0 && state.controls.contains(BoatControl.SPRINT)
                || nativeDriver && (isSprinting(movement) || isSprinting(riderMovement)));
        var collisionBoxes = state.collisionBoxes(bounds, yaw);
        var hull = collisionBoxes.hull;
        boolean nativeNpcHit = false;
        state.shore.waterApproachTime = Math.max(0, state.shore.waterApproachTime - dt);
        if (nativeDriver) {
            if (state.piloted && canSampleVelocity(state.previous, position)) {
                sampleVelocity(state.previous, position, dt, state.velocity);
                var travel = position.sub(state.previous, new Vector3d());
                var npcHit = firstBlockingNpc(commands, boat, state,
                        collisionBoxes.full(), state.previous, travel, 1, npcTuning);
                if (npcHit != null) {
                    position.set(state.previous).fma(npcHit.safeFraction(), travel);
                    state.velocity.zero();
                    state.shore.waterApproachTime = 0;
                    nativeNpcHit = true;
                }
            } else {
                state.velocity.zero();
                state.shore.waterApproachTime = 0;
            }
        }
        var vanillaVelocity = chunk.getComponent(index, Velocity.getComponentType());
        double verticalTravel = position.y - state.previous.y;
        if (npcTuning.collisions() && (!piloted || sameServerDriver) && verticalTravel != 0
                && canSampleVelocity(state.previous, position)) {
            var start = new Vector3d(position.x, state.previous.y, position.z);
            var travel = new Vector3d(0, verticalTravel, 0);
            var npcHit = BoatNpcCollisions.firstHit(commands, boat,
                    collisionBoxes.full(), start, travel);
            if (npcHit != null) {
                position.y = start.y + verticalTravel * npcHit.safeFraction();
                if (vanillaVelocity != null) {
                    vanillaVelocity.setY(0);
                }
            }
        }
        // Vertical NPC collisions may have adjusted the keel since the start of this tick.
        environment.prepare(position, collisionBoxes);
        var fluid = environment.sampleSurface(sameServerDriver);
        int turn = (state.controls.contains(BoatControl.LEFT) ? 1 : 0)
                - (state.controls.contains(BoatControl.RIGHT) ? 1 : 0);
        boolean sprintHeld = state.controls.contains(BoatControl.SPRINT);
        boolean landInput = hasGroundInput(settings.land().staminaPercent(), sprintHeld, throttle, turn);
        int fluidSpeed = effectiveFluidSpeed(fluid, position.y + hull.bottom(), settings);
        boolean checkBankTurn = piloted && settings.canDriveOnLand() && landInput
                && fluidSpeed == 100
                && canStartBankTurn(turn, nativeDriver && driver.equals(state.refreshDriver()),
                        state.previous, position, fluid, position.y + hull.bottom());
        var contact = environment.observe(fluid, sameServerDriver,
                piloted || state.animations.hasBoatAnimation() || state.serverDriver != null, iceEnabled,
                checkBankTurn || (piloted && throttle < 0) || state.shore.shoreMomentum,
                piloted || iceEnabled || state.velocity.lengthSquared() > 0 || state.shore.waterApproachTime > 0);
        boolean afloat = contact.afloat();
        var support = contact.support();
        boolean limitedFluid = piloted && afloat && fluidSpeed < 100;
        boolean fluidBlocked = limitedFluid && fluidSpeed == 0;
        // The native water controller can report a shortened or zero step when it hits the bank.
        var entryVelocity = surfaceEntryVelocity(state.velocity, state.shore.waterApproach, state.shore.waterApproachTime, yaw, throttle);
        if (state.shore.surfaceStep == null && !nativeNpcHit && !fluidBlocked
                && canPlanSurfaceStep(afloat, state.shore.waterApproachTime, piloted, sameServerDriver && limitedFluid, entryVelocity, throttle)) {
            state.setSurfaceStep(BoatTrajectory.planSurfaceStep(commands, position, collisionBoxes, entryVelocity,
                    throttle, iceEnabled, piloted));
        }
        boolean steppingAshore = state.shore.surfaceStep != null;
        // The native water controller moves the hull directly and leaves server Velocity at zero.
        boolean unsupported = false;
        boolean trackFall = settings.fall().enabled() && riders != null && !steppingAshore
                && position.y <= state.previous.y;
        if (trackFall && (position.y < state.previous.y || !Double.isNaN(state.fallStartY))) {
            if (!environment.hasBuoyantWater(sameServerDriver, contact)) {
                var fallSupport = (iceEnabled || piloted) && !afloat ? support : environment.supportBelow();
                unsupported = fallSupport == BoatHull.Support.NONE;
            }
        }
        if (unsupported && position.y < state.previous.y && Double.isNaN(state.fallStartY)) {
            state.fallStartY = state.previous.y;
        }
        boolean dismountForFall = trackFall && state.fallStartY - position.y >= settings.fall().height();
        if (!unsupported || dismountForFall) {
            state.fallStartY = Double.NaN;
        }
        boolean dismountDriver = dismountForFall && piloted
                && commands.getComponent(driver, PlayerRef.getComponentType()) != null;
        boolean onIce = iceEnabled && support == BoatHull.Support.ICE;
        if (sameServerDriver && !onIce && !state.shore.shoreMomentum && support != BoatHull.Support.NONE
                && vanillaVelocity != null && vanillaVelocity.getY() < 0) {
            // The probe can see a block just before IdlePhysics actually lands on it.
            support = BoatHull.Support.NONE;
        }
        // A stationary hull can straddle the waterline while still resting on the bank.
        boolean turningOnBank = checkBankTurn && support == BoatHull.Support.SOLID;
        if (turningOnBank) afloat = false;
        boolean onMud = !afloat && support == BoatHull.Support.MUD;
        boolean onSnow = !afloat && support == BoatHull.Support.SNOW;
        boolean onSoftGround = onMud || onSnow;
        boolean onLand = !onSoftGround && (!afloat || state.shore.shoreMomentum)
                && !onIce && support != BoatHull.Support.NONE;
        // Keep the rider and boat animations in sync even when propulsion is disabled.
        boolean rowingInPlace = piloted && !afloat && allowsStationaryRowing(support, settings);
        // Keep vanilla braking until the first stationary sample, without a settling timer.
        boolean landStart = settings.canDriveOnLand() && nativeDriver && landInput && onLand
                && (turningOnBank || stoppedOnLand(state.previous, position));
        boolean landControl = landStart || (settings.canDriveOnLand() && sameServerDriver);
        boolean fluidContact = piloted && allowsNativeFluid(onIce, onSoftGround)
                && touchesNavigableFluid(afloat, environment::hullTouchesWater, environment::touchesCurrent);
        // A wet corner can stop vanilla propulsion while the hull is still resting on the bank.
        // Only override a stalled start, never a normal approach from dry land.
        state.shore.groundedStart = keepGroundedStart(state.shore.groundedStart, landStart,
                landControl && landInput && support == BoatHull.Support.SOLID, afloat, fluidContact);
        // Client-driven boats send absolute positions, so slowing a single server sample is insufficient.
        boolean nativeFluid = fluidContact && !turningOnBank && !state.shore.groundedStart && !limitedFluid;
        // A wet hull edge can trigger native control before the center is buoyant.
        boolean iceExit = iceEnabled && sameServerDriver && nativeFluid && !onLand
                && carriesIceSpeed(state.iceMomentum, afloat, fluid.fluid(), state.velocity);
        boolean canDrive = limitedFluid || onIce || onSoftGround || onLand || (iceExit && afloat);
        boolean steppingOntoLand = steppingAshore && state.shore.surfaceStep.support() == BoatHull.Support.SOLID;
        if (piloted || nativeNpcHit || throttle < 0 || (!onLand && !steppingOntoLand)) {
            state.shore.shoreMomentum = false;
        } else if (!state.shore.shoreMomentum && (steppingOntoLand || (support == BoatHull.Support.SOLID
                && state.shore.waterApproachTime > 0))) {
            state.velocity.set(shoreCoastVelocity(entryVelocity));
            state.shore.shoreMomentum = state.velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED;
            state.shore.waterApproachTime = 0;
        }
        boolean coastingOnLand = onLand && state.shore.shoreMomentum;
        if (onLand && !nativeFluid) {
            state.sprinting = false;
        }
        state.iceMomentum = iceExit || (iceEnabled && !afloat
                && (onIce || state.iceMomentum && support == BoatHull.Support.NONE));
        boolean wantsServerControl = piloted && !dismountDriver
                && (steppingAshore || iceExit || limitedFluid || (nativeNpcHit && !nativeFluid)
                || keepsServerControl(sameServerDriver, nativeFluid, support, landControl || rowingInPlace));
        boolean serverDriven = wantsServerControl && sameServerDriver;
        boolean softGroundBlocked = (onMud && !settings.canDriveOnMud()) || (onSnow && !settings.canDriveOnSnow());
        if (serverDriven && onSoftGround && !softGroundBlocked && !steppingAshore) {
            int cost = onSnow ? settings.snowStaminaPercent() : settings.mudStaminaPercent();
            if (nativeNpcHit || !hasGroundInput(cost, sprintHeld, throttle, turn)
                    || !spendGroundStamina(commands, driver, dt, cost)) {
                // Stop active input, but allow existing momentum to decay naturally.
                throttle = 0;
                turn = 0;
                state.sprinting = false;
            }
        }
        boolean landDriveBlocked = !steppingAshore && onLand && !coastingOnLand
                && !(serverDriven && support == BoatHull.Support.SOLID && settings.canDriveOnLand()
                && !nativeNpcHit && landInput
                && spendGroundStamina(commands, driver, dt, settings.land().staminaPercent()));
        boolean driveBlocked = landDriveBlocked || softGroundBlocked || fluidBlocked;
        if ((serverDriven && driveBlocked) || (nativeDriver && wantsServerControl && onLand)) {
            state.velocity.zero();
        } else if (wantsServerControl && !sameServerDriver && !onLand && !state.shore.shoreMomentum) {
            state.velocity.set(entryVelocity);
        }
        if (afloat && !onLand && !steppingAshore && !nativeNpcHit
                && entryVelocity == state.velocity && state.velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED) {
            state.shore.rememberApproach(state.velocity);
        }
        if (state.serverDriver != null && !(dismountDriver && driver.equals(state.serverDriver))
                && !serverDriven) {
            controllerHandoff.queueControllerChange(commands, state, state.serverDriver, boat, BoatControllerHandoff.Target.NATIVE);
        }
        if (state.readyForPassenger(wantsServerControl && nativeDriver ? driver : null)) {
            controllerHandoff.queueControllerChange(commands, state, driver, boat, BoatControllerHandoff.Target.PASSENGER);
        }
        state.animations.update(commands, boat, driver, state.serverDriver, dismountDriver, wantsServerControl,
                serverDriven, !nativeFluid && !afloat && support != BoatHull.Support.NONE
                        && !(piloted && support == BoatHull.Support.SOLID && !wantsServerControl), iceEnabled, piloted,
                throttle, turn, state.sprinting);
        if (!onIce || settings.ice().impactSpin() == 0 || !canSampleVelocity(state.previous, position)) {
            state.angularVelocity = 0;
        }
        if ((!piloted || serverDriven) && !driveBlocked && !steppingAshore && canDrive) {
            // Keep the native heading on the tick we take over the mount.
            float nextYaw = sameServerDriver ? steerBoat(yaw, turn, dt) : yaw;
            if (onIce && state.angularVelocity != 0) {
                nextYaw = (float) Math.IEEEremainder(
                        nextYaw + state.angularVelocity * Math.min(dt, 0.1), Math.TAU);
                state.angularVelocity *= Math.exp(-ICE_SPIN_DRAG * dt);
                if (Math.abs(state.angularVelocity) < 0.01) {
                    state.angularVelocity = 0;
                }
            }
            var turned = nextYaw == yaw ? null : collisionBoxes.turned(nextYaw);
            if (turned != null && BoatTrajectory.canTurn(commands, position, turned)) {
                state.cachedBoxes = turned;
                collisionBoxes = turned;
                yaw = nextYaw;
                hull = collisionBoxes.hull;
                transform.getRotation().setYaw(yaw);
                var head = chunk.getComponent(index, HeadRotation.getComponentType());
                if (head != null) {
                    head.setRotation(transform.getRotation());
                }
            }
        }
        boolean stroke = state.animations.advanceStroke(dt);
        if (piloted) {
            var motion = BoatMovement.piloted(serverDriven, nativeNpcHit,
                    driveBlocked, canDrive, support);
            boolean groundDrive = motion == BoatMovement.DRIVE && !limitedFluid
                    && (onIce || onSoftGround || (onLand && landInput));
            if (stroke && serverDriven && !steppingAshore && (rowingInPlace || groundDrive)) {
                wake.emitOarEffects(commands, fluids, hull, position, throttle, turn);
            }
            if (serverDriven && steppingAshore) {
                state.shore.surfaceStep = advanceSurfaceStep(commands, boat, state, fluids, position, collisionBoxes, dt, npcTuning).remaining();
            } else if (motion == BoatMovement.DRIVE) {
                boolean accelerating = throttle != 0;
                var surface = GlideSurface.forContact(onIce, onMud, onSnow, onLand);
                if (limitedFluid || onSoftGround) {
                    double thrust = state.sprinting ? throttle * SPRINT_THRUST_MULTIPLIER : throttle;
                    int speed = onSnow ? settings.snowSpeedPercent() : onMud ? settings.mudSpeedPercent() : fluidSpeed;
                    GlideSurface.accelerateOnFluid(state.velocity, yaw, thrust, dt, speed);
                } else if (surface == GlideSurface.LAND) {
                    GlideSurface.accelerateOnLand(state.velocity, yaw, throttle, dt, settings.land().speedPercent());
                } else if (accelerating) {
                    double thrust = state.sprinting ? throttle * SPRINT_THRUST_MULTIPLIER : throttle;
                    surface.accelerate(state.velocity, yaw, thrust, dt, settings.ice());
                }
                drift(commands, boat, state, fluids, position, collisionBoxes, dt, surface, accelerating, settings);
                if (onLand && !turningOnBank && !state.shore.groundedStart && hull.touchesWater(fluids, position, false)) {
                    controllerHandoff.queueControllerChange(commands, state, driver, boat, BoatControllerHandoff.Target.NATIVE);
                }
            } else if (motion == BoatMovement.AIR) {
                // Hytale handles vertical motion. Carry the horizontal momentum over the edge.
                drift(commands, boat, state, fluids, position, collisionBoxes, dt, GlideSurface.AIR, false, settings);
            } else if (!serverDriven && sameServerDriver) {
                sampleVelocity(state.previous, position, dt, state.velocity);
            }
            if (serverDriven) {
                var riderTransform = commands.getComponent(driver, TransformComponent.getComponentType());
                if (riderTransform != null) {
                    riderTransform.getPosition().set(position);
                }
            }
            state.impacts.clearHistory();
        } else {
            if (position.distanceSquared(state.previous) > MAX_SAMPLE_DISTANCE * MAX_SAMPLE_DISTANCE) {
                state.velocity.zero();
                state.impacts.clearHistory();
            }
            var motion = BoatMovement.unpiloted(steppingAshore, coastingOnLand, afloat || onIce || onSoftGround, state.iceMomentum);
            if (motion == BoatMovement.STEP) {
                state.impacts.clearHistory();
                state.shore.surfaceStep = advanceSurfaceStep(commands, boat, state, fluids, position, collisionBoxes, dt, npcTuning).remaining();
            } else if (motion == BoatMovement.COAST) {
                state.impacts.clearHistory();
                drift(commands, boat, state, fluids, position, collisionBoxes, dt, GlideSurface.LAND, false, settings);
                if (state.velocity.lengthSquared() < STOP_SPEED * STOP_SPEED) {
                    state.shore.shoreMomentum = false;
                }
            } else if (motion == BoatMovement.DRIFT_WITH_IMPACTS) {
                if ((settings.entityPushing() || settings.boatCollisions())
                        && (riders == null || riders.getPassengers().stream().noneMatch(Ref::isValid))) {
                    var impulse = state.impacts.receiveImpact(commands, boat, hull, state.previous, position, state.velocity,
                            dt, settings);
                    if (afloat && impulse.lengthSquared() > 0 && state.splashCooldown == 0) {
                        wake.emitImpact(fluids, commands, hull, position, impulse);
                        state.splashCooldown = IMPACT_SPLASH_INTERVAL;
                    }
                } else {
                    state.impacts.clearHistory();
                }
                drift(commands, boat, state, fluids, position, collisionBoxes, dt,
                        GlideSurface.forContact(onIce, onMud, onSnow, false), false, settings);
            } else if (motion == BoatMovement.AIR) {
                state.impacts.clearHistory();
                drift(commands, boat, state, fluids, position, collisionBoxes, dt, GlideSurface.AIR, false, settings);
            } else {
                state.velocity.zero();
                state.impacts.clearHistory();
            }
        }

        if (dismountForFall && riders != null) {
            for (var rider : riders.getPassengers()) {
                if (!rider.isValid() || commands.getComponent(rider, PlayerRef.getComponentType()) == null) {
                    continue;
                }
                var mounted = commands.getComponent(rider, MountedComponent.getComponentType());
                if (mounted != null && boat.equals(mounted.getMountedToEntity())) {
                    commands.tryRemoveComponent(rider, MountedComponent.getComponentType());
                }
            }
        }
        if (dismountDriver) {
            state.trackDriver(null);
        }
        state.piloted = piloted && !dismountDriver;
        state.previous.set(position);
    }

    private static boolean spendGroundStamina(CommandBuffer<EntityStore> commands, Ref<EntityStore> driver, float dt,
                                            int staminaPercent) {
        if (staminaPercent == 0) return true;
        var stats = commands.getComponent(driver, EntityStatMap.getComponentType());
        int staminaIndex = DefaultEntityStatTypes.getStamina();
        var stamina = stats == null ? null : stats.get(staminaIndex);
        if (stamina == null || dt <= 0) {
            return false;
        }
        var regenDelay = stats.get(EntityStatType.getAssetMap().getIndex("StaminaRegenDelay"));
        if (regenDelay != null) {
            stats.minStatValue(regenDelay.getIndex(), GROUND_STAMINA_REGEN_DELAY);
        }
        float current = stamina.get();
        if (current <= 0) {
            return false;
        }
        float cost = GROUND_STAMINA_PER_SECOND * (staminaPercent / 100.0f) * dt;
        stats.setStatValue(staminaIndex, Math.max(0, current - cost));
        return stamina.get() < current;
    }

    private static boolean isSprinting(MovementStatesComponent movement) {
        return movement != null && movement.getMovementStates().sprinting;
    }

    private BoatNpcCollisions.Hit firstBlockingNpc(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                                   Inertia state, Box[] boxes, Vector3d position, Vector3d travel,
                                                   double availableFraction, BoatPhysicsSettings.NpcTuning tuning) {
        return BoatNpcCollisions.resolve(commands, boat, state.inputDriver, boxes, position, travel,
                availableFraction, tuning, pendingKnockdown, state.sprinting, state.npcImpactCooldown,
                state.velocity, cooldown -> state.npcImpactCooldown = cooldown);
    }

    static boolean carriesIceSpeed(boolean iceMomentum, boolean afloat, BoatWaterSurface.Fluid fluid,
                                   Vector3d velocity) {
        // Changing the mount controller cannot transfer horizontal momentum to the client.
        // Keep driving through the water speed threshold, even with the throttle held.
        return iceMomentum && (!afloat || fluid.usesWaterHandling())
                && velocity.lengthSquared() > STOP_SPEED * STOP_SPEED;
    }

    static boolean allowsStationaryRowing(BoatHull.Support support, BoatPhysicsSettings.State settings) {
        return switch (support) {
            case SOLID -> !settings.land().enabled();
            case ICE -> !settings.ice().enabled();
            case MUD, SNOW, NONE -> false;
        };
    }

    static boolean keepsServerControl(boolean alreadyServerDriven, boolean touchesFluid, BoatHull.Support support,
                                      boolean landControl) {
        return !touchesFluid && switch (support) {
            case SOLID -> landControl;
            case NONE -> alreadyServerDriven;
            case ICE, MUD, SNOW -> true;
        };
    }

    // At a muddy or snowy bank the hull can overlap fluid while the boat is still grounded.
    static boolean allowsNativeFluid(boolean onIce, boolean onSoftGround) {
        return !onIce && !onSoftGround;
    }

    static boolean touchesNavigableFluid(boolean afloat, BooleanSupplier hullTouchesWater, BooleanSupplier touchesCurrent) {
        return afloat || hullTouchesWater.getAsBoolean() || touchesCurrent.getAsBoolean();
    }

    static boolean canPlanSurfaceStep(boolean afloat, double approachTime, boolean piloted,
                                      boolean serverFluid, Vector3d entryVelocity, int throttle) {
        if (piloted) {
            return serverFluid && afloat && throttle >= 0
                    && (throttle > 0 || entryVelocity.lengthSquared() >= STOP_SPEED * STOP_SPEED);
        }
        return (afloat || approachTime > 0) && entryVelocity.lengthSquared() >= STOP_SPEED * STOP_SPEED;
    }

    static Vector3d shoreCoastVelocity(Vector3d approach) {
        var coast = new Vector3d(approach.x, 0, approach.z);
        if (coast.lengthSquared() > SHORE_COAST_SPEED * SHORE_COAST_SPEED) {
            coast.normalize(SHORE_COAST_SPEED);
        }
        return coast;
    }

    static Vector3d surfaceEntryVelocity(Vector3d current, Vector3d approach, double remaining, float yaw, int throttle) {
        if (throttle != 0) {
            double x = -throttle * Math.sin(yaw);
            double z = -throttle * Math.cos(yaw);
            boolean approachMatches = approach.x * x + approach.z * z > 0;
            if (current.x * x + current.z * z < 0) {
                return remaining > 0 && approachMatches ? approach : new Vector3d();
            }
            if (!approachMatches) {
                return current;
            }
        }
        return remaining > 0 && (current.dot(approach) < 0 || current.lengthSquared() < approach.lengthSquared())
                ? approach : current;
    }

    private BoatTrajectory.StepResult advanceSurfaceStep(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state,
                                           BoatTrajectory.Storage storage, Vector3d position, BoatCollisionBoxes collisionBoxes, double dt,
                                           BoatPhysicsSettings.NpcTuning npcTuning) {
        var boxes = collisionBoxes.full();
        var step = Objects.requireNonNull(state.surfaceStep());
        var motion = BoatTrajectory.stepMotion(step, position, dt);
        var lifted = position.add(motion.lift(), new Vector3d());
        if (!BoatTrajectory.pathLoaded(storage, boxes, position, motion.lift())
                || !BoatTrajectory.pathLoaded(storage, boxes, lifted, motion.travel())) {
            state.velocity.zero();
            return BoatTrajectory.stepResult(motion, 0, true, false);
        }
        var result = BoatTrajectory.surfaceStepCollisions();
        var lift = motion.lift();
        if (lift.y > 0) {
            if (npcTuning.collisions()
                    && BoatNpcCollisions.firstHit(commands, boat, boxes, position, lift) != null) {
                return BoatTrajectory.stepResult(motion, 0, true, false);
            }
            if (BoatTrajectory.isLiftBlocked(commands, boxes, position, lift, result)) {
                return BoatTrajectory.stepResult(motion, 0, true, false);
            }
            position.add(lift);
        }
        var travel = motion.travel();
        double allowed = BoatTrajectory.surfaceStepTravelFraction(commands, boxes, position, travel, result);
        var npcHit = firstBlockingNpc(commands, boat, state, boxes, position, travel, allowed, npcTuning);
        if (npcHit != null) {
            state.velocity.zero();
            position.fma(npcHit.safeFraction(), travel);
            return BoatTrajectory.stepResult(motion, 0, true, false);
        }
        position.fma(allowed, travel);
        // A wall can shorten the last horizontal segment after the hull has climbed onto the bank.
        boolean landed = motion.remaining() == null && allowed < 1 && step.support().isBank()
                && position.y >= step.destination().y() - BoatHull.ICE_CONTACT_TOLERANCE
                && BoatHull.supportBelow(commands, position, boxes) == step.support();
        return BoatTrajectory.stepResult(motion, allowed, false, landed);
    }

    static float steerBoat(float yaw, int turn, double dt) {
        return turn == 0 ? yaw : (float) Math.IEEEremainder(
                yaw + turn * BOAT_TURN_SPEED * Math.min(dt, 0.1), Math.TAU);
    }

    static int effectiveFluidSpeed(BoatWaterSurface.Surface surface, double bottom, BoatPhysicsSettings.State settings) {
        if (!settings.controlsFluidSpeed()) return 100;
        int speed = fluidSpeedPercent(surface.fluid(), settings.slimeSpeedPercent(), settings.lavaSpeedPercent(),
                settings.tarSpeedPercent(), settings.poisonSpeedPercent());
        return canLimitFluidSpeed(surface, bottom, speed) ? speed : 100;
    }

    static boolean canLimitFluidSpeed(BoatWaterSurface.Surface surface, double bottom, int speedPercent) {
        // Native movement sees lower currents before the keel reaches them. Only take control
        // when the server will also consider the boat buoyant on the next tick.
        return speedPercent < 100 && !surface.falling() && BoatEnvironment.isBuoyant(surface.height(), bottom);
    }

    static int fluidSpeedPercent(BoatWaterSurface.Fluid fluid, int slime, int lava, int tar, int poison) {
        return switch (fluid) {
            case SLIME -> slime;
            case LAVA -> lava;
            case TAR -> tar;
            case POISON -> poison;
            case WATER, NONE -> 100;
        };
    }

    static void sampleVelocity(Vector3d before, Vector3d after, double dt, Vector3d out) {
        if (!canSampleVelocity(before, after)) {
            out.zero();
            return;
        }
        out.set(after.x - before.x, 0, after.z - before.z);
        double distance = out.length();
        out.mul(Math.min(1 / dt, MAX_SPEED / Math.max(distance, 1e-9)));
    }

    private static boolean canSampleVelocity(Vector3d before, Vector3d after) {
        return Math.hypot(after.x - before.x, after.z - before.z) <= MAX_SAMPLE_DISTANCE
                && Math.abs(after.y - before.y) <= 1;
    }

    private void drift(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state,
                              BoatTrajectory.Storage storage, Vector3d position,
                              BoatCollisionBoxes collisionBoxes, double dt, GlideSurface surface, boolean accelerating,
                              BoatPhysicsSettings.State settings) {
        var tuning = settings.ice();
        var velocity = state.velocity;
        if (!accelerating && velocity.lengthSquared() < STOP_SPEED * STOP_SPEED) {
            velocity.zero();
            return;
        }
        var path = BoatTrajectory.driftPath(commands, storage, position, collisionBoxes, velocity, dt,
                surface != GlideSurface.WATER || state.iceMomentum);
        if (path == null) {
            velocity.zero();
            return;
        }
        var travel = path.travel();
        var npcHit = firstBlockingNpc(commands, boat, state, path.boxes(), position, travel, path.npcTravelLimit(), settings.npc());
        if (npcHit != null) {
            position.fma(npcHit.safeFraction(), travel);
            if (surface == GlideSurface.ICE) {
                applyIceRebound(state, collisionBoxes.hull, npcHit.nx(), npcHit.nz(), npcHit.contactX(), npcHit.contactZ(), tuning);
            } else {
                velocity.zero();
            }
            return;
        }
        if (path.fraction() < 1 && (surface == GlideSurface.SNOW || surface == GlideSurface.MUD)
                && trySoftGroundStep(commands, boat, storage, position, collisionBoxes, path, settings)) {
            surface.applyDrag(velocity, dt, accelerating, tuning);
            return;
        }
        position.fma(path.fraction(), travel);
        var contact = surface == GlideSurface.ICE ? path.contactAt(position) : null;
        if (contact != null) {
            applyIceRebound(state, collisionBoxes.hull, contact.nx(), contact.nz(), contact.x(), contact.z(), tuning);
        } else if (path.fraction() < 1) {
            velocity.zero();
        } else {
            if (surface == GlideSurface.LAND && accelerating) {
                GlideSurface.applyLandSprintDrag(velocity, dt, settings.land().speedPercent());
            } else {
                surface.applyDrag(velocity, dt, accelerating, tuning);
            }
        }
    }

    // Snow and mud can support the keel at 7/8 of a block. Only clear that small lip.
    static double softGroundLift(double keel, BoatTrajectory.DriftHit hit, BoatPhysicsSettings.State settings) {
        boolean enabled = switch (hit.support()) {
            case SOLID -> settings.canDriveOnLand();
            case ICE -> settings.canDriveOnIce();
            default -> false;
        };
        double rise = hit.y() + 1.0 - keel;
        if (!enabled || rise <= 0 || rise > 0.125 + BoatHull.ICE_CONTACT_TOLERANCE) return 0;
        return rise + BoatHull.ICE_CONTACT_TOLERANCE;
    }

    private static boolean trySoftGroundStep(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                             BoatTrajectory.Storage storage, Vector3d position, BoatCollisionBoxes boxes,
                                             BoatTrajectory.DriftPath path, BoatPhysicsSettings.State settings) {
        var hit = path.firstHit();
        if (hit == null) return false;
        double height = softGroundLift(position.y + boxes.hull.bottom(), hit, settings);
        if (height == 0) return false;

        // Retry only this tick's displacement, in either direction. Commit both sweeps together.
        var lift = new Vector3d(0, height, 0);
        var lifted = position.add(lift, new Vector3d());
        var travel = path.travel();
        var full = boxes.full();
        if (!BoatTrajectory.pathLoaded(storage, full, position, lift)
                || !BoatTrajectory.pathLoaded(storage, full, lifted, travel)) return false;
        var result = BoatTrajectory.surfaceStepCollisions();
        if (BoatTrajectory.isLiftBlocked(commands, full, position, lift, result)
                || BoatTrajectory.surfaceStepTravelFraction(commands, full, lifted, travel, result) < 1) return false;
        if (settings.npc().collisions()
                && (BoatNpcCollisions.firstHit(commands, boat, full, position, lift) != null
                || BoatNpcCollisions.firstHit(commands, boat, full, lifted, travel) != null)) return false;
        var destination = lifted.add(travel);
        if (BoatHull.supportBelow(commands, destination, full) != hit.support()) return false;
        position.set(destination);
        return true;
    }

    private static void applyIceRebound(Inertia state, BoatHull hull, double nx, double nz,
                                        double contactX, double contactZ, BoatPhysicsSettings.IceTuning tuning) {
        double centerX = hull.x() * hull.cos() + hull.z() * hull.sin();
        double centerZ = hull.z() * hull.cos() - hull.x() * hull.sin();
        double spin = reboundOnIce(state.velocity, nx, nz, contactX - centerX, contactZ - centerZ, tuning);
        state.angularVelocity = Math.clamp(state.angularVelocity + spin, -MAX_ICE_SPIN, MAX_ICE_SPIN);
    }

    static double reboundOnIce(Vector3d velocity, double nx, double nz, double armX, double armZ,
                               BoatPhysicsSettings.IceTuning tuning) {
        double length = Math.hypot(nx, nz);
        if (length < 1e-6) {
            velocity.zero();
            return 0;
        }
        nx /= length;
        nz /= length;
        double normalSpeed = velocity.x * nx + velocity.z * nz;
        if (normalSpeed >= 0) {
            return 0;
        }
        double tangentX = velocity.x - nx * normalSpeed;
        double tangentZ = velocity.z - nz * normalSpeed;
        double closingSpeed = -normalSpeed;
        double rebound = closingSpeed >= BoatImpacts.MIN_CLOSING_SPEED ? closingSpeed * tuning.rebound() / 100.0 : 0;
        velocity.set(tangentX * (1 - ICE_WALL_FRICTION) + nx * rebound, 0,
                tangentZ * (1 - ICE_WALL_FRICTION) + nz * rebound);
        if (closingSpeed < BoatImpacts.MIN_CLOSING_SPEED || tuning.impactSpin() == 0) {
            return 0;
        }
        double tangentSpeed = Math.hypot(tangentX, tangentZ);
        double obliqueness = tangentSpeed / Math.hypot(closingSpeed, tangentSpeed);
        // Base the turn on the incoming impact, independently of the configured rebound.
        double normalImpulse = closingSpeed * ICE_SPIN_IMPULSE_FACTOR;
        double impulseX = nx * normalImpulse - tangentX * ICE_WALL_FRICTION;
        double impulseZ = nz * normalImpulse - tangentZ * ICE_WALL_FRICTION;
        return (armZ * impulseX - armX * impulseZ) * ICE_SPIN_TRANSFER * obliqueness * tuning.impactSpin() / 100.0;
    }

    enum GlideSurface {
        WATER(0.85),
        MUD(WATER.drag),
        SNOW(1.5),
        ICE(0.22),
        LAND(3.0),
        AIR(0.40);

        private final double drag;

        static GlideSurface forContact(boolean onIce, boolean onMud, boolean onSnow, boolean onLand) {
            if (onSnow) return SNOW;
            return onIce ? ICE : onMud ? MUD : onLand ? LAND : WATER;
        }

        GlideSurface(double drag) {
            this.drag = drag;
        }

        private static final double WATER_ACCELERATION = 5.0;

        static void accelerateOnFluid(Vector3d velocity, float yaw, double throttle, double dt, int speedPercent) {
            double factor = speedPercent / 100.0;
            applyThrust(velocity, yaw, throttle, dt, WATER_ACCELERATION * factor, MAX_SPEED * factor);
        }

        void accelerate(Vector3d velocity, float yaw, double throttle, double dt, BoatPhysicsSettings.IceTuning tuning) {
            // Let water resistance slow down any speed already carried across the shore.
            double limit = this == ICE
                    ? MAX_SPEED * tuning.speedPercent() / 100.0
                    : Math.max(MAX_SPEED, velocity.length());
            double acceleration = this == ICE ? tuning.acceleration() : WATER_ACCELERATION;
            applyThrust(velocity, yaw, throttle, dt, acceleration, limit);
        }

        static void accelerateOnLand(Vector3d velocity, float yaw, double throttle, double dt,
                                     int speedPercent) {
            double limit = Math.max(MAX_SPEED * speedPercent / 100.0, velocity.length());
            double acceleration = WATER_ACCELERATION * SPRINT_THRUST_MULTIPLIER * speedPercent / 100.0;
            applyThrust(velocity, yaw, throttle, dt, acceleration, limit);
        }

        static void applyLandSprintDrag(Vector3d velocity, double dt, int speedPercent) {
            double limit = MAX_SPEED * speedPercent / 100.0;
            double speed = velocity.length();
            if (speed > limit) {
                velocity.normalize(Math.max(limit, speed * Math.exp(-LAND.drag * dt)));
            } else {
                velocity.mul(Math.exp(-WATER.drag * dt));
            }
        }

        private static void applyThrust(Vector3d velocity, float yaw, double throttle, double dt,
                                        double acceleration, double limit) {
            double thrust = throttle * acceleration * Math.min(dt, 0.1);
            velocity.add(-Math.sin(yaw) * thrust, 0, -Math.cos(yaw) * thrust);
            if (velocity.lengthSquared() > limit * limit) {
                velocity.normalize(limit);
            }
        }

        void applyDrag(Vector3d velocity, double dt, boolean accelerating, BoatPhysicsSettings.IceTuning tuning) {
            // Ice inertia can be tuned independently of powered speed and acceleration.
            if (this != ICE || !accelerating) {
                // Match water speed while rowing. Snow coasts briefly once thrust stops.
                double resistance = switch (this) {
                    case ICE -> drag * 100.0 / tuning.inertia();
                    case SNOW -> accelerating ? WATER.drag : drag;
                    default -> drag;
                };
                velocity.mul(Math.exp(-resistance * dt));
            }
        }
    }

    private enum BoatControl {
        FORWARD("ImmersiveBoats_BoatForward"),
        REVERSE("ImmersiveBoats_BoatReverse"),
        LEFT("ImmersiveBoats_BoatLeft"),
        RIGHT("ImmersiveBoats_BoatRight"),
        SPRINT("ImmersiveBoats_BoatSprint");

        private final String action;

        BoatControl(String action) {
            this.action = action;
        }
    }

    static boolean stoppedOnLand(Vector3d previous, Vector3d position) {
        return previous.distanceSquared(position) <= 1e-10;
    }

    static boolean hasGroundInput(int staminaPercent, boolean sprint, int throttle, int turn) {
        return (staminaPercent == 0 || sprint) && (throttle != 0 || turn != 0);
    }

    static boolean canStartBankTurn(int turn, boolean pendingRefresh, Vector3d previous, Vector3d position,
                                    BoatWaterSurface.Surface fluid, double bottom) {
        if (turn == 0) return false;
        // The native controller can nudge a stopped boat horizontally during the hull refresh.
        // Keep the strict stop requirement for the first tick, even with forward/reverse held.
        if (!stoppedOnLand(previous, position)) {
            if (!pendingRefresh || previous.y != position.y
                    || previous.distanceSquared(position) > BANK_TURN_CORRECTION * BANK_TURN_CORRECTION) return false;
        }
        return fluid.fluid() == BoatWaterSurface.Fluid.NONE
                || (fluid.fluid().usesWaterHandling() && !fluid.falling()
                    && bottom >= fluid.height() - BoatHull.ICE_CONTACT_TOLERANCE);
    }

    static boolean keepGroundedStart(boolean active, boolean landStart, boolean rowingOnSolid,
                                     boolean afloat, boolean fluidContact) {
        return (active || landStart) && rowingOnSolid && !afloat && fluidContact;
    }

    private static final class ShoreState {
        private boolean shoreMomentum;
        private boolean groundedStart;
        private final Vector3d waterApproach = new Vector3d();
        private double waterApproachTime;
        private SurfaceStep surfaceStep;

        private void rememberApproach(Vector3d velocity) {
            waterApproach.set(velocity);
            waterApproachTime = WATER_APPROACH_TIME;
        }

        private void cancelLandStep() {
            if (surfaceStep != null && surfaceStep.support().isBank()) {
                surfaceStep = null;
            }
        }

        private void reset() {
            shoreMomentum = false;
            groundedStart = false;
            waterApproachTime = 0;
            surfaceStep = null;
        }

        private void copyFrom(ShoreState source) {
            shoreMomentum = source.shoreMomentum;
            groundedStart = source.groundedStart;
            waterApproach.set(source.waterApproach);
            waterApproachTime = source.waterApproachTime;
            surfaceStep = source.surfaceStep;
        }
    }

    public static final class Inertia implements Component<EntityStore> {
        private final Vector3d previous = new Vector3d();
        private double fallStartY = Double.NaN;
        private final Vector3d velocity = new Vector3d();
        private double angularVelocity;
        private double npcImpactCooldown;
        private boolean sprinting;
        private boolean iceMomentum;
        private final ShoreState shore = new ShoreState();
        private BoatAnimations animations = new BoatAnimations();
        private boolean piloted;
        private Ref<EntityStore> serverDriver;
        private Ref<EntityStore> refreshDriver;
        private Ref<EntityStore> inputDriver;
        private final EnumSet<BoatControl> controls = EnumSet.noneOf(BoatControl.class);
        private double splashCooldown;
        private final BoatImpacts impacts = new BoatImpacts();
        // Model bounds can change in place. Keep an independent snapshot per boat,
        // and let cloned components start with their own empty geometry cache.
        private final Box collisionBounds = new Box();
        private BoatCollisionBoxes cachedBoxes;

        BoatCollisionBoxes collisionBoxes(Box bounds, float yaw) {
            if (cachedBoxes == null || cachedBoxes.yaw != yaw
                    || !collisionBounds.min.equals(bounds.min) || !collisionBounds.max.equals(bounds.max)) {
                cachedBoxes = new BoatCollisionBoxes(collisionBounds.assign(bounds), yaw);
            }
            return cachedBoxes;
        }

        @Nullable
        Ref<EntityStore> serverDriver() {
            return serverDriver;
        }

        void stopRowing(Store<EntityStore> store, Ref<EntityStore> boat) {
            animations.clear(store, boat, serverDriver);
        }

        void stopRiderOnRemoval(Store<EntityStore> store) {
            animations.clearRider(store, serverDriver);
        }

        @Nullable
        Ref<EntityStore> refreshDriver() {
            return refreshDriver;
        }

        // Give the tracker one tick to recreate the hull before changing controller.
        boolean readyForPassenger(@Nullable Ref<EntityStore> driver) {
            boolean ready = driver != null && driver.equals(refreshDriver);
            refreshDriver = ready ? null : driver;
            return ready;
        }

        void setServerDriver(@Nullable Ref<EntityStore> rider) {
            serverDriver = rider;
        }

        @Nullable
        SurfaceStep surfaceStep() {
            return shore.surfaceStep;
        }

        void setSurfaceStep(@Nullable SurfaceStep step) {
            shore.surfaceStep = step;
        }

        void cancelStepForReverse() {
            shore.cancelLandStep();
        }

        void trackDriver(@Nullable Ref<EntityStore> driver) {
            if (!Objects.equals(inputDriver, driver)) {
                refreshDriver = null;
                controls.clear();
                shore.reset();
                inputDriver = driver;
            }
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Inertia clone() {
            var copy = new Inertia();
            copy.previous.set(previous);
            copy.fallStartY = fallStartY;
            copy.velocity.set(velocity);
            copy.angularVelocity = angularVelocity;
            copy.npcImpactCooldown = npcImpactCooldown;
            copy.sprinting = sprinting;
            copy.iceMomentum = iceMomentum;
            copy.shore.copyFrom(shore);
            copy.animations = animations.copy();
            copy.piloted = piloted;
            copy.serverDriver = serverDriver;
            copy.inputDriver = inputDriver;
            copy.controls.addAll(controls);
            copy.splashCooldown = splashCooldown;
            copy.impacts.copyHistoryFrom(impacts);
            return copy;
        }
    }
}
