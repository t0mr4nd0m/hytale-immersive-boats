package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountSystems;
import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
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
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.ComponentUpdate;
import com.hypixel.hytale.protocol.ComponentUpdateType;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.MountedUpdate;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.protocol.packets.entities.PlayAnimation;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.modules.collision.BlockCollisionData;
import com.hypixel.hytale.server.core.modules.collision.CollisionConfig;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.collision.TangiableEntitySpatialSystem;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.asset.EntityStatType;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;
import org.joml.Vector3f;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class BoatInertiaSystem extends EntityTickingSystem<EntityStore> {
    private static final double BOAT_TURN_SPEED = 2.2;
    private static final double MAX_SURFACE_STEP = BoatConstants.DRAFT + BoatConstants.SURFACE_PROBE_DEPTH;
    private static final double SURFACE_STEP_TIME = 0.10;
    private static final double WATER_APPROACH_TIME = 0.15;
    private static final double WATER_HANDOFF_TIME = 0.25;
    private static final double STOP_SPEED = 0.12;
    private static final double MAX_SPEED = 12.0;
    private static final double LAND_MAX_SPEED = 0.65;
    private static final double SHORE_COAST_SPEED = 1.5;
    private static final float LAND_STAMINA_PER_SECOND = 1.0f;
    private static final float LAND_STAMINA_REGEN_DELAY = -0.5f;
    private static final double MAX_SAMPLE_DISTANCE = 1.5;
    private static final double CONTACT_STEP = 0.10;
    private static final double CONTACT_MARGIN = 0.22;
    private static final double MIN_CLOSING_SPEED = 0.25;
    private static final double IMPACT_TRANSFER = 0.55;
    private static final double BOAT_IMPACT_TRANSFER = 0.80;
    private static final double IMPACT_SPLASH_INTERVAL = 0.10;
    private static final double ICE_WALL_FRICTION = 0.10;
    private static final double ICE_SPIN_IMPULSE_FACTOR = 1.55;
    private static final double ICE_SPIN_TRANSFER = 0.22;
    private static final double ICE_SPIN_DRAG = 2.8;
    private static final double MAX_ICE_SPIN = 3.0;
    private static final double SPRINT_THRUST_MULTIPLIER = 1.5;
    private static final double MIN_NPC_IMPACT_SPEED = 3.0;
    private static final double NPC_IMPACT_INTERVAL = 0.4;

    private final ComponentType<EntityStore, Inertia> inertia;
    private final ComponentType<EntityStore, BoatKnockdownSystem.Pending> pendingKnockdown;
    private final BoatPhysicsSettings physics;
    private final BoatWakeSystem wake;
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
                updateBoatAnimation(commands, boat, state, null);
                updateRiderAnimation(commands, state, null, null);
                if (state.serverDriver == null) {
                    commands.removeComponent(boat, inertia);
                } else {
                    queueControllerChange(commands, state, state.serverDriver, boat, false);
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
        boolean piloted = isDriverMount(driverMount, boat);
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
        boolean npcCollisions = settings.npc().collisions();
        state.trackDriver(piloted ? driver : null);
        if (!iceEnabled && state.surfaceStep != null && state.surfaceStep.support() == BoatHull.Support.ICE) {
            state.surfaceStep = null;
        }
        float yaw = transform.getRotation().yaw();
        boolean sameServerDriver = hasServerControl(state.serverDriver, driver, boat, driverMount);
        boolean nativeDriver = piloted && driverMount.getMovementControllerType() == MovementControllerType.Boat;
        int throttle = (state.controls.contains(BoatControl.FORWARD) ? 1 : 0)
                - (state.controls.contains(BoatControl.REVERSE) ? 1 : 0);
        if (throttle < 0 && state.surfaceStep != null && state.surfaceStep.support() == BoatHull.Support.SOLID) {
            state.surfaceStep = null;
        }
        var movement = chunk.getComponent(index, MovementStatesComponent.getComponentType());
        var riderMovement = piloted ? commands.getComponent(driver, MovementStatesComponent.getComponentType()) : null;
        state.sprinting = piloted && (throttle > 0 && state.controls.contains(BoatControl.SPRINT)
                || nativeDriver && (isSprinting(movement) || isSprinting(riderMovement)));
        boolean nativeNpcHit = false;
        state.waterApproachTime = Math.max(0, state.waterApproachTime - dt);
        if (nativeDriver) {
            if (state.piloted && canSampleVelocity(state.previous, position)) {
                sampleVelocity(state.previous, position, dt, state.velocity);
                var travel = position.sub(state.previous, new Vector3d());
                var npcHit = firstBlockingNpc(commands, boat, state,
                        SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw), state.previous, travel, 1);
                if (npcHit != null) {
                    position.set(state.previous).fma(npcHit.safeFraction(), travel);
                    state.velocity.zero();
                    state.waterApproachTime = 0;
                    nativeNpcHit = true;
                }
            } else {
                state.velocity.zero();
                state.waterApproachTime = 0;
            }
        }
        var vanillaVelocity = chunk.getComponent(index, Velocity.getComponentType());
        double verticalTravel = position.y - state.previous.y;
        if (npcCollisions && (!piloted || sameServerDriver) && verticalTravel != 0
                && canSampleVelocity(state.previous, position)) {
            var start = new Vector3d(position.x, state.previous.y, position.z);
            var travel = new Vector3d(0, verticalTravel, 0);
            var npcHit = BoatNpcCollisions.firstHit(commands, boat,
                    SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw), start, travel);
            if (npcHit != null) {
                position.y = start.y + verticalTravel * npcHit.safeFraction();
                if (vanillaVelocity != null) {
                    vanillaVelocity.setY(0);
                }
            }
        }
        var hull = BoatHull.forBoat(bounds, yaw);
        var chunks = store.getExternalData().getWorld().getChunkStore();
        double centerX = hull.worldX(position, hull.x(), hull.z());
        double centerZ = hull.worldZ(position, hull.x(), hull.z());
        double hullBottom = position.y + hull.bottom();
        double waterSurface = BoatWaterSurface.find(chunks, centerX, hullBottom, centerZ, sameServerDriver);
        boolean afloat = !Double.isNaN(waterSurface)
                && (!sameServerDriver || hullBottom - waterSurface <= BoatConstants.SURFACE_PROBE_DEPTH);
        boolean atIceHeight = (piloted || state.boatAnimation != null || state.serverDriver != null)
                && hullBottom >= waterSurface - BoatHull.ICE_CONTACT_TOLERANCE;
        var support = (piloted && (throttle < 0 || state.shoreMomentum))
                || (!afloat && (piloted || iceEnabled)) || (iceEnabled && atIceHeight)
                ? BoatHull.supportBelow(commands, position, bounds, yaw) : BoatHull.Support.NONE;
        if (iceEnabled && support == BoatHull.Support.ICE) {
            afloat = false;
        }
        var handoffSupport = sameServerDriver && afloat && support == BoatHull.Support.NONE
                ? BoatHull.supportBelow(commands, position, bounds, yaw) : support;
        boolean clearOfShore = isClearOfShore(afloat, handoffSupport);
        int turn = (state.controls.contains(BoatControl.LEFT) ? 1 : 0)
                - (state.controls.contains(BoatControl.RIGHT) ? 1 : 0);
        // The native water controller can report a shortened or zero step when it hits the bank.
        var entryVelocity = !piloted ? state.velocity
                : surfaceEntryVelocity(state.velocity, state.waterApproach, state.waterApproachTime, yaw, throttle);
        if (state.surfaceStep == null && piloted && (afloat || state.waterApproachTime > 0) && !nativeNpcHit) {
            state.surfaceStep = planSurfaceStep(commands, position, bounds, yaw, entryVelocity, throttle, iceEnabled);
        }
        boolean steppingAshore = state.surfaceStep != null;
        // The native water controller moves the hull directly and leaves server Velocity at zero.
        boolean unsupported = false;
        boolean trackFall = settings.fall().enabled() && riders != null && !steppingAshore
                && position.y <= state.previous.y;
        if (trackFall && (position.y < state.previous.y || !Double.isNaN(state.fallStartY))) {
            double buoyantSurface = sameServerDriver ? waterSurface
                    : BoatWaterSurface.find(chunks, centerX, hullBottom, centerZ, true);
            if (Double.isNaN(buoyantSurface) || hullBottom - buoyantSurface > BoatConstants.SURFACE_PROBE_DEPTH) {
                var fallSupport = (iceEnabled || piloted) && !afloat ? support
                        : BoatHull.supportBelow(commands, position, bounds, yaw);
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
        if (sameServerDriver && !onIce && !state.shoreMomentum && support != BoatHull.Support.NONE
                && vanillaVelocity != null && vanillaVelocity.getY() < 0) {
            // The probe can see a block just before IdlePhysics actually lands on it.
            support = BoatHull.Support.NONE;
        }
        // Reverse out of the shallows even when the center probe still reports open water.
        boolean reversingOffShore = piloted && !dismountDriver && !nativeNpcHit && throttle < 0
                && support == BoatHull.Support.SOLID && hull.touchesWater(chunks, position, false);
        boolean onLand = (!afloat || reversingOffShore || state.shoreMomentum)
                && !onIce && support != BoatHull.Support.NONE;
        boolean hasDriveInput = throttle != 0 || turn != 0;
        boolean steppingOntoLand = steppingAshore && state.surfaceStep.support() == BoatHull.Support.SOLID;
        if (!piloted || dismountDriver || nativeNpcHit || throttle < 0 || (!onLand && !steppingOntoLand)) {
            state.shoreMomentum = false;
        } else if (!state.shoreMomentum && (steppingOntoLand || (support == BoatHull.Support.SOLID
                && state.waterApproachTime > 0))) {
            state.velocity.set(shoreCoastVelocity(entryVelocity));
            state.shoreMomentum = state.velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED;
            state.waterApproachTime = 0;
        }
        boolean coastingOnLand = onLand && state.shoreMomentum;
        if (onLand) {
            state.sprinting = false;
        }
        state.iceMomentum = iceEnabled && !afloat
                && (onIce || state.iceMomentum && support == BoatHull.Support.NONE);
        state.waterHandoffTime = advanceWaterHandoff(state.waterHandoffTime, dt,
                sameServerDriver && clearOfShore && !steppingAshore, hasDriveInput, state.velocity);
        boolean waterCoasting = afloat && sameServerDriver && state.waterHandoffTime < WATER_HANDOFF_TIME;
        boolean wantsServerControl = piloted && !dismountDriver && (nativeNpcHit || waterCoasting || reversingOffShore
                || steppingAshore || keepsServerControl(sameServerDriver, afloat, support));
        // A queued mount change is only visible after the command buffer drains.
        boolean serverDriven = sameServerDriver && wantsServerControl;
        boolean landDriveBlocked = onLand && !coastingOnLand && !reversingOffShore
                && !(serverDriven && support == BoatHull.Support.SOLID && settings.canDriveOnLand()
                && !nativeNpcHit && state.controls.contains(BoatControl.SPRINT) && hasDriveInput
                && spendLandStamina(commands, driver, dt, settings.land().staminaPercent()));
        if (serverDriven && landDriveBlocked) {
            state.velocity.zero();
        } else if (wantsServerControl && !sameServerDriver && !state.shoreMomentum) {
            state.velocity.set(entryVelocity);
        }
        if (piloted && afloat && !onLand && !steppingAshore && !nativeNpcHit
                && entryVelocity == state.velocity && state.velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED) {
            state.waterApproach.set(state.velocity);
            state.waterApproachTime = WATER_APPROACH_TIME;
        }
        if (state.serverDriver != null && !(dismountDriver && driver.equals(state.serverDriver)) && !serverDriven) {
            queueControllerChange(commands, state, state.serverDriver, boat, false);
        }
        if (wantsServerControl && nativeDriver) {
            queueControllerChange(commands, state, driver, boat, true);
        }
        // Wait for the new controller before replacing the native animation.
        String riderAnimation = null;
        if (dismountDriver) {
            updateBoatAnimation(commands, boat, state, null);
        } else if (!wantsServerControl || serverDriven) {
            boolean grounded = !afloat && support != BoatHull.Support.NONE;
            boolean animate = serverDriven || (iceEnabled && grounded
                    && (piloted || state.boatAnimation != null || state.serverDriver != null));
            String animation = rowingAnimation(throttle, turn, state.sprinting);
            if (waterCoasting && clearOfShore && "Idle".equals(animation)) {
                animation = "FloatIdle";
            }
            updateBoatAnimation(commands, boat, state, animate ? animation : null);
            if (serverDriven) {
                riderAnimation = riderRowingAnimation(animation);
            }
        }
        updateRiderAnimation(commands, state, riderAnimation == null ? null : driver, riderAnimation);
        if (!onIce || settings.ice().impactSpin() == 0 || !canSampleVelocity(state.previous, position)) {
            state.angularVelocity = 0;
        }
        if ((!piloted || serverDriven) && !landDriveBlocked && !steppingAshore && (onIce || onLand || waterCoasting)) {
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
            if (nextYaw != yaw && canTurn(commands, position, bounds, nextYaw)) {
                yaw = nextYaw;
                hull = BoatHull.forBoat(bounds, yaw);
                transform.getRotation().setYaw(yaw);
                var head = chunk.getComponent(index, HeadRotation.getComponentType());
                if (head != null) {
                    head.setRotation(transform.getRotation());
                }
            }
        }
        if (piloted) {
            if (serverDriven && !nativeNpcHit && steppingAshore) {
                state.surfaceStep = advanceSurfaceStep(commands, boat, state, position, bounds, yaw, dt);
            } else if (serverDriven && !landDriveBlocked && !nativeNpcHit && (onIce || onLand || waterCoasting)) {
                boolean accelerating = throttle != 0 && !coastingOnLand;
                var surface = onIce ? GlideSurface.ICE : onLand ? GlideSurface.LAND : GlideSurface.WATER;
                if (onLand && !coastingOnLand) {
                    var landTuning = reversingOffShore ? BoatPhysicsSettings.LandTuning.DEFAULT : settings.land();
                    GlideSurface.accelerateOnLand(state.velocity, yaw, throttle, dt, landTuning);
                } else if (accelerating) {
                    double thrust = state.sprinting ? throttle * SPRINT_THRUST_MULTIPLIER : throttle;
                    surface.accelerate(state.velocity, yaw, thrust, dt, settings.ice());
                }
                drift(commands, boat, state, position, bounds, yaw, dt, surface, accelerating, settings.ice());
                if (coastingOnLand && state.velocity.lengthSquared() < STOP_SPEED * STOP_SPEED) {
                    state.shoreMomentum = false;
                }
            } else if (!nativeNpcHit && serverDriven && support == BoatHull.Support.NONE) {
                // IdlePhysics has already applied gravity. Carry the horizontal momentum over the edge.
                drift(commands, boat, state, position, bounds, yaw, dt, GlideSurface.AIR, false, settings.ice());
            } else if (!serverDriven && sameServerDriver) {
                sampleVelocity(state.previous, position, dt, state.velocity);
            }
            if (serverDriven) {
                var riderTransform = commands.getComponent(driver, TransformComponent.getComponentType());
                if (riderTransform != null) {
                    // The client uses the mount's seat for rendering. Track the rider at the mount on the server.
                    riderTransform.getPosition().set(position);
                }
            }
            state.neighbors.clear();
        } else {
            if (position.distanceSquared(state.previous) > MAX_SAMPLE_DISTANCE * MAX_SAMPLE_DISTANCE) {
                state.velocity.zero();
                state.neighbors.clear();
            }
            if (afloat || onIce) {
                if (riders == null || riders.getPassengers().stream().noneMatch(Ref::isValid)) {
                    var impulse = receiveImpact(commands, boat, state, hull, position, dt, npcCollisions);
                    if (afloat && impulse.lengthSquared() > 0 && state.splashCooldown == 0) {
                        wake.emitImpact(chunks, commands, hull, position, impulse);
                        state.splashCooldown = IMPACT_SPLASH_INTERVAL;
                    }
                } else {
                    state.neighbors.clear();
                }
                drift(commands, boat, state, position, bounds, yaw, dt,
                        onIce ? GlideSurface.ICE : GlideSurface.WATER, false, settings.ice());
            } else if (state.iceMomentum) {
                state.neighbors.clear();
                drift(commands, boat, state, position, bounds, yaw, dt, GlideSurface.AIR, false, settings.ice());
            } else {
                state.velocity.zero();
                state.neighbors.clear();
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

    private static boolean spendLandStamina(CommandBuffer<EntityStore> commands, Ref<EntityStore> driver, float dt,
                                            int staminaPercent) {
        var stats = commands.getComponent(driver, EntityStatMap.getComponentType());
        int staminaIndex = DefaultEntityStatTypes.getStamina();
        var stamina = stats == null ? null : stats.get(staminaIndex);
        if (stamina == null || dt <= 0) {
            return false;
        }
        var regenDelay = stats.get(EntityStatType.getAssetMap().getIndex("StaminaRegenDelay"));
        if (regenDelay != null) {
            stats.minStatValue(regenDelay.getIndex(), LAND_STAMINA_REGEN_DELAY);
        }
        float current = stamina.get();
        if (current <= 0) {
            return false;
        }
        float cost = LAND_STAMINA_PER_SECOND * (staminaPercent / 100.0f) * dt;
        stats.setStatValue(staminaIndex, Math.max(0, current - cost));
        return stamina.get() < current;
    }

    private static boolean isSprinting(MovementStatesComponent movement) {
        return movement != null && movement.getMovementStates().sprinting;
    }

    private BoatNpcCollisions.Hit firstBlockingNpc(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                                   Inertia state, Box[] boxes, Vector3d position, Vector3d travel,
                                                   double availableFraction) {
        var tuning = physics.state().npc();
        if (!tuning.collisions()) {
            return null;
        }
        var hit = BoatNpcCollisions.firstHit(commands, boat, boxes, position, travel,
                npc -> wasLaunchedBy(commands, boat, npc));
        if (hit == null || hit.fraction() >= availableFraction) {
            return null;
        }
        if (!tuning.damageEnabled() || !canDamageNpc(state.sprinting, state.npcImpactCooldown, state.velocity)) {
            return hit;
        }
        state.npcImpactCooldown = NPC_IMPACT_INTERVAL;
        if (!BoatNpcCollisions.strike(commands, boat, state.inputDriver, hit, state.velocity,
                pendingKnockdown, tuning.damage())) {
            return hit;
        }
        // The launch component may not be visible until the command buffer drains.
        var launched = hit.npc();
        var next = BoatNpcCollisions.firstHit(commands, boat, boxes, position, travel,
                npc -> npc.equals(launched) || wasLaunchedBy(commands, boat, npc));
        return next != null && next.fraction() < availableFraction ? next : null;
    }

    private boolean wasLaunchedBy(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Ref<EntityStore> npc) {
        var knockdown = commands.getComponent(npc, pendingKnockdown);
        return knockdown != null && knockdown.launchedBy(boat);
    }

    static boolean canDamageNpc(boolean sprinting, double cooldown, Vector3d velocity) {
        double horizontalSpeedSquared = velocity.x * velocity.x + velocity.z * velocity.z;
        return sprinting && cooldown == 0 && horizontalSpeedSquared >= MIN_NPC_IMPACT_SPEED * MIN_NPC_IMPACT_SPEED;
    }

    static boolean keepsServerControl(boolean alreadyServerDriven, boolean afloat, BoatHull.Support support) {
        // A probe can see a dry block at the lip of a drop. Only hand control back in water.
        return !afloat && (alreadyServerDriven || support != BoatHull.Support.NONE);
    }

    static boolean isClearOfShore(boolean afloat, BoatHull.Support support) {
        // A center sample can see water while the edge of the hull is still on the shore.
        return afloat && support != BoatHull.Support.SOLID;
    }

    static Vector3d shoreCoastVelocity(Vector3d approach) {
        var coast = new Vector3d(approach.x, 0, approach.z);
        if (coast.lengthSquared() > SHORE_COAST_SPEED * SHORE_COAST_SPEED) {
            coast.normalize(SHORE_COAST_SPEED);
        }
        return coast;
    }

    static double advanceWaterHandoff(double elapsed, double dt, boolean afloat,
                                      boolean hasDriveInput, Vector3d velocity) {
        // A brief water sample at the shoreline must not switch the mount controller.
        if (!afloat || hasDriveInput || velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED) {
            return 0;
        }
        return Math.min(WATER_HANDOFF_TIME, elapsed + dt);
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

    private static void clearRowing(MovementStatesComponent movement) {
        if (movement != null) {
            var resting = new MovementStates();
            resting.idle = true;
            resting.horizontalIdle = true;
            resting.onGround = true;
            movement.setMovementStates(resting);
        }
    }

    static String rowingAnimation(int throttle, int turn, boolean sprinting) {
        String direction = throttle > 0 ? (sprinting ? "RowForwardFast" : "RowForward")
                : throttle < 0 ? "RowBackward" : "Row";
        if (turn < 0) {
            return direction + "TurnRight";
        }
        if (turn > 0) {
            return direction + "TurnLeft";
        }
        return throttle == 0 ? "Idle" : direction;
    }

    static String riderRowingAnimation(String boatAnimation) {
        return switch (boatAnimation) {
            case "Idle" -> "RowIdleGround";
            case "FloatIdle" -> "RowIdle";
            default -> boatAnimation;
        };
    }

    private static void updateRiderAnimation(CommandBuffer<EntityStore> commands, Inertia state,
                                             Ref<EntityStore> rider, String animation) {
        if (Objects.equals(state.serverDriver, rider) && Objects.equals(state.riderAnimation, animation)) {
            return;
        }
        if (state.riderAnimation != null && !Objects.equals(state.serverDriver, rider)) {
            sendRiderAnimation(commands, state.serverDriver, null);
        }
        if (rider != null) {
            sendRiderAnimation(commands, rider, animation);
        }
        state.riderAnimation = animation;
    }

    private static void sendRiderAnimation(CommandBuffer<EntityStore> commands, Ref<EntityStore> rider,
                                           String animation) {
        if (rider == null || !rider.isValid()) {
            return;
        }
        var player = commands.getComponent(rider, PlayerRef.getComponentType());
        var networkId = commands.getComponent(rider, NetworkId.getComponentType());
        if (player == null || networkId == null) {
            return;
        }
        // The passenger controller owns the rider's Movement slot.
        var slot = AnimationSlot.ServerAction;
        if (animation == null) {
            AnimationUtils.stopAnimation(rider, slot, commands);
        } else {
            AnimationUtils.playAnimation(rider, slot, animation, commands);
        }
        // The rider's own client need not track its player as a visible entity.
        player.getPacketHandler().writeNoCache(new PlayAnimation(networkId.getId(), null, animation, slot));
    }

    private static void updateBoatAnimation(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                            Inertia state, String animation) {
        if (Objects.equals(state.boatAnimation, animation)) {
            return;
        }
        if (animation == null) {
            AnimationUtils.stopAnimation(boat, AnimationSlot.Movement, commands);
        } else {
            if ("Idle".equals(animation)) {
                clearRowing(commands.getComponent(boat, MovementStatesComponent.getComponentType()));
            }
            AnimationUtils.playAnimation(boat, AnimationSlot.Movement, animation, commands);
        }
        state.boatAnimation = animation;
    }

    private static SurfaceStep planSurfaceStep(CommandBuffer<EntityStore> commands, Vector3d position, Box bounds, float yaw,
                                               Vector3d velocity, int throttle, boolean iceEnabled) {
        var travel = velocity.mul(SURFACE_STEP_TIME, new Vector3d());
        boolean hasMomentum = velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED;
        if (iceEnabled && throttle != 0 && !hasMomentum) {
            travel.set(-Math.sin(yaw) * throttle * 0.1, 0, -Math.cos(yaw) * throttle * 0.1);
        }
        if (travel.lengthSquared() < 1e-6) {
            return null;
        }
        var boxes = SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw);
        var result = surfaceStepCollisions();
        BoatHull.Support targetSupport = BoatHull.Support.NONE;
        double contact = Double.POSITIVE_INFINITY;
        double blockTop = Double.NEGATIVE_INFINITY;
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var hit = result.getFirstBlockCollision();
            if (hit != null && hit.blockType != null && hit.collisionStart < contact) {
                targetSupport = "Ice".equals(hit.blockType.getGroup()) ? BoatHull.Support.ICE : BoatHull.Support.SOLID;
                contact = hit.collisionStart;
                blockTop = hit.y + 1.0;
            }
        }
        if (targetSupport == BoatHull.Support.NONE) {
            return null;
        }
        if (targetSupport == BoatHull.Support.ICE ? !iceEnabled : !hasMomentum || throttle < 0) {
            return null;
        }
        double rise = blockTop - (position.y + bounds.min.y);
        if (rise <= 0 || rise > MAX_SURFACE_STEP) {
            return null;
        }
        double distance = travel.length();
        double lipFraction = Math.min(1, Math.max(0, contact) + BoatHull.ICE_CONTACT_TOLERANCE / distance);
        double distanceLimit = targetSupport == BoatHull.Support.SOLID ? SHORE_COAST_SPEED * SURFACE_STEP_TIME : distance;
        if (lipFraction * distance > distanceLimit) {
            return null;
        }
        var lift = new Vector3d(0, rise + BoatHull.ICE_CONTACT_TOLERANCE, 0);
        var lifted = position.add(lift, new Vector3d());
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, lift, true, result, commands);
            if (result.getFirstBlockCollision() != null) {
                return null;
            }
        }
        double forwardFraction = surfaceStepTravelFraction(commands, boxes, lifted, travel, result);
        var lip = lifted.fma(lipFraction, travel, new Vector3d());
        if (forwardFraction < lipFraction || BoatHull.supportBelow(commands, lip, bounds, yaw) != targetSupport) {
            return null;
        }
        var destination = lifted.fma(Math.min(forwardFraction, distanceLimit / distance), travel, new Vector3d());
        return new SurfaceStep(BoatHull.supportBelow(commands, destination, bounds, yaw) == targetSupport ? destination : lip,
                SURFACE_STEP_TIME, targetSupport);
    }

    private SurfaceStep advanceSurfaceStep(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state,
                                         Vector3d position, Box bounds, float yaw, double dt) {
        var step = state.surfaceStep;
        var boxes = SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw);
        var result = surfaceStepCollisions();
        double fraction = surfaceStepFraction(dt, step.remaining());
        var lift = new Vector3d(0, Math.max(0, step.destination().y - position.y) * fraction, 0);
        if (lift.y > 0) {
            if (physics.state().npc().collisions()
                    && BoatNpcCollisions.firstHit(commands, boat, boxes, position, lift) != null) {
                return null;
            }
            for (var box : boxes) {
                CollisionModule.findCollisions(box, position, lift, true, result, commands);
                if (result.getFirstBlockCollision() != null) {
                    return null;
                }
            }
            position.add(lift);
        }
        var travel = new Vector3d(step.destination().x - position.x, 0, step.destination().z - position.z)
                .mul(fraction);
        double allowed = surfaceStepTravelFraction(commands, boxes, position, travel, result);
        var npcHit = firstBlockingNpc(commands, boat, state, boxes, position, travel, allowed);
        if (npcHit != null) {
            state.velocity.zero();
            position.fma(npcHit.safeFraction(), travel);
            return null;
        }
        position.fma(allowed, travel);
        return fraction == 1 ? null : new SurfaceStep(step.destination(), step.remaining() - dt, step.support());
    }

    private static double surfaceStepTravelFraction(CommandBuffer<EntityStore> commands, Box[] boxes, Vector3d position,
                                                Vector3d travel, CollisionResult result) {
        double allowed = 1;
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var hit = result.getFirstBlockCollision();
            if (hit != null) {
                allowed = Math.clamp(hit.collisionStart - 0.001, 0, allowed);
            }
        }
        return allowed;
    }

    static double surfaceStepFraction(double dt, double remaining) {
        return Math.min(1, dt / remaining);
    }

    private static CollisionResult surfaceStepCollisions() {
        var result = new CollisionResult();
        result.getConfig().setCollideWithDamageBlocks(false);
        result.getConfig().extraBlockCollisionFilter = config -> SpawnBoatInteraction.isHardBlock(config.blockType);
        return result;
    }

    private record SurfaceStep(Vector3d destination, double remaining, BoatHull.Support support) {}

    static boolean isDriverMount(MountedComponent mount, Ref<EntityStore> boat) {
        return mount != null && boat.equals(mount.getMountedToEntity())
                && mount.getSeatIndex() == MountedComponent.DRIVER_SEAT_INDEX;
    }

    static boolean hasServerControl(Ref<EntityStore> serverDriver, Ref<EntityStore> driver,
                                    Ref<EntityStore> boat, MountedComponent mount) {
        return serverDriver != null && serverDriver.equals(driver) && isDriverMount(mount, boat)
                && mount.getMovementControllerType() == MovementControllerType.Passenger;
    }

    private void queueControllerChange(CommandBuffer<EntityStore> commands, Inertia state, Ref<EntityStore> rider,
                                       Ref<EntityStore> boat, boolean enabled) {
        commands.run(store -> {
            if (!boat.isValid() || store.getComponent(boat, inertia) != state) {
                return;
            }
            var mounted = rider.isValid() && rider.getStore() == store
                    ? store.getComponent(rider, MountedComponent.getComponentType()) : null;
            if (enabled) {
                if (state.serverDriver == null && isDriverMount(mounted, boat)
                        && mounted.getMovementControllerType() == MovementControllerType.Boat
                        && setServerController(store, rider, boat, true)) {
                    state.serverDriver = rider;
                    clearRowing(store.getComponent(boat, MovementStatesComponent.getComponentType()));
                    clearRowing(store.getComponent(rider, MovementStatesComponent.getComponentType()));
                }
            } else if (rider.equals(state.serverDriver)
                    && (!hasServerControl(state.serverDriver, rider, boat, mounted)
                    || setServerController(store, rider, boat, false))) {
                state.serverDriver = null;
            }
        });
    }

    private static boolean setServerController(Store<EntityStore> store, Ref<EntityStore> rider,
                                               Ref<EntityStore> boat, boolean enabled) {
        var player = store.getComponent(rider, PlayerRef.getComponentType());
        var riderId = store.getComponent(rider, NetworkId.getComponentType());
        var boatId = store.getComponent(boat, NetworkId.getComponentType());
        if (player != null && (riderId == null || boatId == null)) {
            return false;
        }
        var controller = enabled ? MovementControllerType.Passenger : MovementControllerType.Boat;
        var mounted = replaceDriverController(store, MountedComponent.getComponentType(), rider, boat, controller);
        if (mounted == null) {
            return false;
        }
        if (player == null) {
            return true;
        }
        var visible = store.getComponent(rider, EntityTrackerSystems.Visible.getComponentType());
        var localViewer = visible == null ? null : visible.visibleTo.get(rider);
        if (localViewer != null) {
            if (!enabled) {
                // Reinitialize the local rowing controller without unseating the rider on the server.
                localViewer.queueRemove(rider, ComponentUpdateType.Mounted);
            }
        } else {
            var update = new MountedUpdate(boatId.getId(), mounted.getAttachmentOffset(),
                    mounted.getAnchorNodeName(), controller, null);
            var removed = enabled ? null : new ComponentUpdateType[]{ComponentUpdateType.Mounted};
            player.getPacketHandler().writeNoCache(new EntityUpdates(null,
                    new EntityUpdate[]{new EntityUpdate(riderId.getId(), removed, new ComponentUpdate[]{update})}));
        }
        return true;
    }

    @Nullable
    static MountedComponent replaceDriverController(Store<EntityStore> store,
                                                    ComponentType<EntityStore, MountedComponent> mountType,
                                                    Ref<EntityStore> rider, Ref<EntityStore> boat,
                                                    MovementControllerType controller) {
        if (!rider.isValid() || rider.getStore() != store || !boat.isValid() || boat.getStore() != store) {
            return null;
        }
        var mounted = store.getComponent(rider, mountType);
        var expected = controller == MovementControllerType.Passenger
                ? MovementControllerType.Boat : MovementControllerType.Passenger;
        if (!isDriverMount(mounted, boat) || mounted.getMovementControllerType() != expected) {
            return null;
        }
        store.replaceComponent(rider, mountType, MountedComponent.forEntity(boat, mounted.getSeatIndex(),
                mounted.getAnchorNodeName(), new Vector3f(mounted.getAttachmentOffset()), controller));
        var updated = rider.isValid() ? store.getComponent(rider, mountType) : null;
        return isDriverMount(updated, boat) && updated.getMovementControllerType() == controller ? updated : null;
    }

    static float steerBoat(float yaw, int turn, double dt) {
        return turn == 0 ? yaw : (float) Math.IEEEremainder(
                yaw + turn * BOAT_TURN_SPEED * Math.min(dt, 0.1), Math.TAU);
    }

    private static boolean canTurn(CommandBuffer<EntityStore> commands, Vector3d position, Box bounds, float yaw) {
        var world = commands.getExternalData().getWorld();
        var result = new CollisionResult();
        for (var box : SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw)) {
            box.min.y += BoatHull.ICE_CONTACT_TOLERANCE;
            if (CollisionModule.get().validatePosition(world, box, position, CollisionConfig.MATERIAL_SOLID, null,
                    (_, _, _, config) -> SpawnBoatInteraction.isHardBlock(config.blockType), result)
                    == CollisionModule.VALIDATE_INVALID) {
                return false;
            }
        }
        return true;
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

    private static Vector3d receiveImpact(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state,
                                          BoatHull hull, Vector3d position, double dt, boolean npcCollisions) {
        var refs = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        commands.getResource(CollisionModule.get().getTangibleEntitySpatialResourceType())
                .getSpatialStructure().collect(position, 6, refs);
        var previous = state.neighbors;
        var current = state.nextNeighbors;
        current.clear();
        var strongest = new Vector3d();
        var impulse = new Vector3d();
        var npcType = npcCollisions ? null : NPCComponent.getComponentType();
        for (var other : refs) {
            if (!other.isValid() || other.equals(boat)
                    || (npcType != null && commands.getComponent(other, npcType) != null)) {
                continue;
            }
            var mounted = commands.getComponent(other, MountedComponent.getComponentType());
            var transform = commands.getComponent(other, TransformComponent.getComponentType());
            var bounds = commands.getComponent(other, BoundingBox.getComponentType());
            if ((mounted != null && !mounted.isBlockMount()) || transform == null || bounds == null) {
                continue;
            }
            var point = new Vector3d(transform.getPosition());
            current.put(other, point);
            var before = previous.get(other);
            if (before == null) {
                continue;
            }
            boolean otherBoat = commands.getComponent(other, BoatComponent.getComponentType()) != null;
            var source = otherBoat
                    ? BoatHull.forBoat(BoatHull.bounds(commands.getComponent(other, ModelComponent.getComponentType()),
                            bounds), transform.getRotation().yaw())
                    : BoatHull.of(bounds.getBoundingBox(), 0);
            // Riders stepping off or walking on the deck should not push the boat.
            if (!otherBoat && (hull.isOnBoard(position, point, source.bottom())
                    || hull.isOnBoard(state.previous, before, source.bottom()))) {
                continue;
            }
            impact(source, before, point, hull, position, state.velocity, dt, otherBoat, impulse);
            if (impulse.lengthSquared() > strongest.lengthSquared()) {
                strongest.set(impulse);
            }
        }
        state.neighbors = current;
        state.nextNeighbors = previous;
        double limit = Math.max(MAX_SPEED, state.velocity.length());
        state.velocity.add(strongest);
        if (state.velocity.lengthSquared() > limit * limit) {
            state.velocity.normalize(limit);
        }
        return strongest;
    }

    static void impact(BoatHull source, Vector3d before, Vector3d after, BoatHull target, Vector3d targetPosition,
                       Vector3d targetVelocity, double dt, boolean boat, Vector3d out) {
        out.zero();
        var velocity = new Vector3d();
        sampleVelocity(before, after, dt, velocity);
        if (velocity.lengthSquared() < MIN_CLOSING_SPEED * MIN_CLOSING_SPEED) {
            return;
        }
        var travel = after.sub(before, new Vector3d());
        int steps = (int) Math.ceil(Math.hypot(travel.x, travel.z) / CONTACT_STEP);
        var sample = new Vector3d();
        var normal = new Vector3d();
        var delta = new Vector3d();
        double targetX = target.worldX(targetPosition, target.x(), target.z());
        double targetZ = target.worldZ(targetPosition, target.x(), target.z());
        for (int step = 1; step <= steps; step++) {
            before.fma((double) step / steps, travel, sample);
            delta.set(targetX - source.worldX(sample, source.x(), source.z()), 0,
                    targetZ - source.worldZ(sample, source.x(), source.z()));
            if (source.contactDepth(sample, target, targetPosition, delta, velocity, normal) < -CONTACT_MARGIN) {
                continue;
            }
            double closingSpeed = velocity.dot(normal) - targetVelocity.dot(normal);
            if (closingSpeed > MIN_CLOSING_SPEED) {
                out.set(normal).mul(closingSpeed * (boat ? BOAT_IMPACT_TRANSFER : IMPACT_TRANSFER));
                return;
            }
        }
    }

    private void drift(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state, Vector3d position,
                              Box bounds, float yaw, double dt, GlideSurface surface, boolean accelerating,
                              BoatPhysicsSettings.IceTuning tuning) {
        var velocity = state.velocity;
        if (!accelerating && velocity.lengthSquared() < STOP_SPEED * STOP_SPEED) {
            velocity.zero();
            return;
        }
        // IdlePhysics owns vertical motion and clears the vanilla horizontal velocity each tick.
        var travel = velocity.mul(Math.min(dt, 0.25), new Vector3d());
        double fraction = 1;
        BlockCollisionData firstHit = null;
        Box contactBox = null;
        var boxes = SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw);
        for (var box : boxes) {
            if (surface != GlideSurface.WATER) {
                // A tiny overlap with the supporting block must not obstruct horizontal travel.
                box.min.y += BoatHull.ICE_CONTACT_TOLERANCE;
            }
            var result = new CollisionResult();
            result.getConfig().setCollideWithDamageBlocks(false);
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var collision = result.getFirstBlockCollision();
            if (collision != null && (firstHit == null || collision.collisionStart < firstHit.collisionStart)) {
                firstHit = collision;
                contactBox = box;
            }
        }
        if (firstHit != null) {
            fraction = Math.clamp(firstHit.collisionStart - 0.001, 0, 1);
        }
        double npcTravelLimit = firstHit == null ? 1 : firstHit.collisionStart;
        var npcHit = firstBlockingNpc(commands, boat, state, boxes, position, travel, npcTravelLimit);
        if (npcHit != null) {
            position.fma(npcHit.safeFraction(), travel);
            if (surface == GlideSurface.ICE) {
                applyIceRebound(state, bounds, yaw, npcHit.nx(), npcHit.nz(), npcHit.contactX(), npcHit.contactZ(), tuning);
            } else {
                velocity.zero();
            }
            return;
        }
        position.fma(fraction, travel);
        if (firstHit != null && surface == GlideSurface.ICE && firstHit.blockType != null) {
            var normal = firstHit.collisionNormal;
            double contactX = normal.x == 0 ? Math.clamp(firstHit.x + 0.5 - position.x, contactBox.min.x, contactBox.max.x)
                    : normal.x > 0 ? contactBox.min.x : contactBox.max.x;
            double contactZ = normal.z == 0 ? Math.clamp(firstHit.z + 0.5 - position.z, contactBox.min.z, contactBox.max.z)
                    : normal.z > 0 ? contactBox.min.z : contactBox.max.z;
            applyIceRebound(state, bounds, yaw, normal.x, normal.z, contactX, contactZ, tuning);
        } else if (fraction < 1) {
            velocity.zero();
        } else {
            surface.applyDrag(velocity, dt, accelerating, tuning);
        }
    }

    private static void applyIceRebound(Inertia state, Box bounds, float yaw, double nx, double nz,
                                        double contactX, double contactZ, BoatPhysicsSettings.IceTuning tuning) {
        var hull = BoatHull.forBoat(bounds, yaw);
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
        double rebound = closingSpeed >= MIN_CLOSING_SPEED ? closingSpeed * tuning.rebound() / 100.0 : 0;
        velocity.set(tangentX * (1 - ICE_WALL_FRICTION) + nx * rebound, 0,
                tangentZ * (1 - ICE_WALL_FRICTION) + nz * rebound);
        if (closingSpeed < MIN_CLOSING_SPEED || tuning.impactSpin() == 0) {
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
        ICE(0.22),
        LAND(3.0),
        AIR(0.40);

        private final double drag;

        GlideSurface(double drag) {
            this.drag = drag;
        }

        void accelerate(Vector3d velocity, float yaw, double throttle, double dt, BoatPhysicsSettings.IceTuning tuning) {
            // Let water resistance slow down any speed already carried across the shore.
            double limit = this == ICE ? tuning.maxSpeed() : Math.max(MAX_SPEED, velocity.length());
            double acceleration = this == ICE ? tuning.acceleration() : 5.0;
            applyThrust(velocity, yaw, throttle, dt, acceleration, limit);
        }

        static void accelerateOnLand(Vector3d velocity, float yaw, double throttle, double dt,
                                     BoatPhysicsSettings.LandTuning tuning) {
            double speedMultiplier = tuning.speedPercent() / 100.0;
            applyThrust(velocity, yaw, throttle, dt, 2.5 * speedMultiplier, LAND_MAX_SPEED * speedMultiplier);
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
                double resistance = this == ICE ? drag * 100.0 / tuning.inertia() : drag;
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

    public static final class Inertia implements Component<EntityStore> {
        private final Vector3d previous = new Vector3d();
        private double fallStartY = Double.NaN;
        private final Vector3d velocity = new Vector3d();
        private double angularVelocity;
        private double npcImpactCooldown;
        private boolean sprinting;
        private boolean iceMomentum;
        private boolean shoreMomentum;
        private final Vector3d waterApproach = new Vector3d();
        private double waterApproachTime;
        private double waterHandoffTime;
        private SurfaceStep surfaceStep;
        private String boatAnimation;
        private String riderAnimation;
        private boolean piloted;
        private Ref<EntityStore> serverDriver;
        private Ref<EntityStore> inputDriver;
        private final EnumSet<BoatControl> controls = EnumSet.noneOf(BoatControl.class);
        private double splashCooldown;
        private Map<Ref<EntityStore>, Vector3d> neighbors = new HashMap<>();
        private Map<Ref<EntityStore>, Vector3d> nextNeighbors = new HashMap<>();

        private void trackDriver(Ref<EntityStore> driver) {
            if (!Objects.equals(inputDriver, driver)) {
                controls.clear();
                waterApproachTime = 0;
                waterHandoffTime = 0;
                shoreMomentum = false;
                surfaceStep = null;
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
            copy.shoreMomentum = shoreMomentum;
            copy.waterApproach.set(waterApproach);
            copy.waterApproachTime = waterApproachTime;
            copy.waterHandoffTime = waterHandoffTime;
            copy.surfaceStep = surfaceStep;
            copy.boatAnimation = boatAnimation;
            copy.riderAnimation = riderAnimation;
            copy.piloted = piloted;
            copy.serverDriver = serverDriver;
            copy.inputDriver = inputDriver;
            copy.controls.addAll(controls);
            copy.splashCooldown = splashCooldown;
            neighbors.forEach((entity, point) -> copy.neighbors.put(entity, new Vector3d(point)));
            return copy;
        }
    }
}
