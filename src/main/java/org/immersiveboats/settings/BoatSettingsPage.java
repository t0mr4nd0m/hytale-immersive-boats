package org.immersiveboats.settings;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.permissions.PermissionsModule;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

final class BoatSettingsPage extends InteractiveCustomUIPage<BoatSettingsPage.Input> {
    private static final String TRANSLATIONS = "immersive_boats.settings.";
    private static final String PROJECT_URL = "https://github.com/t0mr4nd0m/hytale-immersive-boats";
    private static final PercentageScale ICE_ACCELERATION = new PercentageScale(1, BoatPhysicsSettings.IceTuning.DEFAULT.acceleration(), 15);
    private static final PercentageScale ICE_INERTIA = new PercentageScale(25, BoatPhysicsSettings.IceTuning.DEFAULT.inertia(), 400);
    private static final PercentageScale ICE_REBOUND = new PercentageScale(0, BoatPhysicsSettings.IceTuning.DEFAULT.rebound(), 100);
    private static final PercentageScale ICE_IMPACT_SPIN = new PercentageScale(0, BoatPhysicsSettings.IceTuning.DEFAULT.impactSpin(), 300);
    private static final PercentageScale GROUND_STAMINA = new PercentageScale(BoatPhysicsSettings.LandTuning.MIN_PERCENT,
            BoatPhysicsSettings.LandTuning.DEFAULT_PERCENT, BoatPhysicsSettings.LandTuning.MAX_PERCENT);
    private final BoatPlayerSettings playerSettings;
    private final BoatPhysicsSettings physics;
    private boolean editingPhysics;
    private boolean showingAbout;
    private BoatPhysicsSettings.State initialPhysics;
    private BoatPlayerSettings.Values lastSavedPreferences;

    BoatSettingsPage(PlayerRef player, BoatPlayerSettings playerSettings, BoatPhysicsSettings physics) {
        super(player, CustomPageLifetime.CanDismiss, Input.CODEC);
        this.playerSettings = playerSettings;
        this.physics = physics;
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder commands,
                      @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        UUID player = playerRef.getUuid();
        var preferences = playerSettings.get(player);
        lastSavedPreferences = null;
        showingAbout = false;
        commands.append("ImmersiveBoats/Settings.ui");
        commands.set("#AboutDescription.Text", Message.translation(TRANSLATIONS + "about.description"));
        commands.set("#ProjectLink.Text", PROJECT_URL);
        commands.set("#ApiLabel.Text", Message.translation(TRANSLATIONS + "about.api"));
        commands.set("#AuthorLabel.Text", Message.translation(TRANSLATIONS + "about.author"));
        commands.set("#Heading.Text", Message.translation(TRANSLATIONS + "title"));
        commands.set("#PlayerHeading.Text", Message.translation(TRANSLATIONS + "playerHeading"));
        commands.set("#ServerHeading.Text", Message.translation(TRANSLATIONS + "serverHeading"));
        commands.set("#OpacityLabel.Text", Message.translation(TRANSLATIONS + "opacity"));
        commands.set("#TrailOpacityLabel.Text", Message.translation(TRANSLATIONS + "trailOpacity"));
        commands.set("#GroundOarEffectsLabel.Text", Message.translation(TRANSLATIONS + "groundOarEffects"));
        commands.set("#InteractionLabel.Text", Message.translation(TRANSLATIONS + "interaction"));
        commands.set("#InteractionLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.mode"));
        commands.set("#HideDriverHeldItemsLabel.Text", Message.translation(TRANSLATIONS + "hideDriverHeldItems"));
        commands.set("#AutoBoatCameraLabel.Text", Message.translation(TRANSLATIONS + "autoBoatCamera"));
        initialPhysics = physics.state();
        editingPhysics = canEditPhysics();
        commands.set("#PhysicsHeading.Text", Message.translation(TRANSLATIONS + "physicsHeading"));
        commands.set("#PhysicsLabel.Text", Message.translation(TRANSLATIONS + "physics"));
        commands.set("#PhysicsLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.physics"));
        commands.set("#DismountOnFallLabel.Text", Message.translation(TRANSLATIONS + "dismountOnFall"));
        commands.set("#DismountOnFallLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.dismountOnFall"));
        commands.set("#FallHeightLabel.Text", Message.translation(TRANSLATIONS + "fallHeight"));
        commands.set("#BurnOnLavaLabel.Text", Message.translation(TRANSLATIONS + "burnOnLava"));
        commands.set("#CollisionsHeading.Text", Message.translation(TRANSLATIONS + "collisionsHeading"));
        commands.set("#EntityPushingLabel.Text", Message.translation(TRANSLATIONS + "entityPushing"));
        commands.set("#BoatCollisionsLabel.Text", Message.translation(TRANSLATIONS + "boatCollisions"));
        commands.set("#EntityPushingLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.entityPushing"));
        commands.set("#BoatCollisionsLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.boatCollisions"));
        commands.set("#NpcCollisionsLabel.Text", Message.translation(TRANSLATIONS + "npcCollisions"));
        commands.set("#NpcDamageLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.npcDamage"));
        commands.set("#NpcDamageLabel.Text", Message.translation(TRANSLATIONS + "npcDamage"));
        commands.set("#FluidsHeading.Text", Message.translation(TRANSLATIONS + "fluidsHeading"));
        commands.set("#FluidSpeedControlLabel.Text", Message.translation(TRANSLATIONS + "fluidSpeedControl"));
        commands.set("#FluidSpeedControlLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.fluidSpeedControl"));
        commands.set("#IceHeading.Text", Message.translation(TRANSLATIONS + "iceHeading"));
        commands.set("#IceAccelerationLabel.Text", Message.translation(TRANSLATIONS + "iceAcceleration"));
        commands.set("#IceAccelerationLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.iceAcceleration"));
        commands.set("#IceSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.iceSpeed"));
        commands.set("#IceSpeedLabel.Text", Message.translation(TRANSLATIONS + "iceSpeed"));
        commands.set("#IceInertiaLabel.Text", Message.translation(TRANSLATIONS + "iceInertia"));
        commands.set("#IceInertiaLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.iceInertia"));
        commands.set("#IceReboundLabel.Text", Message.translation(TRANSLATIONS + "iceRebound"));
        commands.set("#IceImpactSpinLabel.Text", Message.translation(TRANSLATIONS + "iceImpactSpin"));
        commands.set("#IceImpactSpinLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.iceImpactSpin"));
        commands.set("#SnowHeading.Text", Message.translation(TRANSLATIONS + "snowHeading"));
        commands.set("#MudHeading.Text", Message.translation(TRANSLATIONS + "mudHeading"));
        commands.set("#LandHeading.Text", Message.translation(TRANSLATIONS + "landHeading"));
        commands.set("#SnowSpeedLabel.Text", Message.translation(TRANSLATIONS + "snowSpeed"));
        commands.set("#MudSpeedLabel.Text", Message.translation(TRANSLATIONS + "mudSpeed"));
        commands.set("#LavaSpeedLabel.Text", Message.translation(TRANSLATIONS + "lavaSpeed"));
        commands.set("#SlimeSpeedLabel.Text", Message.translation(TRANSLATIONS + "slimeSpeed"));
        commands.set("#TarSpeedLabel.Text", Message.translation(TRANSLATIONS + "tarSpeed"));
        commands.set("#PoisonSpeedLabel.Text", Message.translation(TRANSLATIONS + "poisonSpeed"));
        commands.set("#LandSpeedLabel.Text", Message.translation(TRANSLATIONS + "landSpeed"));
        commands.set("#SnowSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.snowSpeed"));
        commands.set("#MudSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.mudSpeed"));
        commands.set("#LavaSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.lavaSpeed"));
        commands.set("#SlimeSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.slimeSpeed"));
        commands.set("#TarSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.tarSpeed"));
        commands.set("#PoisonSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.poisonSpeed"));
        commands.set("#LandSpeedLabel.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.landSpeed"));
        for (String id : new String[]{"LandStamina", "SnowStamina", "MudStamina"}) {
            commands.set("#" + id + "Label.Text", Message.translation(TRANSLATIONS + "groundStamina"));
            commands.set("#" + id + "Label.TooltipTextSpans", Message.translation(TRANSLATIONS + "tip.groundStamina"));
        }
        commands.set("#ToggleAbout.Text", Message.translation(TRANSLATIONS + "aboutButton"));
        commands.set("#Reset.Text", Message.translation(TRANSLATIONS + "reset"));
        commands.set("#Apply.Text", Message.translation(TRANSLATIONS + "apply"));
        commands.set("#Mode.Entries", Arrays.stream(LandInteraction.values())
                .map(mode -> new DropdownEntryInfo(
                        LocalizableString.fromMessageId(TRANSLATIONS + "mode." + mode.argument()), mode.argument()))
                .toList());

        setValues(commands, preferences, initialPhysics);
        if (!editingPhysics) {
            showServerStatus(commands, initialPhysics);
        } else if (physics.loadFailed() || physics.warningCount() > 0) {
            String warning = physics.recoveryPending() ? "serverRecovery" : "serverWarnings";
            var notice = physics.loadFailed()
                    ? Message.translation(TRANSLATIONS + "serverUnreadable")
                    : Message.translation(TRANSLATIONS + warning).param("count", physics.warningCount());
            commands.set("#ServerReadOnly.Text", notice);
            commands.set("#ServerReadOnly.Visible", true);
        }

        var apply = EventData.of("Action", "apply")
                .append("@Opacity", "#Opacity.Value")
                .append("@TrailOpacity", "#TrailOpacity.Value")
                .append("@GroundOarEffects", "#GroundOarEffects.Value")
                .append("@Mode", "#Mode.Value")
                .append("@HideDriverHeldItems", "#HideDriverHeldItems.Value")
                .append("@AutoBoatCamera", "#AutoBoatCamera.Value");
        if (editingPhysics) {
            var dependencies = EventData.of("Action", "dependencies")
                    .append("@EnhancedPhysics", "#EnhancedPhysics.Value")
                    .append("@DismountOnFall", "#DismountOnFall.Value")
                    .append("@NpcCollisions", "#NpcCollisions.Value")
                    .append("@FluidSpeedControl", "#FluidSpeedControl.Value")
                    .append("@IceSpeed", "#IceSpeed.Value")
                    .append("@SnowSpeed", "#SnowSpeed.Value")
                    .append("@MudSpeed", "#MudSpeed.Value")
                    .append("@LandSpeed", "#LandSpeed.Value");
            for (String id : new String[]{"EnhancedPhysics", "DismountOnFall", "NpcCollisions",
                    "FluidSpeedControl", "IceSpeed", "SnowSpeed", "MudSpeed", "LandSpeed"}) {
                events.addEventBinding(CustomUIEventBindingType.ValueChanged, "#" + id, dependencies, false);
            }
            for (String id : new String[]{"NpcDamage", "LavaSpeed", "SlimeSpeed", "TarSpeed", "PoisonSpeed"}) {
                events.addEventBinding(CustomUIEventBindingType.ValueChanged, "#" + id,
                        EventData.of("Action", "zeroDisabledLabel").append("@" + id, "#" + id + ".Value"), false);
            }
            apply.append("@EnhancedPhysics", "#EnhancedPhysics.Value")
                    .append("@BurnOnLava", "#BurnOnLava.Value")
                    .append("@IceAcceleration", "#IceAcceleration.Value")
                    .append("@IceSpeed", "#IceSpeed.Value")
                    .append("@IceInertia", "#IceInertia.Value")
                    .append("@IceRebound", "#IceRebound.Value")
                    .append("@IceImpactSpin", "#IceImpactSpin.Value")
                    .append("@NpcCollisions", "#NpcCollisions.Value")
                    .append("@EntityPushing", "#EntityPushing.Value")
                    .append("@BoatCollisions", "#BoatCollisions.Value")
                    .append("@NpcDamage", "#NpcDamage.Value")
                    .append("@DismountOnFall", "#DismountOnFall.Value")
                    .append("@FallHeight", "#FallHeight.Value")
                    .append("@FluidSpeedControl", "#FluidSpeedControl.Value")
                    .append("@SnowSpeed", "#SnowSpeed.Value")
                    .append("@MudSpeed", "#MudSpeed.Value")
                    .append("@LavaSpeed", "#LavaSpeed.Value")
                    .append("@SlimeSpeed", "#SlimeSpeed.Value")
                    .append("@TarSpeed", "#TarSpeed.Value")
                    .append("@PoisonSpeed", "#PoisonSpeed.Value")
                    .append("@LandSpeed", "#LandSpeed.Value")
                    .append("@SnowStamina", "#SnowStamina.Value")
                    .append("@MudStamina", "#MudStamina.Value")
                    .append("@LandStamina", "#LandStamina.Value");
        }
        events.addEventBinding(CustomUIEventBindingType.Activating, "#ToggleAbout", EventData.of("Action", "about"));
        events.addEventBinding(CustomUIEventBindingType.Activating, "#ProjectLink", EventData.of("Action", "github"));
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Reset", EventData.of("Action", "reset"));
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Apply", apply);
    }

    private static void showServerStatus(UICommandBuilder commands, BoatPhysicsSettings.State state) {
        commands.set("#ServerReadOnly.Text", Message.translation(TRANSLATIONS + "serverReadOnly"));
        commands.set("#ServerReadOnly.Visible", true);
        boolean fall = state.enabled() && state.fall().enabled();
        boolean collisions = state.enabled() && state.npc().collisions();
        boolean ice = state.canDriveOnIce();
        boolean land = state.canDriveOnLand();
        status(commands, "EnhancedPhysics", state.enabled());
        status(commands, "DismountOnFall", fall);
        status(commands, "FallHeight", fall, state.fall().height());
        status(commands, "BurnOnLava", state.canBurnOnLava());
        status(commands, "EntityPushing", state.enabled() && state.entityPushing());
        status(commands, "BoatCollisions", state.enabled() && state.boatCollisions());
        status(commands, "NpcCollisions", collisions);
        zeroDisabledStatus(commands, "NpcDamage", collisions, state.npc().damage());
        status(commands, "FluidSpeedControl", state.controlsFluidSpeed());
        zeroDisabledStatus(commands, "SnowSpeed", state.enabled(), state.snowSpeedPercent());
        zeroDisabledStatus(commands, "MudSpeed", state.enabled(), state.mudSpeedPercent());
        zeroDisabledStatus(commands, "LavaSpeed", state.controlsFluidSpeed(), state.lavaSpeedPercent());
        zeroDisabledStatus(commands, "SlimeSpeed", state.controlsFluidSpeed(), state.slimeSpeedPercent());
        zeroDisabledStatus(commands, "TarSpeed", state.controlsFluidSpeed(), state.tarSpeedPercent());
        zeroDisabledStatus(commands, "PoisonSpeed", state.controlsFluidSpeed(), state.poisonSpeedPercent());
        status(commands, "IceAcceleration", ice, ICE_ACCELERATION.toPercent(state.ice().acceleration()));
        zeroDisabledStatus(commands, "IceSpeed", state.enabled(), state.ice().speedPercent());
        status(commands, "IceInertia", ice, ICE_INERTIA.toPercent(state.ice().inertia()));
        status(commands, "IceRebound", ice, ICE_REBOUND.toPercent(state.ice().rebound()));
        status(commands, "IceImpactSpin", ice, ICE_IMPACT_SPIN.toPercent(state.ice().impactSpin()));
        zeroDisabledStatus(commands, "LandSpeed", state.enabled(), state.land().speedPercent());
        status(commands, "SnowStamina", state.canDriveOnSnow(), GROUND_STAMINA.toPercent(state.snowStaminaPercent()));
        status(commands, "MudStamina", state.canDriveOnMud(), GROUND_STAMINA.toPercent(state.mudStaminaPercent()));
        status(commands, "LandStamina", land, GROUND_STAMINA.toPercent(state.land().staminaPercent()));
    }

    private static void updateFluidLabels(UICommandBuilder commands, Integer lava, Integer slime, Integer tar, Integer poison) {
        zeroDisabledLabel(commands, "LavaSpeed", lava);
        zeroDisabledLabel(commands, "SlimeSpeed", slime);
        zeroDisabledLabel(commands, "TarSpeed", tar);
        zeroDisabledLabel(commands, "PoisonSpeed", poison);
    }

    private static void zeroDisabledLabel(UICommandBuilder commands, String id, Integer value) {
        if (value == null) {
            return;
        }
        // Label.Text accepts a single translation, not a composite message.
        String key = TRANSLATIONS + Character.toLowerCase(id.charAt(0)) + id.substring(1);
        commands.set("#" + id + "Label.Text", Message.translation(value == 0 ? key + "Disabled" : key));
    }

    private static void zeroDisabledStatus(UICommandBuilder commands, String id, boolean active, int value) {
        if (active && value == 0) {
            status(commands, id, false);
        } else {
            status(commands, id, active, value);
        }
    }

    private static void status(UICommandBuilder commands, String id, boolean enabled) {
        showStatus(commands, id);
        commands.set("#" + id + "Status.Text", Message.translation(TRANSLATIONS + (enabled ? "enabled" : "disabled")));
    }

    private static void status(UICommandBuilder commands, String id, boolean active, int value) {
        showStatus(commands, id);
        commands.set("#" + id + "Status.Text", active ? Integer.toString(value) : "—");
    }

    private static void showStatus(UICommandBuilder commands, String id) {
        commands.set("#" + id + ".Visible", false);
        commands.set("#" + id + "Status.Visible", true);
    }

    private static void updateDependencies(UICommandBuilder commands, boolean physics, boolean fall,
                                           boolean collisions, boolean fluids,
                                           int iceSpeed, int snowSpeed, int mudSpeed, int landSpeed) {
        zeroDisabledLabel(commands, "SnowSpeed", snowSpeed);
        zeroDisabledLabel(commands, "MudSpeed", mudSpeed);
        zeroDisabledLabel(commands, "IceSpeed", iceSpeed);
        zeroDisabledLabel(commands, "LandSpeed", landSpeed);
        setActive(commands, physics, "DismountOnFall", "BurnOnLava", "EntityPushing", "BoatCollisions", "NpcCollisions", "FluidSpeedControl",
                "IceSpeed", "SnowSpeed", "MudSpeed", "LandSpeed");
        setActive(commands, physics && fluids, "LavaSpeed", "SlimeSpeed", "TarSpeed", "PoisonSpeed");
        setActive(commands, physics && fall, "FallHeight");
        setActive(commands, physics && collisions, "NpcDamage");
        setActive(commands, physics && iceSpeed > 0, "IceAcceleration", "IceInertia", "IceRebound", "IceImpactSpin");
        setActive(commands, physics && snowSpeed > 0, "SnowStamina");
        setActive(commands, physics && mudSpeed > 0, "MudStamina");
        setActive(commands, physics && landSpeed > 0, "LandStamina");
    }

    private static void setActive(UICommandBuilder commands, boolean active, String... ids) {
        for (String id : ids) {
            commands.set("#" + id + ".HitTestVisible", active);
            commands.set("#" + id + "Shade.Visible", !active);
        }
    }

    private void setValues(UICommandBuilder commands, BoatPlayerSettings.Values preferences,
                           BoatPhysicsSettings.State physicsValues) {
        commands.set("#HideDriverHeldItems.Value", preferences.hideDriverHeldItems());
        commands.set("#AutoBoatCamera.Value", preferences.autoBoatCamera());
        commands.set("#Opacity.Value", preferences.opacity());
        commands.set("#TrailOpacity.Value", preferences.trailOpacity());
        commands.set("#GroundOarEffects.Value", preferences.groundOarEffects());
        commands.set("#Mode.Value", preferences.interaction().argument());
        if (editingPhysics) {
            updateDependencies(commands, physicsValues.enabled(), physicsValues.fall().enabled(),
                    physicsValues.npc().collisions(),
                    physicsValues.fluidSpeedControl(),
                    physicsValues.ice().speedPercent(), physicsValues.snowSpeedPercent(),
                    physicsValues.mudSpeedPercent(), physicsValues.land().speedPercent());
            commands.set("#EnhancedPhysics.Value", physicsValues.enabled());
            commands.set("#BurnOnLava.Value", physicsValues.burnOnLava());
            commands.set("#IceAcceleration.Value", ICE_ACCELERATION.toPercent(physicsValues.ice().acceleration()));
            commands.set("#IceSpeed.Value", physicsValues.ice().speedPercent());
            commands.set("#IceInertia.Value", ICE_INERTIA.toPercent(physicsValues.ice().inertia()));
            commands.set("#IceRebound.Value", ICE_REBOUND.toPercent(physicsValues.ice().rebound()));
            commands.set("#IceImpactSpin.Value", ICE_IMPACT_SPIN.toPercent(physicsValues.ice().impactSpin()));
            commands.set("#EntityPushing.Value", physicsValues.entityPushing());
            commands.set("#BoatCollisions.Value", physicsValues.boatCollisions());
            commands.set("#NpcCollisions.Value", physicsValues.npc().collisions());
            zeroDisabledLabel(commands, "NpcDamage", physicsValues.npc().damage());
            commands.set("#NpcDamage.Value", physicsValues.npc().damage());
            commands.set("#DismountOnFall.Value", physicsValues.fall().enabled());
            commands.set("#FallHeight.Value", physicsValues.fall().height());
            commands.set("#FluidSpeedControl.Value", physicsValues.fluidSpeedControl());
            updateFluidLabels(commands, physicsValues.lavaSpeedPercent(),
                    physicsValues.slimeSpeedPercent(), physicsValues.tarSpeedPercent(), physicsValues.poisonSpeedPercent());
            commands.set("#SnowSpeed.Value", physicsValues.snowSpeedPercent());
            commands.set("#MudSpeed.Value", physicsValues.mudSpeedPercent());
            commands.set("#LavaSpeed.Value", physicsValues.lavaSpeedPercent());
            commands.set("#SlimeSpeed.Value", physicsValues.slimeSpeedPercent());
            commands.set("#TarSpeed.Value", physicsValues.tarSpeedPercent());
            commands.set("#PoisonSpeed.Value", physicsValues.poisonSpeedPercent());
            commands.set("#LandSpeed.Value", physicsValues.land().speedPercent());
            commands.set("#SnowStamina.Value", GROUND_STAMINA.toPercent(physicsValues.snowStaminaPercent()));
            commands.set("#MudStamina.Value", GROUND_STAMINA.toPercent(physicsValues.mudStaminaPercent()));
            commands.set("#LandStamina.Value", GROUND_STAMINA.toPercent(physicsValues.land().staminaPercent()));
        }
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store,
                                @Nonnull Input input) {
        if ("zeroDisabledLabel".equals(input.action) && editingPhysics) {
            var commands = new UICommandBuilder();
            zeroDisabledLabel(commands, "NpcDamage", input.npcDamage);
            updateFluidLabels(commands, input.lavaSpeed, input.slimeSpeed, input.tarSpeed, input.poisonSpeed);
            sendUpdate(commands);
            return;
        }
        if ("dependencies".equals(input.action)) {
            if (editingPhysics && input.enhancedPhysics != null && input.dismountOnFall != null
                    && input.npcCollisions != null
                    && input.fluidSpeedControl != null && input.iceSpeed != null
                    && input.snowSpeed != null && input.mudSpeed != null && input.landSpeed != null) {
                var commands = new UICommandBuilder();
                updateDependencies(commands, input.enhancedPhysics, input.dismountOnFall, input.npcCollisions,
                        input.fluidSpeedControl, input.iceSpeed, input.snowSpeed, input.mudSpeed, input.landSpeed);
                sendUpdate(commands);
            }
            return;
        }
        if (showingAbout && "github".equals(input.action)) {
            playerRef.sendMessage(Message.raw(PROJECT_URL).link(PROJECT_URL));
            sendUpdate(new UICommandBuilder()
                    .set("#ProjectHint.Text", Message.translation(TRANSLATIONS + "about.linkSent")));
            return;
        }
        if ("about".equals(input.action)) {
            showingAbout = !showingAbout;
            sendUpdate(new UICommandBuilder()
                    .set("#About.Visible", showingAbout)
                    .set("#ProjectHint.Text", Message.translation(TRANSLATIONS + "about.sendLink"))
                    .set("#Settings.Visible", !showingAbout)
                    .set("#ToggleAbout.Text", Message.translation(TRANSLATIONS + (showingAbout ? "back" : "aboutButton")))
                    .set("#Reset.Visible", !showingAbout)
                    .set("#Apply.Visible", !showingAbout)
                    .set("#Status.Visible", false));
            return;
        }
        if ("reset".equals(input.action)) {
            var commands = new UICommandBuilder();
            setValues(commands, BoatPlayerSettings.DEFAULTS, BoatPhysicsSettings.DEFAULTS);
            sendUpdate(commands.set("#Status.Visible", false));
            return;
        }
        String error = "apply".equals(input.action) ? apply(input) : "invalidAction";
        if (error == null) {
            close();
            return;
        }
        sendUpdate(new UICommandBuilder().set("#StatusMessage.Text", Message.translation(TRANSLATIONS + error))
                .set("#Status.Visible", true));
    }

    @Nullable
    private String apply(Input input) {
        if (isInvalidPercentage(input.opacity) || isInvalidPercentage(input.trailOpacity)) {
            return "invalidPercentage";
        }
        var mode = LandInteraction.parse(input.mode);
        if (mode == null) {
            return "invalidMode";
        }
        if (input.hideDriverHeldItems == null || input.autoBoatCamera == null || input.groundOarEffects == null) {
            return "invalidAction";
        }
        var submittedPhysics = initialPhysics;
        if (editingPhysics) {
            if (input.burnOnLava == null || input.fluidSpeedControl == null
                    || isInvalidPercentage(input.lavaSpeed)
                    || isInvalidPercentage(input.slimeSpeed)
                    || isInvalidPercentage(input.tarSpeed)
                    || isInvalidPercentage(input.poisonSpeed)
                    || isInvalidPercentage(input.snowSpeed)
                    || isInvalidPercentage(input.mudSpeed)) {
                return "invalidAction";
            }
            if (input.enhancedPhysics == null || isInvalidPercentage(input.iceAcceleration)
                    || isOutsideRange(input.iceSpeed, BoatPhysicsSettings.IceTuning.MAX_SPEED_PERCENT)
                    || isInvalidPercentage(input.iceInertia)
                    || isInvalidPercentage(input.iceRebound) || isInvalidPercentage(input.iceImpactSpin)) {
                return "invalidIceTuning";
            }
            if (input.entityPushing == null || input.boatCollisions == null || input.npcCollisions == null
                    || isOutsideRange(input.npcDamage, BoatPhysicsSettings.NpcTuning.MAX_DAMAGE)) {
                return "invalidNpcTuning";
            }
            if (input.dismountOnFall == null || isOutsideRange(input.fallHeight, BoatPhysicsSettings.FallTuning.MAX_HEIGHT)) {
                return "invalidFallTuning";
            }
            if (isInvalidPercentage(input.snowStamina) || isInvalidPercentage(input.mudStamina)
                    || isInvalidPercentage(input.landSpeed)
                    || isInvalidPercentage(input.landStamina)) {
                return "invalidLandTuning";
            }
            var initialIce = initialPhysics.ice();
            var initialLand = initialPhysics.land();
            submittedPhysics = new BoatPhysicsSettings.State(input.enhancedPhysics, input.entityPushing, input.boatCollisions,
                    new BoatPhysicsSettings.IceTuning(
                            ICE_ACCELERATION.fromPercent(input.iceAcceleration, initialIce.acceleration()),
                            input.iceSpeed,
                            ICE_INERTIA.fromPercent(input.iceInertia, initialIce.inertia()),
                            ICE_REBOUND.fromPercent(input.iceRebound, initialIce.rebound()),
                            ICE_IMPACT_SPIN.fromPercent(input.iceImpactSpin, initialIce.impactSpin())),
                    new BoatPhysicsSettings.NpcTuning(input.npcCollisions, input.npcDamage),
                    new BoatPhysicsSettings.FallTuning(input.dismountOnFall, input.fallHeight),
                    new BoatPhysicsSettings.LandTuning(
                            input.landSpeed,
                            GROUND_STAMINA.fromPercent(input.landStamina, initialLand.staminaPercent())),
                    input.burnOnLava,
                    input.snowSpeed, input.mudSpeed,
                    GROUND_STAMINA.fromPercent(input.snowStamina, initialPhysics.snowStaminaPercent()),
                    GROUND_STAMINA.fromPercent(input.mudStamina, initialPhysics.mudStaminaPercent()),
                    input.slimeSpeed, input.lavaSpeed, input.tarSpeed, input.poisonSpeed, input.fluidSpeedControl);
        }
        boolean changePhysics = !submittedPhysics.equals(initialPhysics);
        if (changePhysics && !canEditPhysics()) {
            return "physicsPermission";
        }
        var submittedPreferences = new BoatPlayerSettings.Values(input.opacity, mode, input.hideDriverHeldItems,
                input.autoBoatCamera, input.trailOpacity, input.groundOarEffects);
        boolean playerSaveFailed = false;
        if (!submittedPreferences.equals(lastSavedPreferences)) {
            try {
                playerSettings.save(playerRef.getUuid(), submittedPreferences);
                lastSavedPreferences = submittedPreferences;
            } catch (IOException e) {
                playerSaveFailed = true;
            }
        }
        if (editingPhysics && canEditPhysics()) {
            try {
                physics.saveChanges(initialPhysics, submittedPhysics);
                // Keep the baseline aligned with the form. Other admins may have changed separate fields.
                initialPhysics = submittedPhysics;
            } catch (IOException e) {
                if (physics.loadFailed()) {
                    return playerSaveFailed ? "bothFailedUnreadServer" : "unreadServer";
                }
                return playerSaveFailed ? "bothSavesFailed" : "serverSaveFailed";
            }
        }
        if (playerSaveFailed) {
            return changePhysics ? "playerSaveFailedServerSaved" : "playerSaveFailed";
        }
        return null;
    }

    private static boolean isInvalidPercentage(Integer value) {
        return isOutsideRange(value, BoatPlayerSettings.MAX_PERCENT);
    }

    private static boolean isOutsideRange(Integer value, int max) {
        return value == null || value < 0 || value > max;
    }

    private boolean canEditPhysics() {
        return PermissionsModule.get().hasPermission(playerRef.getUuid(), BoatPhysicsSettings.EDIT_PERMISSION);
    }

    private record PercentageScale(int min, int defaultValue, int max) {
        private static final int MIDPOINT = 50;

        int toPercent(int value) {
            if (value == defaultValue) {
                return MIDPOINT;
            }
            // Reserve the endpoints and midpoint so they always select their exact physical values.
            if (value < defaultValue) {
                return Math.clamp(Math.round(MIDPOINT * (value - min) / (double) (defaultValue - min)),
                        value == min ? 0 : 1, MIDPOINT - 1);
            }
            return Math.clamp(MIDPOINT + Math.round(MIDPOINT * (value - defaultValue) / (double) (max - defaultValue)),
                    MIDPOINT + 1, value == max ? 100 : 99);
        }

        int fromPercent(int percent, int initialValue) {
            // Several saved values may share one displayed percentage. Preserve unchanged fields.
            if (percent == toPercent(initialValue)) {
                return initialValue;
            }
            if (percent <= MIDPOINT) {
                return min + (int) Math.round((defaultValue - min) * percent / (double) MIDPOINT);
            }
            return defaultValue + (int) Math.round((max - defaultValue) * (percent - MIDPOINT) / (double) MIDPOINT);
        }
    }

    static final class Input {
        private static final BuilderCodec<Input> CODEC = BuilderCodec.builder(Input.class, Input::new)
                .append(new KeyedCodec<>("Action", Codec.STRING), (data, value) -> data.action = value,
                        data -> data.action).add()
                .append(new KeyedCodec<>("@Opacity", Codec.INTEGER), (data, value) -> data.opacity = value,
                        data -> data.opacity).add()
                .append(new KeyedCodec<>("@TrailOpacity", Codec.INTEGER),
                        (data, value) -> data.trailOpacity = value, data -> data.trailOpacity).add()
                .append(new KeyedCodec<>("@GroundOarEffects", Codec.BOOLEAN),
                        (data, value) -> data.groundOarEffects = value, data -> data.groundOarEffects).add()
                .append(new KeyedCodec<>("@Mode", Codec.STRING), (data, value) -> data.mode = value,
                        data -> data.mode).add()
                .append(new KeyedCodec<>("@HideDriverHeldItems", Codec.BOOLEAN),
                        (data, value) -> data.hideDriverHeldItems = value, data -> data.hideDriverHeldItems).add()
                .append(new KeyedCodec<>("@AutoBoatCamera", Codec.BOOLEAN),
                        (data, value) -> data.autoBoatCamera = value, data -> data.autoBoatCamera).add()
                .append(new KeyedCodec<>("@EnhancedPhysics", Codec.BOOLEAN),
                        (data, value) -> data.enhancedPhysics = value, data -> data.enhancedPhysics).add()
                .append(new KeyedCodec<>("@IceAcceleration", Codec.INTEGER),
                        (data, value) -> data.iceAcceleration = value, data -> data.iceAcceleration).add()
                .append(new KeyedCodec<>("@IceSpeed", Codec.INTEGER),
                        (data, value) -> data.iceSpeed = value, data -> data.iceSpeed).add()
                .append(new KeyedCodec<>("@IceInertia", Codec.INTEGER),
                        (data, value) -> data.iceInertia = value, data -> data.iceInertia).add()
                .append(new KeyedCodec<>("@IceRebound", Codec.INTEGER),
                        (data, value) -> data.iceRebound = value, data -> data.iceRebound).add()
                .append(new KeyedCodec<>("@IceImpactSpin", Codec.INTEGER),
                        (data, value) -> data.iceImpactSpin = value, data -> data.iceImpactSpin).add()
                .append(new KeyedCodec<>("@EntityPushing", Codec.BOOLEAN),
                        (data, value) -> data.entityPushing = value, data -> data.entityPushing).add()
                .append(new KeyedCodec<>("@BoatCollisions", Codec.BOOLEAN),
                        (data, value) -> data.boatCollisions = value, data -> data.boatCollisions).add()
                .append(new KeyedCodec<>("@NpcCollisions", Codec.BOOLEAN),
                        (data, value) -> data.npcCollisions = value, data -> data.npcCollisions).add()
                .append(new KeyedCodec<>("@NpcDamage", Codec.INTEGER),
                        (data, value) -> data.npcDamage = value, data -> data.npcDamage).add()
                .append(new KeyedCodec<>("@BurnOnLava", Codec.BOOLEAN),
                        (data, value) -> data.burnOnLava = value, data -> data.burnOnLava).add()
                .append(new KeyedCodec<>("@DismountOnFall", Codec.BOOLEAN),
                        (data, value) -> data.dismountOnFall = value, data -> data.dismountOnFall).add()
                .append(new KeyedCodec<>("@FallHeight", Codec.INTEGER),
                        (data, value) -> data.fallHeight = value, data -> data.fallHeight).add()
                .append(new KeyedCodec<>("@FluidSpeedControl", Codec.BOOLEAN),
                        (data, value) -> data.fluidSpeedControl = value, data -> data.fluidSpeedControl).add()
                .append(new KeyedCodec<>("@SnowSpeed", Codec.INTEGER),
                        (data, value) -> data.snowSpeed = value, data -> data.snowSpeed).add()
                .append(new KeyedCodec<>("@MudSpeed", Codec.INTEGER),
                        (data, value) -> data.mudSpeed = value, data -> data.mudSpeed).add()
                .append(new KeyedCodec<>("@LavaSpeed", Codec.INTEGER),
                        (data, value) -> data.lavaSpeed = value, data -> data.lavaSpeed).add()
                .append(new KeyedCodec<>("@SlimeSpeed", Codec.INTEGER),
                        (data, value) -> data.slimeSpeed = value, data -> data.slimeSpeed).add()
                .append(new KeyedCodec<>("@TarSpeed", Codec.INTEGER),
                        (data, value) -> data.tarSpeed = value, data -> data.tarSpeed).add()
                .append(new KeyedCodec<>("@PoisonSpeed", Codec.INTEGER),
                        (data, value) -> data.poisonSpeed = value, data -> data.poisonSpeed).add()
                .append(new KeyedCodec<>("@LandSpeed", Codec.INTEGER),
                        (data, value) -> data.landSpeed = value, data -> data.landSpeed).add()
                .append(new KeyedCodec<>("@SnowStamina", Codec.INTEGER),
                        (data, value) -> data.snowStamina = value, data -> data.snowStamina).add()
                .append(new KeyedCodec<>("@MudStamina", Codec.INTEGER),
                        (data, value) -> data.mudStamina = value, data -> data.mudStamina).add()
                .append(new KeyedCodec<>("@LandStamina", Codec.INTEGER),
                        (data, value) -> data.landStamina = value, data -> data.landStamina).add()
                .build();

        private String action = "";
        private Integer opacity;
        private Integer trailOpacity;
        private Boolean groundOarEffects;
        private String mode;
        private Boolean hideDriverHeldItems;
        private Boolean autoBoatCamera;
        private Boolean enhancedPhysics;
        private Integer iceAcceleration;
        private Integer iceSpeed;
        private Integer iceInertia;
        private Integer iceRebound;
        private Integer iceImpactSpin;
        private Boolean entityPushing;
        private Boolean boatCollisions;
        private Boolean npcCollisions;
        private Integer npcDamage;
        private Boolean burnOnLava;
        private Boolean dismountOnFall;
        private Integer fallHeight;
        private Boolean fluidSpeedControl;
        private Integer snowSpeed;
        private Integer mudSpeed;
        private Integer lavaSpeed;
        private Integer slimeSpeed;
        private Integer tarSpeed;
        private Integer poisonSpeed;
        private Integer landSpeed;
        private Integer snowStamina;
        private Integer mudStamina;
        private Integer landStamina;
    }
}
