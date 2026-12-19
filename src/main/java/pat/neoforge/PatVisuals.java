package pat.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;

import pat.*;
import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

import java.io.IOException;
import java.util.*;
import java.util.function.*;

/** Client-only. Create one registry in the consumer's client mod constructor. */
public final class PatVisuals {
    public interface ArmorInput {
        void accept(Player player, ItemStack stack, PatVisual visual);
    }

    private final Map<ResourceLocation, Binding> bindings = new LinkedHashMap<>();
    private final List<Consumer<EntityRenderersEvent.RegisterRenderers>> renderers =
            new ArrayList<>();
    private final PatEquipment gear = new PatEquipment();

    private static final java.util.concurrent.atomic.AtomicBoolean ticking =
            new java.util.concurrent.atomic.AtomicBoolean();

    public PatVisuals(IEventBus modBus) {
        if (ticking.compareAndSet(false, true)) NeoForge.EVENT_BUS.addListener(PatExtras::update);
        modBus.addListener(this::models);
        modBus.addListener(this::register);
        modBus.addListener(gear::extensions);
        modBus.addListener(gear::layers);
        NeoForge.EVENT_BUS.addListener(gear::beforePlayer);
        NeoForge.EVENT_BUS.addListener(gear::firstPerson);
    }

    /** Register a scalar item state without exposing client renderer classes to the consumer. */
    public static void property(IEventBus bus,Supplier<Item> item,ResourceLocation id,ToDoubleFunction<ItemStack> sample){
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e)->e.enqueueWork(()->
                net.minecraft.client.renderer.item.ItemProperties.register(item.get(),id,(stack,w,user,seed)->(float)sample.applyAsDouble(stack))));
    }
    public static void tintedWater(IEventBus bus,Supplier<net.neoforged.neoforge.fluids.FluidType> type,int argb){
        bus.addListener((net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent e)->
                e.registerFluidType(new net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions(){
                    public int getTintColor(){return argb;}
                    public ResourceLocation getStillTexture(){return ResourceLocation.withDefaultNamespace("block/water_still");}
                    public ResourceLocation getFlowingTexture(){return ResourceLocation.withDefaultNamespace("block/water_flow");}
                },type.get()));
    }
    private Binding bind(String name) {
        return bindings.computeIfAbsent(ResourceLocation.parse(name), id -> new Binding(id.toString()));
    }

    private void register(EntityRenderersEvent.RegisterRenderers event) {
        renderers.forEach(handler -> handler.accept(event));
    }

    private void models(ModelEvent.RegisterAdditional event) {
        PatExtras.reload();PatAudio.reset();PatProfile.reset();
        var resources = Minecraft.getInstance().getResourceManager();
        bindings.forEach(
                (id, b) -> {
                    var path =
                            id.withPrefix("visuals/")
                                    .withSuffix(id.getPath().endsWith(".patfx") ? "" : ".pate");
                    try (var in = resources.open(path)) {
                        PatScene scene = PatScene.read(in);
                        for (var model : scene.models()) event.register(modelId(model));
                        b.asset = new Asset(scene);
                    } catch (java.io.IOException | IllegalArgumentException error) {
                        if (b.asset != null)
                            for (var model : b.asset.scene.models()) event.register(modelId(model));
                        org.slf4j.LoggerFactory.getLogger("PAT")
                                .error("Could not reload {}", path, error);
                    }
                });
    }

    static ModelResourceLocation modelId(PatAssets.Key id) {
        return ModelResourceLocation.standalone(
                ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()));
    }

    static final class Asset {
        final PatScene scene;
        final Map<Object, PatScene.Player> instances = new WeakHashMap<>();

        Asset(PatScene scene) {
            this.scene = scene;
        }
    }

    static final class Binding {
        final String resource;
        Binding(String resource){this.resource=resource;}
        volatile Asset asset;

        Set<String> hide() {
            var a = asset;
            return a == null ? Set.of() : a.scene.hidden();
        }

        PatScene.Frame frame(Object owner, PatVisual visual, double tick) {
            var a = asset;
            if (a == null) return null;
            visual.forEachFluid(
                    (name, f) -> {
                        if (f instanceof FluidStack stack)
                            visual.set(name + ".amount", stack.getAmount());
                    });
            a.scene
                    .inputs()
                    .forEach(
                            (key, def) -> {
                                if (key.endsWith(".page")) visual.set(key, visual.value(key, def));
                            });
            long begin=PatProfile.enabled?System.nanoTime():0;
            if(visual.value("distance",0)>PatProfile.quality.distance)tick=Math.floor(tick/3)*3;
            var sampled=a.instances.computeIfAbsent(owner, key -> a.scene.player()).sample(visual,tick);
            if(begin!=0)PatProfile.record(resource,System.nanoTime()-begin,sampled,a.instances.size());
            return sampled;
        }
    }

    public <B extends BlockEntity> void blockEntity(
            Supplier<? extends BlockEntityType<B>> type,
            String id,
            BiConsumer<B, PatVisual> source) {
        blockEntity(type, id, source, new AABB(0, 0, 0, 1, 1, 1));
    }

    public <B extends BlockEntity> void blockEntity(
            Supplier<? extends BlockEntityType<B>> type,
            String id,
            BiConsumer<B, PatVisual> source,
            AABB localBounds) {
        blockEntityWithEffects(type, id, source, localBounds);
    }

    public <B extends BlockEntity> void blockEntityWithEffects(
            Supplier<? extends BlockEntityType<B>> type,
            String id,
            BiConsumer<B, PatVisual> source,
            AABB localBounds,
            String... effects) {
        Binding b = bind(id);
        var extras = Arrays.stream(effects).distinct().map(this::bind).toList();
        renderers.add(
                event ->
                        event.registerBlockEntityRenderer(
                                type.get(),
                                context ->
                                        new BlockEntityRenderer<B>() {
                                            @Override
                                            public AABB getRenderBoundingBox(B be) {
                                                return localBounds.move(be.getBlockPos());
                                            }

                                            @Override
                                            public void render(
                                                    B be,
                                                    float partial,
                                                    PoseStack pose,
                                                    MultiBufferSource buffers,
                                                    int light,
                                                    int overlay) {
                                                if (be.getLevel() == null) return;
                                                double now =
                                                        be.getLevel().getGameTime()
                                                                + (double) partial;
                                                var visual =
                                                        new PatVisual()
                                                                .set("partial_tick", partial)
                                                                .set(
                                                                        "seed",
                                                                        be.getBlockPos()
                                                                                .hashCode());
                                                var pos = be.getBlockPos();
                                                var camera =
                                                        Minecraft.getInstance()
                                                                .gameRenderer
                                                                .getMainCamera()
                                                                .getPosition();
                                                visual.set(
                                                        "distance",
                                                        camera.distanceTo(
                                                                net.minecraft.world.phys.Vec3
                                                                        .atCenterOf(pos)));
                                                source.accept(be, visual);
                                                var frame = b.frame(be, visual, now);
                                                if (frame != null)
                                                    PatDraw.render(
                                                            frame, visual, pose, buffers, light,
                                                            overlay, be, now, null);
                                                for (var extra : extras) {
                                                    var fx = extra.frame(be, visual, now);
                                                    if (fx != null)
                                                        PatDraw.render(
                                                                fx, visual, pose, buffers, light,
                                                                overlay, be, now, null);
                                                }
                                            }
                                        }));
    }

    public <B extends BlockEntity> void connected(
            Supplier<? extends BlockEntityType<B>> type,
            String id,
            BiConsumer<BlockState, PatVisual> source) {
        blockEntity(type, id, (be, v) -> source.accept(be.getBlockState(), v));
    }

    public <E extends Entity> void entity(
            Supplier<? extends EntityType<E>> type, String id, BiConsumer<E, PatVisual> source) {
        Binding b = bind(id);
        renderers.add(
                event ->
                        event.registerEntityRenderer(
                                type.get(),
                                ctx ->
                                        new EntityRenderer<E>(ctx) {
                                            @Override
                                            public ResourceLocation getTextureLocation(E e) {
                                                return PatDraw.WHITE;
                                            }

                                            @Override
                                            public void render(
                                                    E e,
                                                    float yaw,
                                                    float partial,
                                                    PoseStack pose,
                                                    MultiBufferSource buffers,
                                                    int light) {
                                                if (!e.isInvisible()) {
                                                    var v =
                                                            entityInputs(e, partial)
                                                                    .set(
                                                                            "distance",
                                                                            Minecraft.getInstance()
                                                                                    .gameRenderer
                                                                                    .getMainCamera()
                                                                                    .getPosition()
                                                                                    .distanceTo(
                                                                                            e
                                                                                                    .position()));
                                                    source.accept(e, v);
                                                    double now = e.tickCount + (double) partial;
                                                    var frame = b.frame(e, v, now);
                                                    int overlay =
                                                            e instanceof LivingEntity living
                                                                    ? LivingEntityRenderer
                                                                            .getOverlayCoords(
                                                                                    living, 0)
                                                                    : OverlayTexture.NO_OVERLAY;
                                                    if (frame != null) {
                                                        pose.pushPose();
                                                        try {
                                                            pose.mulPose(
                                                                    com.mojang.math.Axis.YP
                                                                            .rotationDegrees(
                                                                                    180
                                                                                            - (float)
                                                                                                    v
                                                                                                            .value(
                                                                                                                    "body_yaw",
                                                                                                                    yaw)));
                                                            PatDraw.render(
                                                                    frame, v, pose, buffers, light,
                                                                    overlay, e, now, null);
                                                        } finally {
                                                            pose.popPose();
                                                        }
                                                    }
                                                }
                                                super.render(e, yaw, partial, pose, buffers, light);
                                            }
                                        }));
    }

    static PatVisual entityInputs(Entity e, float partial) {
        var v =
                new PatVisual()
                        .set("partial_tick", partial)
                        .set("age", e.tickCount + (double) partial)
                        .set("velocity", e.getDeltaMovement().length())
                        .set("body_yaw", e.getViewYRot(partial))
                        .set("head_pitch", e.getViewXRot(partial))
                        .set("on_ground", e.onGround())
                        .set("world_tick",e.level().getGameTime()+(double)partial)
                        .set("blink",PatTracks.blink(e.getUUID().getLeastSignificantBits(),e.level().getGameTime()+partial))
                        .set("breath",PatTracks.breathing(e.level().getGameTime()+partial,.16))
                        .set("passenger",e.isPassenger())
                        .set("swimming", e.isSwimming())
                        .set("sneaking", e.isCrouching())
                        .set("seed", e.getUUID().hashCode() & 65535);
        if (e instanceof LivingEntity m) {
            float body = Mth.rotLerp(partial, m.yBodyRotO, m.yBodyRot);
            v.set("walk_phase", m.walkAnimation.position(partial))
                    .set("walk_speed", m.walkAnimation.speed(partial))
                    .set("body_yaw", body)
                    .set(
                            "head_yaw",
                            Mth.wrapDegrees(Mth.rotLerp(partial, m.yHeadRotO, m.yHeadRot) - body))
                    .set("sleeping", m.isSleeping())
                    .set("using", m.isUsingItem())
                    .set("left_handed", m.getMainArm() == HumanoidArm.LEFT)
                    .set(
                            "using_left",
                            (m.getMainArm() == HumanoidArm.LEFT)
                                    == (m.getUsedItemHand()
                                            == net.minecraft.world.InteractionHand.MAIN_HAND))
                    .set(
                            "flying",
                            m.isFallFlying()
                                    || m instanceof Player p && p.getAbilities().flying
                                    || m instanceof FlyingMob && !m.onGround())
                    .set("attack_progress", m.getAttackAnim(partial))
                    .set(
                            "hurt_progress",
                            Math.max(0, m.hurtTime - partial) / Math.max(1, m.hurtDuration))
                    .set(
                            "death_progress",
                            m.deathTime == 0 ? 0 : Math.min(1, (m.deathTime + partial) / 20))
                    .item("main_hand", m.getMainHandItem())
                    .item("off_hand", m.getOffhandItem());
        }
        return v;
    }

    /** Render on an already posed model. Pass null for hand to render the complete suit. */
    public static void renderArmor(
            net.minecraft.client.model.HumanoidModel<?> model,
            PatScene.Frame frame,
            PatVisual inputs,
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ItemStack stack,
            double now,
            HumanoidArm hand) {
        PatDraw.render(
                frame,
                inputs,
                pose,
                buffers,
                light,
                OverlayTexture.NO_OVERLAY,
                stack,
                now,
                name -> {
                    var part = PatEquipment.anchor(model, name);
                    if (hand != null
                            && part != (hand == HumanoidArm.LEFT ? model.leftArm : model.rightArm))
                        return false;
                    part.translateAndRotate(pose);
                    return true;
                });
    }

    public void armor(Supplier<? extends Item> item, String id, ArmorInput input) {
        gear.register(item, bind(id), input, null);
    }

    public void item(
            Supplier<? extends Item> item, String id, BiConsumer<ItemStack, PatVisual> input) {
        gear.register(item, bind(id), null, input);
    }

    @FunctionalInterface
    public interface Source<T> {
        void sample(T machine, Inputs inputs, float partialTick);
    }

    /**
     * Borrowed for one sample. Scalar inputs persist. Item references and root reset every frame.
     */
    public static final class Inputs {
        private final PatVisual player;
        private final Map<String, ItemStack> items = new HashMap<>();
        private Affine root = Affine.IDENTITY;

        private Inputs(PatRig rig) {
            player = PatApi.visual(rig);
        }

        public PatVisual player() {
            return player;
        }

        public Inputs set(String key, double value) {
            player.set(key, value);
            return this;
        }

        public Inputs set(String key, boolean value) {
            player.set(key, value);
            return this;
        }

        public Inputs color(String key, int rgb) {
            player.color(key, rgb);
            return this;
        }

        public Inputs vector(String key, Vec3 value) {
            player.vector(key, value);
            return this;
        }

        public Inputs root(Affine value) {
            root = Objects.requireNonNull(value);
            return this;
        }

        public Inputs item(String key, ItemStack value) {
            if (!player.rig().slots().containsKey(key))
                throw new IllegalArgumentException("Unknown item slot " + key);
            items.put(key, Objects.requireNonNull(value));
            return this;
        }
    }

    public static <T extends BlockEntity> void blockEntity(
            IEventBus bus,
            Supplier<BlockEntityType<T>> type,
            ResourceLocation rig,
            Source<T> source) {
        blockEntity(
                bus,
                type,
                List.of(rig),
                machine -> rig,
                source,
                machine -> new AABB(machine.getBlockPos()));
    }

    /**
     * Use one binding per type, including block types shared by several machine designs. Returning
     * null from select skips the renderer for this instance.
     */
    public static <T extends BlockEntity> void blockEntity(
            IEventBus bus,
            Supplier<BlockEntityType<T>> type,
            Collection<ResourceLocation> rigs,
            Function<T, ResourceLocation> select,
            Source<T> source,
            Function<T, AABB> bounds) {
        blockEntity(bus,type,rigs,select,source,bounds,ignored->List.of());
    }

    /** Static material accents in model units (16 per block). Share across identical states. */
    public record Accent(PatMesh geometry,int argb,int emission) {
        public Accent {
            Objects.requireNonNull(geometry);
            if(emission<0||emission>15)throw new IllegalArgumentException("Invalid light");
        }
        public static Accent box(double x,double y,double z,double w,double h,double d,int color,int emission){
            return new Accent(PatMesh.box(new Vec3(x,y,z),new Vec3(w,h,d)),color,emission);
        }
    }

    public static <T extends BlockEntity> void blockEntity(
            IEventBus bus, Supplier<BlockEntityType<T>> type,Collection<ResourceLocation> rigs,
            Function<T, ResourceLocation> select,Source<T> source,Function<T,AABB> bounds,
            Function<T,List<Accent>> accents) {
        var binding = new RigBinding<>(type, Set.copyOf(rigs), select, source, bounds,accents);
        bus.addListener(binding::models);
        bus.addListener(binding::renderers);
    }

    private static final class RigBinding<T extends BlockEntity> {
        final Supplier<BlockEntityType<T>> type;
        final Set<ResourceLocation> ids;
        final Function<T, ResourceLocation> select;
        final Source<T> source;
        final Function<T, AABB> bounds;
        final Function<T,List<Accent>> accents;
        volatile Map<ResourceLocation, PatRig> definitions = Map.of();

        RigBinding(
                Supplier<BlockEntityType<T>> type,
                Set<ResourceLocation> ids,
                Function<T, ResourceLocation> select,
                Source<T> source,
                Function<T, AABB> bounds,Function<T,List<Accent>> accents) {
            if (ids.isEmpty()) throw new IllegalArgumentException("Missing visual rig IDs");
            this.type = Objects.requireNonNull(type);
            this.ids = ids;
            this.select = Objects.requireNonNull(select);
            this.source = Objects.requireNonNull(source);
            this.bounds = Objects.requireNonNull(bounds);
            this.accents=Objects.requireNonNull(accents);
        }

        void models(ModelEvent.RegisterAdditional event) {
            var next = new HashMap<ResourceLocation, PatRig>();
            var resources = Minecraft.getInstance().getResourceManager();
            for (var id : ids) {
                var file = id.withPath("rigs/" + id.getPath() + ".patrig");
                try (var in = resources.open(file)) {
                    var rig = PatRig.read(in);
                    PatRigRenderer.modelLocations(rig).values().forEach(event::register);
                    next.put(id, rig);
                } catch (IOException | IllegalArgumentException e) {
                    var saved = definitions.get(id);
                    if (saved == null)
                        throw new IllegalArgumentException(file + ": " + e.getMessage(), e);
                    org.slf4j.LoggerFactory.getLogger("PAT")
                            .error("Keeping previous rig for {}", file, e);
                    PatRigRenderer.modelLocations(saved).values().forEach(event::register);
                    next.put(id, saved);
                }
            }
            definitions = Map.copyOf(next);
        }

        void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(
                    type.get(),
                    context ->
                            new BlockEntityRenderer<T>() {
                                private final Map<T, Inputs> instances = new WeakHashMap<>();
                                private final Map<PatRig, PatRigRenderer> renderers =
                                        new IdentityHashMap<>();
                                private Map<ResourceLocation, PatRig> current = Map.of();

                                @Override
                                public AABB getRenderBoundingBox(T machine) {
                                    return bounds.apply(machine);
                                }

                                @Override
                                public void render(
                                        T machine,
                                        float partialTick,
                                        PoseStack stack,
                                        MultiBufferSource buffers,
                                        int light,
                                        int overlay) {
                                    var level = machine.getLevel();
                                    if (level == null || machine.isRemoved()) return;
                                    var decorations=accents.apply(machine);
                                    if(!decorations.isEmpty())PatDraw.accents(decorations,stack.last(),buffers,light,overlay);
                                    var id = select.apply(machine);
                                    if (id == null) return;
                                    var snapshot = definitions;
                                    if (current != snapshot) {
                                        current = snapshot;
                                        instances.clear();
                                        renderers.clear();
                                    }
                                    var rig = current.get(id);
                                    if (rig == null)
                                        throw new IllegalArgumentException(
                                                "Unregistered PAT rig " + id);
                                    var inputs = instances.get(machine);
                                    if (inputs == null || inputs.player.rig() != rig) {
                                        inputs = new Inputs(rig);
                                        instances.put(machine, inputs);
                                    }
                                    var renderer =
                                            renderers.computeIfAbsent(
                                                    rig,
                                                    r ->
                                                            new PatRigRenderer(
                                                                    context.getBlockRenderDispatcher()
                                                                            .getModelRenderer(),
                                                                    r));
                                    try {
                                        source.sample(machine, inputs, partialTick);
                                        double now = level.getGameTime() + (double) partialTick;
                                        var frame = inputs.player.frame(inputs.root, now);
                                        renderer.renderFrame(
                                                frame,
                                                inputs.items,
                                                level,
                                                (int) machine.getBlockPos().asLong(),
                                                stack,
                                                buffers,
                                                light,
                                                overlay);
                                    } finally {
                                        inputs.items.clear();
                                        inputs.root = Affine.IDENTITY;
                                    }
                                }
                            });
        }
    }
}
