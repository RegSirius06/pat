package pat.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.*;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.*;

import pat.*;

import java.util.*;
import java.util.function.*;

final class PatEquipment {
    private record Entry(
            PatVisuals.Binding binding,
            PatVisuals.ArmorInput armor,
            BiConsumer<ItemStack, PatVisual> item) {}

    private final Map<Supplier<? extends Item>, Entry> pending = new LinkedHashMap<>();
    private final Map<Item, Entry> entries = new IdentityHashMap<>();

    void register(
            Supplier<? extends Item> supplier,
            PatVisuals.Binding b,
            PatVisuals.ArmorInput a,
            BiConsumer<ItemStack, PatVisual> i) {
        pending.put(supplier, new Entry(b, a, i));
    }

    void extensions(RegisterClientExtensionsEvent event) {
        pending.forEach(
                (supplier, entry) -> {
                    Item item = supplier.get();
                    entries.put(item, entry);
                    event.registerItem(
                            new IClientItemExtensions() {
                                private BlockEntityWithoutLevelRenderer renderer;

                                @Override
                                public HumanoidModel<?> getHumanoidArmorModel(
                                        LivingEntity e,
                                        ItemStack stack,
                                        EquipmentSlot slot,
                                        HumanoidModel<?> original) {
                                    if (e instanceof AbstractClientPlayer && entry.armor != null) {
                                        for (var name : entry.binding.hide()) {
                                            if (name.equals("armor")) original.setAllVisible(false);
                                            else if (name.startsWith("armor."))
                                                hide(original, name.substring(6));
                                        }
                                    }
                                    return original;
                                }

                                @Override
                                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                                    if (entry.item == null)
                                        return IClientItemExtensions.super.getCustomRenderer();
                                    var mc = Minecraft.getInstance();
                                    if (renderer == null)
                                        renderer =
                                                new BlockEntityWithoutLevelRenderer(
                                                        mc.getBlockEntityRenderDispatcher(),
                                                        mc.getEntityModels()) {
                                                    @Override
                                                    public void renderByItem(
                                                            ItemStack stack,
                                                            ItemDisplayContext context,
                                                            PoseStack pose,
                                                            MultiBufferSource buffers,
                                                            int light,
                                                            int overlay) {
                                                        double now =
                                                                (mc.level == null
                                                                                ? 0
                                                                                : mc.level
                                                                                        .getGameTime())
                                                                        + (double)
                                                                                mc.getTimer()
                                                                                        .getGameTimeDeltaPartialTick(
                                                                                                false);
                                                        var v =
                                                                new PatVisual()
                                                                        .set("context", context)
                                                                        .set(
                                                                                "using",
                                                                                mc.player != null
                                                                                        && mc.player
                                                                                                        .getUseItem()
                                                                                                == stack)
                                                                        .set(
                                                                                "mining",
                                                                                mc.gameMode != null
                                                                                        && mc
                                                                                                .gameMode
                                                                                                .isDestroying()
                                                                                        && mc.player
                                                                                                != null
                                                                                        && mc.player
                                                                                                        .getMainHandItem()
                                                                                                == stack);
                                                        entry.item.accept(stack, v);
                                                        var f = entry.binding.frame(stack, v, now);
                                                        if (f != null)
                                                            PatDraw.render(
                                                                    f, v, pose, buffers, light,
                                                                    overlay, stack, now, null);
                                                    }
                                                };
                                    return renderer;
                                }
                            },
                            item);
                });
    }

    static ModelPart anchor(HumanoidModel<?> m, String name) {
        boolean left = name.startsWith("left_");
        return switch (name) {
            case "head" -> m.head;
            case "hat" -> m.hat;
            case "left_arm",
                            "right_arm",
                            "left_shoulder",
                            "right_shoulder",
                            "left_elbow",
                            "right_elbow",
                            "left_wrist",
                            "right_wrist",
                            "left_forearm",
                            "right_forearm",
                            "left_hand",
                            "right_hand" ->
                    left ? m.leftArm : m.rightArm;
            case "left_leg",
                            "right_leg",
                            "left_thigh",
                            "right_thigh",
                            "left_knee",
                            "right_knee",
                            "left_ankle",
                            "right_ankle",
                            "left_shin",
                            "right_shin",
                            "left_foot",
                            "right_foot" ->
                    left ? m.leftLeg : m.rightLeg;
            default -> m.body;
        };
    }

    private static void hide(HumanoidModel<?> m, String name) {
        anchor(m, name).visible = false;
        if (m instanceof PlayerModel<?> p)
            switch (name) {
                case "left_arm" -> p.leftSleeve.visible = false;
                case "right_arm" -> p.rightSleeve.visible = false;
                case "left_leg" -> p.leftPants.visible = false;
                case "right_leg" -> p.rightPants.visible = false;
                case "body" -> p.jacket.visible = false;
                case "head" -> p.hat.visible = false;
            }
    }

    void beforePlayer(RenderPlayerEvent.Pre event) {
        for (var stack : event.getEntity().getArmorSlots()) {
            var entry = entries.get(stack.getItem());
            if (entry == null || entry.armor == null) continue;
            for (var name : entry.binding.hide())
                if (name.startsWith("player."))
                    hide(event.getRenderer().getModel(), name.substring(7));
        }
    }

    void layers(EntityRenderersEvent.AddLayers event) {
        if (pending.isEmpty()) return;
        for (var skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null)
                renderer.addLayer(
                        new RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>(
                                renderer) {
                            @Override
                            public void render(
                                    PoseStack pose,
                                    MultiBufferSource buffers,
                                    int light,
                                    AbstractClientPlayer p,
                                    float swing,
                                    float amount,
                                    float partial,
                                    float age,
                                    float yaw,
                                    float pitch) {
                                if (!p.isInvisible())
                                    draw(getParentModel(), p, pose, buffers, light, partial, null);
                            }
                        });
        }
    }

    void firstPerson(RenderArmEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.getEntityRenderDispatcher().getRenderer(event.getPlayer())
                instanceof PlayerRenderer renderer) {
            var m = renderer.getModel();
            var arm = event.getArm() == HumanoidArm.LEFT ? m.leftArm : m.rightArm;
            var old = arm.storePose();
            try {
                arm.resetPose();
                draw(
                        m,
                        event.getPlayer(),
                        event.getPoseStack(),
                        event.getMultiBufferSource(),
                        event.getPackedLight(),
                        mc.getTimer().getGameTimeDeltaPartialTick(false),
                        event.getArm());
            } finally {
                arm.loadPose(old);
            }
        }
    }

    private void draw(
            PlayerModel<?> model,
            AbstractClientPlayer p,
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            float partial,
            HumanoidArm hand) {
        for (var stack : p.getArmorSlots()) {
            Entry entry = entries.get(stack.getItem());
            if (entry == null || entry.armor == null) continue;
            var v =
                    PatVisuals.entityInputs(p, partial)
                            .set("slim", p.getSkin().model() == PlayerSkin.Model.SLIM)
                            .set("wear",stack.isDamageableItem()?(double)stack.getDamageValue()/Math.max(1,stack.getMaxDamage()):0)
                            .set("left_view",hand==HumanoidArm.LEFT)
                            .set("first_person", hand != null);
            entry.armor.accept(p, stack, v);
            double now = p.tickCount + (double) partial;
            var frame = entry.binding.frame(stack, v, now);
            if (frame == null) continue;
            PatVisuals.renderArmor(model, frame, v, pose, buffers, light, stack, now, hand);
        }
    }
}
